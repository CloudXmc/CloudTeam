package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.model.TeamActionResult;
import com.cloudxmc.cloudteam.model.TeamAdminAction;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.UUID;

/** 管理员写入独立事务，不冒用队长身份，不发经济或升级奖励。 */
public final class TeamAdminRepository {
    private final DatabaseManager database;
    private final TeamRepository teams;
    private final CloudTeamConfig settings;

    public TeamAdminRepository(DatabaseManager database, TeamRepository teams, CloudTeamConfig settings) {
        this.database = database;
        this.teams = teams;
        this.settings = settings;
    }

    public TeamActionResult change(UUID id, TeamAdminAction action, long value, UUID actor, String actorName)
            throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                // 先取得写锁，再读取成员，避免与入队/踢出等写事务交叉。
                if (database.type() == StorageSettings.Type.SQLITE) {
                    try (var lock = connection.prepareStatement("UPDATE cloudteam_teams SET updated_at = updated_at WHERE id = ? AND status = 'ACTIVE'")) {
                        lock.setString(1, id.toString());
                        if (lock.executeUpdate() == 0) return fail(connection, TeamActionResult.Status.NOT_FOUND);
                    }
                }
                String sql = "SELECT team_level, member_limit FROM cloudteam_teams WHERE id = ? AND status = 'ACTIVE'"
                        + (database.type() == StorageSettings.Type.MYSQL ? " FOR UPDATE" : "");
                int level;
                int capacity;
                try (var select = connection.prepareStatement(sql)) {
                    select.setString(1, id.toString());
                    try (var result = select.executeQuery()) {
                        if (!result.next()) return fail(connection, TeamActionResult.Status.NOT_FOUND);
                        level = result.getInt(1);
                        capacity = result.getInt(2);
                    }
                }
                if (action == TeamAdminAction.DELETE) {
                    var members = new ArrayList<UUID>();
                    try (var select = connection.prepareStatement("SELECT player_uuid FROM cloudteam_members WHERE team_id = ?")) {
                        select.setString(1, id.toString());
                        try (var rows = select.executeQuery()) {
                            while (rows.next()) members.add(UUID.fromString(rows.getString(1)));
                        }
                    }
                    for (UUID member : members) teams.resetPlayerProgression(connection, member);
                    try (var delete = connection.prepareStatement("DELETE FROM cloudteam_teams WHERE id = ? AND status = 'ACTIVE'")) {
                        delete.setString(1, id.toString());
                        delete.executeUpdate();
                    }
                } else {
                    long required = settings.team().requiredExperience(level);
                    if (action == TeamAdminAction.LEVEL && (value < 1 || value > settings.team().maxLevel())
                            || action == TeamAdminAction.EXPERIENCE && (value < 0 || (required <= 0 ? value != 0 : value >= required))
                            || action == TeamAdminAction.CAPACITY && (value < 3 || value > 5)) {
                        return fail(connection, TeamActionResult.Status.INVALID_TARGET);
                    }
                    if (action == TeamAdminAction.CAPACITY) {
                        try (var count = connection.prepareStatement("SELECT COUNT(*) FROM cloudteam_members WHERE team_id = ?")) {
                            count.setString(1, id.toString());
                            try (var rows = count.executeQuery()) {
                                if (rows.next() && rows.getInt(1) > value) return fail(connection, TeamActionResult.Status.TEAM_FULL);
                            }
                        }
                    }
                    String update = switch (action) {
                        case LEVEL -> "UPDATE cloudteam_teams SET team_level = ?, team_experience = 0, updated_at = ? WHERE id = ?";
                        case EXPERIENCE -> "UPDATE cloudteam_teams SET team_experience = ?, updated_at = ? WHERE id = ?";
                        case CAPACITY -> "UPDATE cloudteam_teams SET member_limit = ?, updated_at = ? WHERE id = ?";
                        default -> throw new IllegalStateException();
                    };
                    try (var statement = connection.prepareStatement(update)) {
                        statement.setLong(1, value);
                        statement.setLong(2, System.currentTimeMillis());
                        statement.setString(3, id.toString());
                        statement.executeUpdate();
                    }
                    if (action == TeamAdminAction.LEVEL) {
                        int cap = Math.min(settings.members().maxLevel(), (int) value * settings.members().levelsPerTeamLevel());
                        try (var clamp = connection.prepareStatement("UPDATE cloudteam_members SET member_level = ?, member_experience = 0 WHERE team_id = ? AND member_level > ?")) {
                            clamp.setInt(1, cap);
                            clamp.setString(2, id.toString());
                            clamp.setInt(3, cap);
                            clamp.executeUpdate();
                        }
                    }
                    try (var log = connection.prepareStatement("INSERT INTO cloudteam_logs (id, team_id, actor_uuid, actor_name, action_type, detail, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                        log.setString(1, UUID.randomUUID().toString());
                        log.setString(2, id.toString());
                        log.setString(3, actor.toString());
                        log.setString(4, actorName);
                        log.setString(5, "ADMIN_" + action.name());
                        log.setString(6, String.valueOf(value));
                        log.setLong(7, System.currentTimeMillis());
                        log.executeUpdate();
                    }
                }
                connection.commit();
                return TeamActionResult.success(id);
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private TeamActionResult fail(Connection connection, TeamActionResult.Status status) throws SQLException {
        connection.rollback();
        return TeamActionResult.failure(status);
    }
}
