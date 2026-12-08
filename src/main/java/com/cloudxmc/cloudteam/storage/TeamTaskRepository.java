package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import com.cloudxmc.cloudteam.model.TeamTaskType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

public final class TeamTaskRepository {

    private final DatabaseManager database;

    public TeamTaskRepository(DatabaseManager database) {
        this.database = database;
    }

    public Optional<TeamTaskRecord> findActive(
            UUID playerUuid,
            long now
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            return findActive(connection, playerUuid, now);
        }
    }

    public Optional<TeamTaskRecord> create(
            UUID playerUuid,
            UUID teamId,
            TeamTaskType type,
            long now
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                Optional<TeamTaskRecord> existing =
                        findActive(connection, playerUuid, now);
                if (existing.isPresent()) {
                    if (!existing.get().expired(now)) {
                        connection.rollback();
                        return Optional.empty();
                    }
                    fail(connection, existing.get().id(), now);
                }
                TeamTaskRecord task = new TeamTaskRecord(
                        UUID.randomUUID(),
                        playerUuid,
                        teamId,
                        type,
                        "ACTIVE",
                        0L,
                        type.target(),
                        now,
                        now + type.durationSeconds() * 1000L,
                        null);
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO cloudteam_tasks
                            (id, player_uuid, active_slot, team_id, task_type, task_status,
                             progress, target, accepted_at, deadline_at, completed_at)
                        VALUES (?, ?, ?, ?, ?, 'ACTIVE', 0, ?, ?, ?, NULL)
                        """)) {
                    statement.setString(1, task.id().toString());
                    statement.setString(2, playerUuid.toString());
                    statement.setString(3, playerUuid.toString());
                    statement.setString(4, teamId.toString());
                    statement.setString(5, type.id());
                    statement.setLong(6, type.target());
                    statement.setLong(7, now);
                    statement.setLong(8, task.deadlineAt());
                    statement.executeUpdate();
                }
                connection.commit();
                return Optional.of(task);
            } catch (SQLException exception) {
                connection.rollback();
                if (isUniqueViolation(exception)) return Optional.empty();
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    public ProgressResult addProgress(
            UUID playerUuid,
            TeamTaskType type,
            long amount,
            long now
    ) throws SQLException {
        if (amount <= 0L) return ProgressResult.none();
        try (Connection connection = database.openConnection()) {
            Optional<TeamTaskRecord> found =
                    findActive(connection, playerUuid, now);
            if (found.isEmpty() || found.get().type() != type) {
                return ProgressResult.none();
            }
            TeamTaskRecord task = found.get();
            if (task.expired(now)) {
                fail(connection, task.id(), now);
                return new ProgressResult(ProgressStatus.EXPIRED, task, false);
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE cloudteam_tasks
                    SET progress = CASE
                            WHEN progress + ? >= target THEN target
                            ELSE progress + ?
                        END,
                        task_status = CASE
                            WHEN progress + ? >= target THEN 'COMPLETED'
                            ELSE 'ACTIVE'
                        END,
                        completed_at = CASE
                            WHEN progress + ? >= target THEN ?
                            ELSE NULL
                        END,
                        active_slot = CASE
                            WHEN progress + ? >= target THEN NULL
                            ELSE player_uuid
                        END
                    WHERE id = ? AND task_status = 'ACTIVE' AND deadline_at > ?
                    """)) {
                statement.setLong(1, amount);
                statement.setLong(2, amount);
                statement.setLong(3, amount);
                statement.setLong(4, amount);
                statement.setLong(5, now);
                statement.setLong(6, amount);
                statement.setString(7, task.id().toString());
                statement.setLong(8, now);
                if (statement.executeUpdate() != 1) {
                    return ProgressResult.none();
                }
            }
            TeamTaskRecord updated = findById(connection, task.id())
                    .orElseThrow(() -> new SQLException("任务更新后不存在"));
            boolean completed = !updated.active();
            return new ProgressResult(
                    completed ? ProgressStatus.COMPLETED : ProgressStatus.UPDATED,
                    updated, completed);
        }
    }

    private Optional<TeamTaskRecord> findById(
            Connection connection,
            UUID taskId
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM cloudteam_tasks WHERE id = ?")) {
            statement.setString(1, taskId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(read(result)) : Optional.empty();
            }
        }
    }

    public void failExpired(UUID playerUuid, long now) throws SQLException {
        try (Connection connection = database.openConnection()) {
            Optional<TeamTaskRecord> active = findActive(connection, playerUuid, now);
            if (active.isEmpty() || !active.get().expired(now)) return;
            fail(connection, active.get().id(), now);
        }
    }

    public void deleteForPlayer(UUID playerUuid) throws SQLException {
        executeDelete(
                "DELETE FROM cloudteam_tasks WHERE player_uuid = ?",
                statement -> statement.setString(1, playerUuid.toString()));
    }

    public boolean deleteActiveForPlayer(UUID playerUuid) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     DELETE FROM cloudteam_tasks
                     WHERE player_uuid = ? AND task_status = 'ACTIVE'
                     """)) {
            statement.setString(1, playerUuid.toString());
            return statement.executeUpdate() > 0;
        }
    }

    public void deleteForTeam(UUID teamId) throws SQLException {
        executeDelete(
                "DELETE FROM cloudteam_tasks WHERE team_id = ?",
                statement -> statement.setString(1, teamId.toString()));
    }

    private Optional<TeamTaskRecord> findActive(
            Connection connection,
            UUID playerUuid,
            long now
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT * FROM cloudteam_tasks
                WHERE player_uuid = ? AND task_status = 'ACTIVE'
                ORDER BY accepted_at DESC LIMIT 1
                """)) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(read(result))
                        : Optional.empty();
            }
        }
    }

    private TeamTaskRecord read(ResultSet result) throws SQLException {
        long completedValue = result.getLong("completed_at");
        Long completed = result.wasNull() ? null : completedValue;
        return new TeamTaskRecord(
                UUID.fromString(result.getString("id")),
                UUID.fromString(result.getString("player_uuid")),
                UUID.fromString(result.getString("team_id")),
                TeamTaskType.byId(result.getString("task_type")).orElseThrow(),
                result.getString("task_status"),
                result.getLong("progress"),
                result.getLong("target"),
                result.getLong("accepted_at"),
                result.getLong("deadline_at"),
                completed);
    }

    private void fail(Connection connection, UUID taskId, long now)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE cloudteam_tasks
                SET task_status = 'FAILED', completed_at = ?, active_slot = NULL
                WHERE id = ? AND task_status = 'ACTIVE'
                """)) {
            statement.setLong(1, now);
            statement.setString(2, taskId.toString());
            statement.executeUpdate();
        }
    }

    private void executeDelete(String sql, StatementBinder binder)
            throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            statement.executeUpdate();
        }
    }

    private boolean isUniqueViolation(SQLException exception) {
        String message = exception.getMessage();
        return "23505".equals(exception.getSQLState())
                || message != null && message.toLowerCase(java.util.Locale.ROOT)
                .contains("unique");
    }

    public enum ProgressStatus {
        NONE,
        UPDATED,
        COMPLETED,
        EXPIRED
    }

    public record ProgressResult(
            ProgressStatus status,
            TeamTaskRecord task,
            boolean completed
    ) {
        public static ProgressResult none() {
            return new ProgressResult(ProgressStatus.NONE, null, false);
        }
    }

    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement statement) throws SQLException;
    }
}
