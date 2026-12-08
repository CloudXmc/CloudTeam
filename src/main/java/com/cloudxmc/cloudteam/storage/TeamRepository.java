package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.config.TeamSettings;
import com.cloudxmc.cloudteam.model.CheckinResult;
import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamRole;
import com.cloudxmc.cloudteam.model.TeamTier;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public final class TeamRepository {

    private final DatabaseManager database;
    private final TeamSettings teamSettings;

    public TeamRepository(DatabaseManager database, TeamSettings teamSettings) {
        this.database = database;
        this.teamSettings = teamSettings;
    }

    public PlayerProfile findProfile(UUID playerUuid, String playerName) throws SQLException {
        String sql = """
                SELECT profession, profession_level, profession_experience
                FROM cloudteam_player_profiles WHERE player_uuid = ?
                """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return PlayerProfile.empty(playerUuid, playerName);
                ProfessionType profession = ProfessionType
                        .byId(result.getString("profession"))
                        .orElse(null);
                return new PlayerProfile(
                        playerUuid,
                        playerName,
                        profession,
                        result.getInt("profession_level"),
                        result.getLong("profession_experience"));
            }
        }
    }

    public void saveProfession(UUID playerUuid, String playerName, ProfessionType profession)
            throws SQLException {
        String sql = database.type() == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                ? """
                  INSERT INTO cloudteam_player_profiles
                      (player_uuid, player_name, profession, profession_level,
                       profession_experience, updated_at)
                  VALUES (?, ?, ?, 1, 0, ?)
                  ON DUPLICATE KEY UPDATE
                      player_name = VALUES(player_name),
                      profession = VALUES(profession),
                      updated_at = VALUES(updated_at)
                  """
                : """
                  INSERT INTO cloudteam_player_profiles
                      (player_uuid, player_name, profession, profession_level,
                       profession_experience, updated_at)
                  VALUES (?, ?, ?, 1, 0, ?)
                  ON CONFLICT(player_uuid) DO UPDATE SET
                      player_name = excluded.player_name,
                      profession = excluded.profession,
                      updated_at = excluded.updated_at
                  """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerUuid.toString());
            statement.setString(2, playerName);
            statement.setString(3, profession.id());
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }

    public Optional<TeamRecord> findTeamByPlayer(UUID playerUuid) throws SQLException {
        String sql = """
                SELECT t.*,
                       (SELECT COUNT(*) FROM cloudteam_members cm WHERE cm.team_id = t.id)
                           AS member_count
                FROM cloudteam_teams t
                JOIN cloudteam_members m ON m.team_id = t.id
                WHERE m.player_uuid = ? AND t.status = 'ACTIVE'
                """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readTeam(result)) : Optional.empty();
            }
        }
    }

    public Optional<TeamRecord> findTeamByNameKey(String nameKey) throws SQLException {
        String sql = """
                SELECT t.*,
                       (SELECT COUNT(*) FROM cloudteam_members cm WHERE cm.team_id = t.id)
                           AS member_count
                FROM cloudteam_teams t
                WHERE t.name_key = ? AND t.status IN ('ACTIVE', 'PAYMENT_PENDING')
                """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, nameKey);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readTeam(result)) : Optional.empty();
            }
        }
    }

    public ReservationResult reserveTeam(
            UUID playerUuid,
            String playerName,
            String name,
            String nameKey,
            TeamTier tier,
            long cost
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                if (hasMember(connection, playerUuid)) {
                    connection.rollback();
                    return ReservationResult.memberExists();
                }
                if (nameExists(connection, nameKey)) {
                    connection.rollback();
                    return ReservationResult.duplicateExists();
                }
                UUID teamId = UUID.randomUUID();
                String paymentId = UUID.randomUUID().toString();
                long now = System.currentTimeMillis();
                try (PreparedStatement insertTeam = connection.prepareStatement("""
                        INSERT INTO cloudteam_teams
                            (id, name, name_key, leader_uuid, leader_name, member_limit,
                             team_level, team_experience, notice, description, logo_data,
                             status, creation_cost, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, 1, 0, '', '', NULL,
                                'PAYMENT_PENDING', ?, ?, ?)
                        """)) {
                    insertTeam.setString(1, teamId.toString());
                    insertTeam.setString(2, name);
                    insertTeam.setString(3, nameKey);
                    insertTeam.setString(4, playerUuid.toString());
                    insertTeam.setString(5, playerName);
                    insertTeam.setInt(6, tier.memberLimit());
                    insertTeam.setLong(7, cost);
                    insertTeam.setLong(8, now);
                    insertTeam.setLong(9, now);
                    insertTeam.executeUpdate();
                }
                try (PreparedStatement insertPayment = connection.prepareStatement("""
                        INSERT INTO cloudteam_creation_payments
                            (payment_id, team_id, player_uuid, cost, payment_state,
                             created_at, updated_at)
                        VALUES (?, ?, ?, ?, 'RESERVED', ?, ?)
                        """)) {
                    insertPayment.setString(1, paymentId);
                    insertPayment.setString(2, teamId.toString());
                    insertPayment.setString(3, playerUuid.toString());
                    insertPayment.setLong(4, cost);
                    insertPayment.setLong(5, now);
                    insertPayment.setLong(6, now);
                    insertPayment.executeUpdate();
                }
                connection.commit();
                return ReservationResult.success(teamId, paymentId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public void markPaymentWithdrawn(String paymentId) throws SQLException {
        updatePaymentState(paymentId, "WITHDRAWN");
    }

    public void markPaymentRefunded(String paymentId) throws SQLException {
        updatePaymentState(paymentId, "REFUNDED");
    }

    public void activateReservedTeam(
            UUID teamId,
            String paymentId,
            UUID playerUuid,
            String playerName
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long now = System.currentTimeMillis();
                try (PreparedStatement team = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET status = 'ACTIVE', updated_at = ?
                        WHERE id = ? AND status = 'PAYMENT_PENDING'
                        """)) {
                    team.setLong(1, now);
                    team.setString(2, teamId.toString());
                    if (team.executeUpdate() != 1) {
                        throw new SQLException("待支付团队不存在或状态已变化");
                    }
                }
                try (PreparedStatement member = connection.prepareStatement("""
                        INSERT INTO cloudteam_members
                            (player_uuid, team_id, player_name, team_role,
                             member_level, member_experience, joined_at)
                        VALUES (?, ?, ?, 'LEADER', 1, 0, ?)
                        """)) {
                    member.setString(1, playerUuid.toString());
                    member.setString(2, teamId.toString());
                    member.setString(3, playerName);
                    member.setLong(4, now);
                    member.executeUpdate();
                }
                try (PreparedStatement payment = connection.prepareStatement("""
                        UPDATE cloudteam_creation_payments
                        SET payment_state = 'ACTIVE', updated_at = ?
                        WHERE payment_id = ?
                        """)) {
                    payment.setLong(1, now);
                    payment.setString(2, paymentId);
                    payment.executeUpdate();
                }
                connection.commit();
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public void cancelReservation(UUID teamId, String paymentId) {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement payment = connection.prepareStatement(
                        "DELETE FROM cloudteam_creation_payments WHERE payment_id = ?")) {
                    payment.setString(1, paymentId);
                    payment.executeUpdate();
                }
                try (PreparedStatement team = connection.prepareStatement(
                        "DELETE FROM cloudteam_teams WHERE id = ? AND status = 'PAYMENT_PENDING'")) {
                    team.setString(1, teamId.toString());
                    team.executeUpdate();
                }
                connection.commit();
            } catch (SQLException exception) {
                rollbackQuietly(connection);
            } finally {
                restoreAutoCommit(connection);
            }
        } catch (SQLException ignored) {
            // 清理失败时保留 PAYMENT_PENDING，后续可由管理命令检查。
        }
    }

    public CheckinResult checkIn(
            UUID playerUuid,
            UUID teamId,
            LocalDate date,
            long progress,
            String lpGroup
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement member = connection.prepareStatement("""
                        SELECT 1 FROM cloudteam_members
                        WHERE player_uuid = ? AND team_id = ?
                        """)) {
                    member.setString(1, playerUuid.toString());
                    member.setString(2, teamId.toString());
                    try (ResultSet result = member.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return new CheckinResult(
                                    CheckinResult.Status.NOT_IN_TEAM, 0L, 0, 0);
                        }
                    }
                }
                long now = System.currentTimeMillis();
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO cloudteam_checkins
                            (player_uuid, team_id, checkin_date, lp_group,
                             progress_awarded, created_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
                    insert.setString(1, playerUuid.toString());
                    insert.setString(2, teamId.toString());
                    insert.setString(3, date.toString());
                    insert.setString(4, lpGroup);
                    insert.setLong(5, progress);
                    insert.setLong(6, now);
                    insert.executeUpdate();
                } catch (SQLException duplicate) {
                    connection.rollback();
                    if (isUniqueViolation(duplicate)) {
                        return new CheckinResult(
                                CheckinResult.Status.ALREADY_CHECKED_IN, 0L, 0, 0);
                    }
                    throw duplicate;
                }

                int oldLevel;
                long experience;
                String selectSql = database.type()
                        == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                        ? "SELECT team_level, team_experience FROM cloudteam_teams WHERE id = ? FOR UPDATE"
                        : "SELECT team_level, team_experience FROM cloudteam_teams WHERE id = ?";
                try (PreparedStatement select = connection.prepareStatement(selectSql)) {
                    select.setString(1, teamId.toString());
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return new CheckinResult(
                                    CheckinResult.Status.NOT_IN_TEAM, 0L, 0, 0);
                        }
                        oldLevel = result.getInt("team_level");
                        experience = result.getLong("team_experience");
                    }
                }
                int newLevel = oldLevel;
                experience += progress;
                while (newLevel < teamSettings.maxLevel()) {
                    long required = teamSettings.requiredExperience(newLevel);
                    if (required <= 0L || experience < required) break;
                    experience -= required;
                    newLevel++;
                }
                if (newLevel >= teamSettings.maxLevel()) {
                    newLevel = teamSettings.maxLevel();
                    experience = 0L;
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET team_level = ?, team_experience = ?, updated_at = ?
                        WHERE id = ?
                        """)) {
                    update.setInt(1, newLevel);
                    update.setLong(2, experience);
                    update.setLong(3, now);
                    update.setString(4, teamId.toString());
                    update.executeUpdate();
                }
                connection.commit();
                return new CheckinResult(
                        CheckinResult.Status.SUCCESS, progress, oldLevel, newLevel);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    private boolean hasMember(Connection connection, UUID playerUuid) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM cloudteam_members WHERE player_uuid = ?")) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean nameExists(Connection connection, String nameKey) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT 1 FROM cloudteam_teams
                WHERE name_key = ? AND status IN ('ACTIVE', 'PAYMENT_PENDING')
                """)) {
            statement.setString(1, nameKey);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private void updatePaymentState(String paymentId, String state) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE cloudteam_creation_payments
                     SET payment_state = ?, updated_at = ?
                     WHERE payment_id = ?
                     """)) {
            statement.setString(1, state);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, paymentId);
            statement.executeUpdate();
        }
    }

    private TeamRecord readTeam(ResultSet result) throws SQLException {
        return new TeamRecord(
                UUID.fromString(result.getString("id")),
                result.getString("name"),
                result.getString("name_key"),
                UUID.fromString(result.getString("leader_uuid")),
                result.getString("leader_name"),
                result.getInt("member_limit"),
                result.getInt("team_level"),
                result.getLong("team_experience"),
                result.getString("notice"),
                result.getString("description"),
                result.getString("logo_data"),
                result.getInt("member_count"),
                result.getLong("created_at"),
                result.getLong("updated_at"));
    }

    private boolean isUniqueViolation(SQLException exception) {
        return "23505".equals(exception.getSQLState())
                || exception.getMessage() != null
                && exception.getMessage().toLowerCase(java.util.Locale.ROOT)
                .contains("unique");
    }

    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private void restoreAutoCommit(Connection connection) {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
        }
    }

    public record ReservationResult(
            boolean success,
            boolean alreadyInTeam,
            boolean duplicateName,
            UUID teamId,
            String paymentId
    ) {
        public static ReservationResult success(UUID teamId, String paymentId) {
            return new ReservationResult(true, false, false, teamId, paymentId);
        }

        public static ReservationResult memberExists() {
            return new ReservationResult(false, true, false, null, null);
        }

        public static ReservationResult duplicateExists() {
            return new ReservationResult(false, false, true, null, null);
        }
    }
}
