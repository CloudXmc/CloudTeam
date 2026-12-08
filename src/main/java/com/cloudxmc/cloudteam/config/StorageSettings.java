package com.cloudxmc.cloudteam.config;

public record StorageSettings(
        Type type,
        String sqliteFile,
        MysqlSettings mysql,
        int writeRetries,
        long operationTimeoutMs
) {
    public enum Type {
        SQLITE,
        MYSQL
    }

    public record MysqlSettings(
            String host,
            int port,
            String database,
            String username,
            String password,
            boolean useSsl,
            int connectionTimeoutMs,
            String driverJar,
            String driverDownloadUrl
    ) {
    }
}
