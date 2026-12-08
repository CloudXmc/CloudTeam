package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.model.TeamSyncEvent;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class TeamSyncRepository {

    private final DatabaseManager database;

    public TeamSyncRepository(DatabaseManager database) {
        this.database = database;
    }

    public UUID publish(
            String serverId,
            UUID teamId,
            String eventType,
            String payload,
            long expiresAt
    ) throws SQLException {
        UUID eventId = UUID.randomUUID();
        long now = System.currentTimeMillis();
        try (Connection connection = database.openConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO cloudteam_sync_events
                            (event_id, server_id, team_id, event_type, payload,
                             created_at, expires_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """)) {
                    statement.setString(1, eventId.toString());
                    statement.setString(2, serverId);
                    statement.setString(3, teamId.toString());
                    statement.setString(4, eventType);
                    statement.setString(5, payload);
                    statement.setLong(6, now);
                    statement.setLong(7, expiresAt);
                    statement.executeUpdate();
                }
                // 发布服已在业务层完成本地刷新与聊天投递。
                // 在同一事务内确认自身事件，避免轮询线程读到尚未 ACK 的事件。
                insertAck(connection, eventId, serverId, now);
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
        return eventId;
    }

    public List<TeamSyncEvent> pending(
            String serverId,
            long now,
            int limit
    ) throws SQLException {
        String sql = """
                SELECT e.* FROM cloudteam_sync_events e
                WHERE e.expires_at > ?
                  AND NOT EXISTS (
                      SELECT 1 FROM cloudteam_sync_acks a
                      WHERE a.event_id = e.event_id AND a.server_id = ?
                  )
                ORDER BY e.created_at ASC
                LIMIT ?
                """;
        List<TeamSyncEvent> events = new ArrayList<>();
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, now);
            statement.setString(2, serverId);
            statement.setInt(3, Math.max(1, limit));
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    events.add(new TeamSyncEvent(
                            UUID.fromString(result.getString("event_id")),
                            result.getString("server_id"),
                            UUID.fromString(result.getString("team_id")),
                            result.getString("event_type"),
                            result.getString("payload"),
                            result.getLong("created_at"),
                            result.getLong("expires_at")));
                }
            }
        }
        return List.copyOf(events);
    }

    public void acknowledge(UUID eventId, String serverId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            insertAck(connection, eventId, serverId, System.currentTimeMillis());
        }
    }

    public void cleanup(long before) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM cloudteam_sync_events WHERE expires_at < ?")) {
            statement.setLong(1, before);
            statement.executeUpdate();
        }
    }

    private void insertAck(
            Connection connection,
            UUID eventId,
            String serverId,
            long processedAt
    ) throws SQLException {
        String sql = database.type() == StorageSettings.Type.MYSQL
                ? """
                  INSERT INTO cloudteam_sync_acks(event_id, server_id, processed_at)
                  VALUES (?, ?, ?)
                  ON DUPLICATE KEY UPDATE processed_at = VALUES(processed_at)
                  """
                : """
                  INSERT INTO cloudteam_sync_acks(event_id, server_id, processed_at)
                  VALUES (?, ?, ?)
                  ON CONFLICT(event_id, server_id) DO UPDATE SET
                      processed_at = excluded.processed_at
                  """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, eventId.toString());
            statement.setString(2, serverId);
            statement.setLong(3, processedAt);
            statement.executeUpdate();
        }
    }
}
