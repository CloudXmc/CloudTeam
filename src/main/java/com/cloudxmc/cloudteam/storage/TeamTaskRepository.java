package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.model.TaskDailyStatus;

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
        return create(playerUuid, teamId, type, type.target(), type.durationSeconds(), now, false);
    }

    public Optional<TeamTaskRecord> createProfessionTask(
            UUID playerUuid, UUID teamId, TeamTaskType type, long target, long durationSeconds,
            long now) throws SQLException {
        if (!type.professional()) throw new TaskEligibilityException(
                TaskEligibilityException.Reason.WRONG_PROFESSION);
        return create(playerUuid, teamId, type, target, durationSeconds, now, true);
    }

    private Optional<TeamTaskRecord> create(
            UUID playerUuid, UUID teamId, TeamTaskType type, long target, long durationSeconds,
            long now, boolean professional) throws SQLException {
        try (Connection connection = database.openConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                if (professional) validateMembership(connection, playerUuid, teamId, type);
                Optional<TeamTaskRecord> existing =
                        findActive(connection, playerUuid, now);
                if (existing.isPresent()) {
                    if (!existing.get().expired(now)) {
                        connection.rollback();
                        return Optional.empty();
                    }
                    fail(connection, existing.get().id(), now);
                }
                if (professional && dailyStatus(connection, playerUuid, now).completed(type)) {
                    throw new TaskEligibilityException(TaskEligibilityException.Reason.DAILY_COMPLETED);
                }
                TeamTaskRecord task = new TeamTaskRecord(
                        UUID.randomUUID(),
                        playerUuid,
                        teamId,
                        type,
                        "ACTIVE",
                        0L,
                        target,
                        now,
                        now + durationSeconds * 1000L,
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
                    statement.setLong(6, target);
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

    private void validateMembership(Connection connection, UUID uuid, UUID teamId, TeamTaskType type)
            throws SQLException {
        // SQLite 先取得写事务，避免读快照升级失败；MySQL 对成员行加写锁后校验。
        try (var lock = connection.prepareStatement(
                "UPDATE cloudteam_members SET member_level=member_level WHERE player_uuid=?")) {
            lock.setString(1, uuid.toString());
            lock.executeUpdate();
        }
        String suffix = database.type() == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                ? " FOR UPDATE" : "";
        try (var statement = connection.prepareStatement("""
                SELECT m.team_id, p.profession FROM cloudteam_members m
                JOIN cloudteam_player_profiles p ON p.player_uuid=m.player_uuid
                WHERE m.player_uuid=?
                """ + suffix)) {
            statement.setString(1, uuid.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next() || !teamId.toString().equals(rows.getString("team_id"))) {
                    throw new TaskEligibilityException(TaskEligibilityException.Reason.NOT_IN_TEAM);
                }
                if (!type.profession().id().equalsIgnoreCase(rows.getString("profession"))) {
                    throw new TaskEligibilityException(TaskEligibilityException.Reason.WRONG_PROFESSION);
                }
            }
        }
    }

    public TaskDailyStatus dailyStatus(UUID uuid, long now) throws SQLException {
        try (var connection = database.openConnection()) { return dailyStatus(connection, uuid, now); }
    }

    private TaskDailyStatus dailyStatus(Connection connection, UUID uuid, long now) throws SQLException {
        TaskDailyStatus window = TaskDailyStatus.window(now);
        java.util.Set<Integer> completed = new java.util.HashSet<>();
        try (var statement = connection.prepareStatement("""
                SELECT task_type FROM cloudteam_tasks
                WHERE player_uuid=? AND task_status='COMPLETED' AND completed_at>=? AND completed_at<?
                """)) {
            statement.setString(1, uuid.toString());
            statement.setLong(2, window.dayStart());
            statement.setLong(3, window.nextReset());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) TeamTaskType.byId(rows.getString(1))
                        .filter(TeamTaskType::professional).ifPresent(type -> completed.add(type.tier()));
            }
        }
        return new TaskDailyStatus(completed, window.dayStart(), window.nextReset());
    }

    public ProgressResult addProgress(
            UUID playerUuid,
            TeamTaskType type,
            long amount,
            long now
    ) throws SQLException {
        return addProgress(playerUuid, null, type, amount, now);
    }

    /** 指定任务 ID，旧会话的进度绝不应用到新任务。 */
    public ProgressResult addProgress(
            UUID playerUuid, UUID expectedTaskId, TeamTaskType type, long amount, long now
    ) throws SQLException {
        if (amount <= 0L) return ProgressResult.none();
        try (Connection connection = database.openConnection()) {
          for (int attempt = 0; attempt < 32; attempt++) {
            Optional<TeamTaskRecord> found =
                    findActive(connection, playerUuid, now);
            if (found.isEmpty() || found.get().type() != type
                    || expectedTaskId != null && !expectedTaskId.equals(found.get().id())) {
                return ProgressResult.none();
            }
            TeamTaskRecord task = found.get();
            if (task.expired(now)) {
                fail(connection, task.id(), now);
                return new ProgressResult(ProgressStatus.EXPIRED, task, false);
            }
            long progress = task.progress() + Math.min(amount, task.target() - task.progress());
            boolean completed = progress >= task.target();
            // 比较旧进度并写入完整新快照，避免 MySQL 的 SET 从左到右求值导致提前完成。
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE cloudteam_tasks
                    SET progress = ?, task_status = ?, completed_at = ?, active_slot = ?
                    WHERE id = ? AND task_status = 'ACTIVE' AND deadline_at > ? AND progress = ?
                    """)) {
                statement.setLong(1, progress);
                statement.setString(2, completed ? "COMPLETED" : "ACTIVE");
                if (completed) statement.setLong(3, now);
                else statement.setNull(3, java.sql.Types.BIGINT);
                statement.setString(4, completed ? null : playerUuid.toString());
                statement.setString(5, task.id().toString());
                statement.setLong(6, now);
                statement.setLong(7, task.progress());
                if (statement.executeUpdate() != 1) {
                    continue;
                }
            }
            TeamTaskRecord updated = new TeamTaskRecord(task.id(), task.playerUuid(), task.teamId(),
                    task.type(), completed ? "COMPLETED" : "ACTIVE", progress, task.target(),
                    task.acceptedAt(), task.deadlineAt(), completed ? now : null);
            return new ProgressResult(
                    completed ? ProgressStatus.COMPLETED : ProgressStatus.UPDATED,
                    updated, completed);
          }
          throw new SQLException("任务进度并发更新次数过多，请稍后重试");
        }
    }

    public boolean abandonTask(UUID taskId, UUID playerUuid, long now) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE cloudteam_tasks
                     SET task_status = 'ABANDONED', active_slot = NULL, completed_at = ?
                     WHERE id = ? AND player_uuid = ? AND task_status = 'ACTIVE'
                     """)) {
            statement.setLong(1, now);
            statement.setString(2, taskId.toString());
            statement.setString(3, playerUuid.toString());
            return statement.executeUpdate() == 1;
        }
    }

    /** 只清理退出时间之前的遗留任务，迟到的清理不会取消较新的任务。 */
    public void abandonActiveBefore(UUID playerUuid, long cutoff) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE cloudteam_tasks
                     SET task_status = 'ABANDONED', active_slot = NULL, completed_at = ?
                     WHERE player_uuid = ? AND task_status = 'ACTIVE' AND accepted_at <= ?
                     """)) {
            statement.setLong(1, cutoff);
            statement.setString(2, playerUuid.toString());
            statement.setLong(3, cutoff);
            statement.executeUpdate();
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
                "DELETE FROM cloudteam_tasks WHERE player_uuid = ? AND task_status <> 'COMPLETED'",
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
                "DELETE FROM cloudteam_tasks WHERE team_id = ? AND task_status <> 'COMPLETED'",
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
