package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.storage.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.Optional;

/** 持久化比赛封禁、每日名额和一次性奖励领取记录。所有方法由异步线程调用。 */
public final class CompetitionRepository {
    private static final ZoneId RESET_ZONE = ZoneId.of("Asia/Shanghai");
    private final DatabaseManager database;
    private final String serverId;

    public CompetitionRepository(DatabaseManager database, String serverId) { this.database = database; this.serverId = serverId; }

    public void initialize() throws SQLException {
        try (Connection connection = database.openConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cloudteam_competition_bans (subject_type VARCHAR(16) NOT NULL, subject_id VARCHAR(64) NOT NULL, reason VARCHAR(255) NOT NULL, actor VARCHAR(64) NOT NULL, created_at BIGINT NOT NULL, PRIMARY KEY(subject_type, subject_id))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cloudteam_competition_quota (day_key VARCHAR(10) NOT NULL, subject_type VARCHAR(16) NOT NULL, subject_id VARCHAR(64) NOT NULL, used INT NOT NULL, PRIMARY KEY(day_key, subject_type, subject_id))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cloudteam_competition_entries (match_id VARCHAR(36) NOT NULL, day_key VARCHAR(10) NOT NULL, subject_type VARCHAR(16) NOT NULL, subject_id VARCHAR(64) NOT NULL, entry_state VARCHAR(16) NOT NULL, PRIMARY KEY(match_id, subject_type, subject_id))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cloudteam_competition_payouts (match_id VARCHAR(36) NOT NULL, player_uuid VARCHAR(36) NOT NULL, amount BIGINT NOT NULL, created_at BIGINT NOT NULL, PRIMARY KEY(match_id, player_uuid))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cloudteam_competition_matches (match_id VARCHAR(36) NOT NULL PRIMARY KEY, server_id VARCHAR(128) NOT NULL, started INT NOT NULL, created_at BIGINT NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cloudteam_competition_payment_status (match_id VARCHAR(36) NOT NULL, player_uuid VARCHAR(36) NOT NULL, payment_state VARCHAR(16) NOT NULL, updated_at BIGINT NOT NULL, PRIMARY KEY(match_id, player_uuid))");
            String cutoff = LocalDate.now(RESET_ZONE).minusDays(30).toString();
            try (PreparedStatement cleanup = connection.prepareStatement("DELETE FROM cloudteam_competition_matches WHERE created_at<?")) {
                cleanup.setLong(1, System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L); cleanup.executeUpdate();
            }
            try (PreparedStatement cleanup = connection.prepareStatement("DELETE FROM cloudteam_competition_entries WHERE day_key<?")) {
                cleanup.setString(1, cutoff); cleanup.executeUpdate();
            }
            try (PreparedStatement cleanup = connection.prepareStatement("DELETE FROM cloudteam_competition_quota WHERE day_key<?")) {
                cleanup.setString(1, cutoff); cleanup.executeUpdate();
            }
            try (PreparedStatement cleanup = connection.prepareStatement(
                    "DELETE FROM cloudteam_competition_payouts WHERE created_at<? AND EXISTS (SELECT 1 FROM cloudteam_competition_payment_status s WHERE s.match_id=cloudteam_competition_payouts.match_id AND s.player_uuid=cloudteam_competition_payouts.player_uuid AND s.payment_state='PAID')")) {
                cleanup.setLong(1, System.currentTimeMillis() - 180L * 24L * 60L * 60L * 1000L);
                cleanup.executeUpdate();
            }
            statement.executeUpdate("DELETE FROM cloudteam_competition_payment_status WHERE NOT EXISTS (SELECT 1 FROM cloudteam_competition_payouts p WHERE p.match_id=cloudteam_competition_payment_status.match_id AND p.player_uuid=cloudteam_competition_payment_status.player_uuid)");
        }
        // 仅恢复当前子服遗留的赛前预留，不能返还其他子服仍在进行的比赛。
        List<UUID> abandoned = new ArrayList<>();
        try (Connection connection = database.openConnection(); PreparedStatement select = connection.prepareStatement(
                "SELECT match_id FROM cloudteam_competition_matches WHERE server_id=? AND started=0")) {
            select.setString(1, serverId);
            try (ResultSet rows = select.executeQuery()) { while (rows.next()) abandoned.add(UUID.fromString(rows.getString(1))); }
        }
        for (UUID match : abandoned) releaseReservation(match);
    }

    public boolean banned(String type, String id) throws SQLException {
        try (Connection connection = database.openConnection(); PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM cloudteam_competition_bans WHERE subject_type=? AND subject_id=?")) {
            statement.setString(1, type); statement.setString(2, id);
            try (ResultSet result = statement.executeQuery()) { return result.next(); }
        }
    }

    public void setBan(String type, String id, String reason, String actor) throws SQLException {
        try (Connection connection = database.openConnection(); PreparedStatement statement = connection.prepareStatement(
                "UPDATE cloudteam_competition_bans SET reason=?, actor=?, created_at=? WHERE subject_type=? AND subject_id=?")) {
            statement.setString(1, reason); statement.setString(2, actor); statement.setLong(3, System.currentTimeMillis());
            statement.setString(4, type); statement.setString(5, id);
            if (statement.executeUpdate() == 0) try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO cloudteam_competition_bans(subject_type,subject_id,reason,actor,created_at) VALUES(?,?,?,?,?)")) {
                insert.setString(1, type); insert.setString(2, id); insert.setString(3, reason);
                insert.setString(4, actor); insert.setLong(5, System.currentTimeMillis());
                try { insert.executeUpdate(); }
                catch (SQLException error) {
                    if (!isUniqueViolation(error)) throw error;
                    try (PreparedStatement retry = connection.prepareStatement(
                            "UPDATE cloudteam_competition_bans SET reason=?,actor=?,created_at=? WHERE subject_type=? AND subject_id=?")) {
                        retry.setString(1, reason); retry.setString(2, actor); retry.setLong(3, System.currentTimeMillis());
                        retry.setString(4, type); retry.setString(5, id); retry.executeUpdate();
                    }
                }
            }
        }
    }

    public boolean unban(String type, String id) throws SQLException {
        try (Connection connection = database.openConnection(); PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM cloudteam_competition_bans WHERE subject_type=? AND subject_id=?")) {
            statement.setString(1, type); statement.setString(2, id); return statement.executeUpdate() > 0;
        }
    }

    public Optional<String> resolveSubject(String type, String input) throws SQLException {
        try { return Optional.of(UUID.fromString(input).toString()); }
        catch (IllegalArgumentException ignored) { }
        String plainInput = input;
        if (type.equals("TEAM")) {
            plainInput = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().stripTags(input)
                    .replaceAll("(?i)[&§][0-9A-FK-ORX]", "").replaceAll("\\s+", " ").trim();
        }
        String sql = type.equals("PLAYER")
                ? "SELECT player_uuid FROM cloudteam_members WHERE LOWER(player_name)=LOWER(?) UNION SELECT player_uuid FROM cloudteam_player_profiles WHERE LOWER(player_name)=LOWER(?) LIMIT 1"
                : "SELECT id FROM cloudteam_teams WHERE (LOWER(name_key)=LOWER(?) OR LOWER(name)=LOWER(?)) AND status='ACTIVE' LIMIT 1";
        try (Connection connection = database.openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, type.equals("PLAYER") ? input : plainInput);
            statement.setString(2, type.equals("PLAYER") ? input : input);
            try (ResultSet result = statement.executeQuery()) { return result.next() ? Optional.of(result.getString(1)) : Optional.empty(); }
        }
    }

    /** 在同一事务内检查封禁、锁定当天额度并登记队伍和所有参赛者，避免跨服并发绕过次数限制。 */
    public ReserveResult reserve(UUID matchId, UUID redTeam, UUID blueTeam, List<UUID> players,
                                 int teamLimit, int playerLimit) throws SQLException {
        return reserve(matchId, List.of(redTeam, blueTeam), players, teamLimit, playerLimit);
    }
    public ReserveResult reserve(UUID matchId, List<UUID> teams, List<UUID> players,
                                 int teamLimit, int playerLimit) throws SQLException {
        if (teams.size() < 2 || teams.size() > 8 || teams.stream().distinct().count() != teams.size()
                || players.isEmpty() || players.size() > 40 || players.stream().distinct().count() != players.size())
            throw new IllegalArgumentException("比赛名单重复或超出人数限制");
        String day = LocalDate.now(RESET_ZONE).toString();
        List<Quota> quotas = new ArrayList<>();
        teams.forEach(id -> quotas.add(new Quota("TEAM", id.toString(), teamLimit)));
        players.stream().distinct().forEach(id -> quotas.add(new Quota("PLAYER", id.toString(), playerLimit)));
        quotas.sort(Comparator.comparing(Quota::type).thenComparing(Quota::id));
        try (Connection connection = database.openConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit(); connection.setAutoCommit(false);
            try {
                try (PreparedStatement match = connection.prepareStatement("INSERT INTO cloudteam_competition_matches(match_id,server_id,started,created_at) VALUES(?,?,0,?)")) {
                    match.setString(1, matchId.toString()); match.setString(2, serverId); match.setLong(3, System.currentTimeMillis()); match.executeUpdate();
                }
                for (Quota quota : quotas) {
                    if (isBanned(connection, quota.type, quota.id)) { connection.rollback(); return ReserveResult.BANNED; }
                }
                for (Quota quota : quotas) ensureQuota(connection, day, quota);
                for (Quota quota : quotas) {
                    int used = lockQuota(connection, day, quota);
                    if (quota.limit > 0 && used >= quota.limit) {
                        connection.rollback();
                        return quota.type.equals("TEAM") ? ReserveResult.TEAM_LIMIT : ReserveResult.PLAYER_LIMIT;
                    }
                }
                for (Quota quota : quotas) {
                    try (PreparedStatement update = connection.prepareStatement("UPDATE cloudteam_competition_quota SET used=used+1 WHERE day_key=? AND subject_type=? AND subject_id=?")) {
                        update.setString(1, day); update.setString(2, quota.type); update.setString(3, quota.id); update.executeUpdate();
                    }
                    try (PreparedStatement insert = connection.prepareStatement("INSERT INTO cloudteam_competition_entries(match_id,day_key,subject_type,subject_id,entry_state) VALUES(?,?,?,?, 'RESERVED')")) {
                        insert.setString(1, matchId.toString()); insert.setString(2, day); insert.setString(3, quota.type); insert.setString(4, quota.id); insert.executeUpdate();
                    }
                }
                connection.commit(); return ReserveResult.SUCCESS;
            } catch (SQLException error) { connection.rollback(); throw error; }
            finally { connection.setAutoCommit(originalAutoCommit); }
        }
    }

    public boolean markPlayed(UUID matchId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                // 先写比赛行获取事务锁，开赛前再核查准备期间新增的封禁。
                try (PreparedStatement update = connection.prepareStatement("UPDATE cloudteam_competition_matches SET started=1 WHERE match_id=? AND server_id=? AND started=0")) {
                    update.setString(1, matchId.toString()); update.setString(2, serverId);
                    if (update.executeUpdate() == 0) { connection.rollback(); return false; }
                }
                try (PreparedStatement select = connection.prepareStatement("SELECT subject_type,subject_id FROM cloudteam_competition_entries WHERE match_id=? AND entry_state='RESERVED'")) {
                    select.setString(1, matchId.toString());
                    try (ResultSet rows = select.executeQuery()) {
                        while (rows.next()) if (isBanned(connection, rows.getString(1), rows.getString(2))) { connection.rollback(); return false; }
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement("UPDATE cloudteam_competition_entries SET entry_state='PLAYED' WHERE match_id=? AND entry_state='RESERVED'")) {
                    statement.setString(1, matchId.toString());
                    if (statement.executeUpdate() == 0) { connection.rollback(); return false; }
                }
                connection.commit(); return true;
            } catch (SQLException error) { connection.rollback(); throw error; }
        }
    }

    /** 仅供状态机确认尚未 RUNNING 时调用，也回滚已记开赛但回调尚未完成的竞态。 */
    public void releaseReservation(UUID matchId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit(); connection.setAutoCommit(false);
            try {
                // 锁住父比赛行，同场重复取消只会有一个事务取到可返还记录。
                try (PreparedStatement lock = connection.prepareStatement("UPDATE cloudteam_competition_matches SET started=started WHERE match_id=?")) {
                    lock.setString(1, matchId.toString()); lock.executeUpdate();
                }
                try (PreparedStatement claim = connection.prepareStatement("UPDATE cloudteam_competition_entries SET entry_state='RELEASING' WHERE match_id=? AND entry_state IN ('RESERVED','PLAYED')")) {
                    claim.setString(1, matchId.toString()); claim.executeUpdate();
                }
                try (PreparedStatement select = connection.prepareStatement("SELECT day_key,subject_type,subject_id FROM cloudteam_competition_entries WHERE match_id=? AND entry_state='RELEASING'")) {
                    select.setString(1, matchId.toString());
                    try (ResultSet rows = select.executeQuery()) {
                        while (rows.next()) try (PreparedStatement decrement = connection.prepareStatement("UPDATE cloudteam_competition_quota SET used=CASE WHEN used>0 THEN used-1 ELSE 0 END WHERE day_key=? AND subject_type=? AND subject_id=?")) {
                            decrement.setString(1, rows.getString(1)); decrement.setString(2, rows.getString(2)); decrement.setString(3, rows.getString(3)); decrement.executeUpdate();
                        }
                    }
                }
                try (PreparedStatement delete = connection.prepareStatement("DELETE FROM cloudteam_competition_entries WHERE match_id=? AND entry_state='RELEASING'")) {
                    delete.setString(1, matchId.toString()); delete.executeUpdate();
                }
                try (PreparedStatement delete = connection.prepareStatement("DELETE FROM cloudteam_competition_matches WHERE match_id=?")) {
                    delete.setString(1, matchId.toString()); delete.executeUpdate();
                }
                connection.commit();
            } catch (SQLException error) { connection.rollback(); throw error; }
            finally { connection.setAutoCommit(originalAutoCommit); }
        }
    }

    /** 奖励账本先落库再调用 Vault，以防比赛结束回调或重载造成重复发奖。 */
    public boolean claimPayout(UUID matchId, UUID player, long amount) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement("INSERT INTO cloudteam_competition_payouts(match_id,player_uuid,amount,created_at) VALUES(?,?,?,?)")) {
                    statement.setString(1, matchId.toString()); statement.setString(2, player.toString());
                    statement.setLong(3, amount); statement.setLong(4, System.currentTimeMillis()); statement.executeUpdate();
                }
                try (PreparedStatement status = connection.prepareStatement("INSERT INTO cloudteam_competition_payment_status(match_id,player_uuid,payment_state,updated_at) VALUES(?,?,'PENDING',?)")) {
                    status.setString(1, matchId.toString()); status.setString(2, player.toString()); status.setLong(3, System.currentTimeMillis()); status.executeUpdate();
                }
                connection.commit(); return true;
            } catch (SQLException error) { connection.rollback(); throw error; }
        } catch (SQLException error) {
            if (isUniqueViolation(error)) return false;
            throw error;
        }
    }

    /** 先持久化支付中状态，停服后的 PAYING 一律人工核对，不盲目重发。 */
    public boolean beginPayout(UUID match, UUID player) throws SQLException {
        try (Connection connection = database.openConnection(); PreparedStatement update = connection.prepareStatement(
                "UPDATE cloudteam_competition_payment_status SET payment_state='PAYING',updated_at=? WHERE match_id=? AND player_uuid=? AND payment_state='PENDING'")) {
            update.setLong(1, System.currentTimeMillis()); update.setString(2, match.toString()); update.setString(3, player.toString()); return update.executeUpdate() == 1;
        }
    }

    /** 只提供核查清单，绝不自动重放可能已经成功的 Vault 调用。 */
    public List<String> unsettledPayouts() throws SQLException {
        List<String> result = new ArrayList<>();
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(
                "SELECT p.match_id,p.player_uuid,p.amount,s.payment_state FROM cloudteam_competition_payouts p LEFT JOIN cloudteam_competition_payment_status s ON p.match_id=s.match_id AND p.player_uuid=s.player_uuid WHERE s.payment_state IS NULL OR s.payment_state<>'PAID' ORDER BY p.created_at DESC LIMIT 20");
             ResultSet rows = query.executeQuery()) {
            while (rows.next()) result.add("比赛=" + rows.getString(1) + " 玩家=" + rows.getString(2)
                    + " 金额=" + rows.getLong(3) + " 状态=" + (rows.getString(4) == null ? "LEGACY_UNKNOWN" : rows.getString(4)));
        }
        return List.copyOf(result);
    }

    public void finishPayout(UUID match, UUID player, String status) throws SQLException {
        if (!status.equals("PAID") && !status.equals("UNCERTAIN")) throw new IllegalArgumentException("无效支付状态");
        try (Connection connection = database.openConnection(); PreparedStatement update = connection.prepareStatement(
                "UPDATE cloudteam_competition_payment_status SET payment_state=?,updated_at=? WHERE match_id=? AND player_uuid=? AND payment_state='PAYING'")) {
            update.setString(1, status); update.setLong(2, System.currentTimeMillis()); update.setString(3, match.toString()); update.setString(4, player.toString()); update.executeUpdate();
        }
    }

    private boolean isBanned(Connection connection, String type, String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM cloudteam_competition_bans WHERE subject_type=? AND subject_id=?")) {
            statement.setString(1, type); statement.setString(2, id);
            try (ResultSet result = statement.executeQuery()) { return result.next(); }
        }
    }

    private void ensureQuota(Connection connection, String day, Quota quota) throws SQLException {
        String sql = database.type() == StorageSettings.Type.MYSQL
                ? "INSERT IGNORE INTO cloudteam_competition_quota(day_key,subject_type,subject_id,used) VALUES(?,?,?,0)"
                : "INSERT OR IGNORE INTO cloudteam_competition_quota(day_key,subject_type,subject_id,used) VALUES(?,?,?,0)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, day); statement.setString(2, quota.type); statement.setString(3, quota.id); statement.executeUpdate();
        }
    }

    private int lockQuota(Connection connection, String day, Quota quota) throws SQLException {
        String suffix = database.type() == StorageSettings.Type.MYSQL ? " FOR UPDATE" : "";
        try (PreparedStatement statement = connection.prepareStatement("SELECT used FROM cloudteam_competition_quota WHERE day_key=? AND subject_type=? AND subject_id=?" + suffix)) {
            statement.setString(1, day); statement.setString(2, quota.type); statement.setString(3, quota.id);
            try (ResultSet result = statement.executeQuery()) { return result.next() ? result.getInt(1) : 0; }
        }
    }

    private boolean isUniqueViolation(SQLException error) {
        String message = error.getMessage();
        return "23505".equals(error.getSQLState()) || "23000".equals(error.getSQLState())
                || message != null && (message.toLowerCase(java.util.Locale.ROOT).contains("unique")
                || message.toLowerCase(java.util.Locale.ROOT).contains("duplicate"));
    }

    private record Quota(String type, String id, int limit) { }
    public enum ReserveResult { SUCCESS, BANNED, TEAM_LIMIT, PLAYER_LIMIT }
}
