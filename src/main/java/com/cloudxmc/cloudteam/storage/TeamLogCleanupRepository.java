package com.cloudxmc.cloudteam.storage;

import java.sql.SQLException;

/** 有界删除过期团队日志；派生表写法同时适用于 SQLite 与 MySQL。 */
public final class TeamLogCleanupRepository {
    private final DatabaseManager database;
    public TeamLogCleanupRepository(DatabaseManager database) { this.database = database; }
    public int deleteExpiredBatch(long cutoff, int limit) throws SQLException {
        try (var connection = database.openConnection(); var statement = connection.prepareStatement("""
                DELETE FROM cloudteam_logs WHERE id IN (
                    SELECT id FROM (
                        SELECT id FROM cloudteam_logs WHERE created_at < ? ORDER BY created_at, id LIMIT ?
                    ) AS expired_logs
                )
                """)) {
            statement.setLong(1, cutoff);
            statement.setInt(2, Math.clamp(limit, 1, 5000));
            return statement.executeUpdate();
        }
    }
}
