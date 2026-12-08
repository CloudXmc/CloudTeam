package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.model.ProfessionType;
import java.sql.*;
import java.util.UUID;

/** 转职支付记录与进度事务；只允许在异步调用，不调用经济或 Bukkit API。 */
public final class ProfessionChangeRepository {
    private final DatabaseManager database;
    public ProfessionChangeRepository(DatabaseManager database) { this.database = database; }

    public record Request(UUID player, UUID operation, UUID team, String oldProfession,
                          ProfessionType profession, long cost) { }
    public record Reservation(String status, Request request) { }

    /** 与经验、任务和成员操作统一先锁成员行，随后锁玩家档案，避免反向锁序。 */
    public static boolean lockMember(Connection connection, UUID player) throws SQLException {
        try (var statement = connection.prepareStatement(
                "UPDATE cloudteam_members SET member_level=member_level WHERE player_uuid=?")) {
            statement.setString(1, player.toString());
            return statement.executeUpdate() > 0;
        }
    }

    public Reservation reserve(UUID player, ProfessionType profession, long cost) throws SQLException {
        try (var connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!lockMember(connection, player)) { connection.rollback(); return new Reservation("not-member", null); }
                String team;
                String old;
                try (var query = connection.prepareStatement("""
                        SELECT m.team_id, p.profession FROM cloudteam_members m
                        JOIN cloudteam_player_profiles p ON p.player_uuid=m.player_uuid
                        WHERE m.player_uuid=?
                        """ + lockSuffix())) {
                    query.setString(1, player.toString());
                    try (var rows = query.executeQuery()) {
                        if (!rows.next()) { connection.rollback(); return new Reservation("not-member", null); }
                        team = rows.getString(1); old = rows.getString(2);
                    }
                }
                if (profession.id().equals(old)) { connection.rollback(); return new Reservation("same", null); }
                String state = null;
                try (var query = connection.prepareStatement(
                        "SELECT payment_state FROM cloudteam_profession_changes WHERE player_uuid=?" + lockSuffix())) {
                    query.setString(1, player.toString());
                    try (var rows = query.executeQuery()) { if (rows.next()) state = rows.getString(1); }
                }
                if (state != null && !terminal(state)) { connection.rollback(); return new Reservation("busy", null); }
                UUID operation = UUID.randomUUID();
                String sql = state == null ? """
                        INSERT INTO cloudteam_profession_changes
                        (operation_id, team_id, old_profession, new_profession, cost, payment_state, updated_at, player_uuid)
                        VALUES (?, ?, ?, ?, ?, 'PREPARED', ?, ?)
                        """ : """
                        UPDATE cloudteam_profession_changes SET operation_id=?, team_id=?, old_profession=?,
                        new_profession=?, cost=?, payment_state='PREPARED', updated_at=? WHERE player_uuid=?
                        """;
                try (var update = connection.prepareStatement(sql)) {
                    update.setString(1, operation.toString()); update.setString(2, team);
                    update.setString(3, old); update.setString(4, profession.id()); update.setLong(5, cost);
                    update.setLong(6, System.currentTimeMillis()); update.setString(7, player.toString());
                    update.executeUpdate();
                }
                connection.commit();
                return new Reservation("ready", new Request(player, operation, UUID.fromString(team), old, profession, cost));
            } catch (SQLException error) { connection.rollback(); throw error; }
        }
    }

    public boolean transition(Request request, String from, String to) throws SQLException {
        try (var connection = database.openConnection(); var update = connection.prepareStatement("""
                UPDATE cloudteam_profession_changes SET payment_state=?, updated_at=?
                WHERE player_uuid=? AND operation_id=? AND payment_state=?
                """)) {
            update.setString(1, to); update.setLong(2, System.currentTimeMillis());
            update.setString(3, request.player().toString()); update.setString(4, request.operation().toString());
            update.setString(5, from); return update.executeUpdate() == 1;
        }
    }

    /** false 只表示明确校验失败；异常可能发生在 commit，调用者必须保留记录核查，不能盲退。 */
    public boolean commit(Request request, String playerName) throws SQLException {
        try (var connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!lockMember(connection, request.player())) { connection.rollback(); return false; }
                try (var query = connection.prepareStatement("""
                        SELECT m.team_id, p.profession FROM cloudteam_members m
                        JOIN cloudteam_player_profiles p ON p.player_uuid=m.player_uuid WHERE m.player_uuid=?
                        """ + lockSuffix())) {
                    query.setString(1, request.player().toString());
                    try (var rows = query.executeQuery()) {
                        if (!rows.next() || !request.team().toString().equals(rows.getString(1))
                                || !request.oldProfession().equals(rows.getString(2))) {
                            connection.rollback(); return false;
                        }
                    }
                }
                try (var update = connection.prepareStatement("""
                        UPDATE cloudteam_profession_changes SET payment_state='COMMITTED', updated_at=?
                        WHERE player_uuid=? AND operation_id=? AND payment_state='DEBITED'
                        """)) {
                    update.setLong(1, System.currentTimeMillis()); update.setString(2, request.player().toString());
                    update.setString(3, request.operation().toString());
                    if (update.executeUpdate() != 1) throw new SQLException("转职支付状态不匹配");
                }
                String insert = database.type() == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                        ? "INSERT IGNORE" : "INSERT OR IGNORE";
                try (var update = connection.prepareStatement(insert + """
                         INTO cloudteam_profession_progress
                        (player_uuid, profession, profession_level, profession_experience, daily_date, daily_experience, updated_at)
                        VALUES (?, ?, 0, 0, '', 0, ?)
                        """)) {
                    update.setString(1, request.player().toString()); update.setString(2, request.profession().id());
                    update.setLong(3, System.currentTimeMillis()); update.executeUpdate();
                }
                try (var update = connection.prepareStatement("""
                        UPDATE cloudteam_profession_progress SET profession_level=0, profession_experience=0, updated_at=?
                        WHERE player_uuid=? AND profession=?
                        """)) {
                    update.setLong(1, System.currentTimeMillis()); update.setString(2, request.player().toString());
                    update.setString(3, request.profession().id()); update.executeUpdate();
                }
                try (var update = connection.prepareStatement("""
                        UPDATE cloudteam_player_profiles SET player_name=?, profession=?, profession_level=0,
                        profession_experience=0, profession_changed_at=?, updated_at=? WHERE player_uuid=?
                        """)) {
                    long now = System.currentTimeMillis();
                    update.setString(1, playerName); update.setString(2, request.profession().id());
                    update.setLong(3, now); update.setLong(4, now); update.setString(5, request.player().toString()); update.executeUpdate();
                }
                try (var update = connection.prepareStatement("""
                        UPDATE cloudteam_tasks SET task_status='ABANDONED', active_slot=NULL, completed_at=?
                        WHERE player_uuid=? AND task_status='ACTIVE'
                        """)) {
                    update.setLong(1, System.currentTimeMillis()); update.setString(2, request.player().toString()); update.executeUpdate();
                }
                connection.commit(); return true;
            } catch (SQLException error) { connection.rollback(); throw error; }
        }
    }

    private String lockSuffix() {
        return database.type() == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL ? " FOR UPDATE" : "";
    }
    private static boolean terminal(String state) {
        return "COMMITTED".equals(state) || "CANCELLED".equals(state) || "REFUNDED".equals(state);
    }
}
