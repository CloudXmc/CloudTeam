package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.config.StorageSettings;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DatabaseManager {

    private final JavaPlugin plugin;
    private final CloudTeamConfig config;
    private final AtomicBoolean ready = new AtomicBoolean(false);
    private StorageSettings settings;
    private Path sqlitePath;
    private java.sql.Driver mysqlDriver;

    public DatabaseManager(JavaPlugin plugin, CloudTeamConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void initialize() throws Exception {
        settings = config.storage();
        if (settings.type() == StorageSettings.Type.SQLITE) {
            Class.forName("org.sqlite.JDBC");
            File dataFolder = plugin.getDataFolder();
            if (!dataFolder.exists() && !dataFolder.mkdirs()) {
                throw new IllegalStateException("无法创建插件数据目录");
            }
            sqlitePath = dataFolder.toPath().resolve(settings.sqliteFile()).toAbsolutePath();
        } else {
            Path driverPath = plugin.getDataFolder().toPath()
                    .resolve(settings.mysql().driverJar())
                    .toAbsolutePath();
            mysqlDriver = RuntimeLibraryLoader.loadJdbcDriver(
                    driverPath,
                    settings.mysql().driverDownloadUrl(),
                    "org.mariadb.jdbc.Driver",
                    getClass().getClassLoader());
        }
        createSchema();
        ready.set(true);
        plugin.getLogger().info("数据库初始化完成：" + settings.type());
    }

    public boolean ready() {
        return ready.get();
    }

    public Connection openConnection() throws SQLException {
        if (settings == null) throw new SQLException("数据库尚未初始化");
        if (settings.type() == StorageSettings.Type.SQLITE) {
            Properties properties = new Properties();
            properties.setProperty("foreign_keys", "true");
            properties.setProperty("busy_timeout", "5000");
            Connection connection = DriverManager.getConnection(
                    "jdbc:sqlite:" + sqlitePath, properties);
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
                statement.execute("PRAGMA busy_timeout = 5000");
            }
            return connection;
        }
        StorageSettings.MysqlSettings mysql = settings.mysql();
        String url = "jdbc:mariadb://" + mysql.host() + ":" + mysql.port() + "/"
                + mysql.database()
                + "?useUnicode=true&characterEncoding=utf8"
                + "&useSSL=" + mysql.useSsl()
                + "&connectTimeout=" + mysql.connectionTimeoutMs()
                + "&permitPublicKeyRetrieval=true";
        Properties properties = new Properties();
        properties.setProperty("user", mysql.username());
        properties.setProperty("password", mysql.password());
        return mysqlDriver.connect(url, properties);
    }

    public StorageSettings.Type type() {
        return settings.type();
    }

    public void close() {
        ready.set(false);
    }

    private void createSchema() throws SQLException {
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_teams (
                        id VARCHAR(36) PRIMARY KEY,
                        name VARCHAR(255) NOT NULL,
                        name_key VARCHAR(191) NOT NULL UNIQUE,
                        leader_uuid VARCHAR(36) NOT NULL,
                        leader_name VARCHAR(64) NOT NULL,
                        member_limit INT NOT NULL,
                        team_level INT NOT NULL,
                        team_experience BIGINT NOT NULL,
                        notice VARCHAR(512) NOT NULL,
                        description VARCHAR(512) NOT NULL,
                        logo_data TEXT,
                        status VARCHAR(16) NOT NULL,
                        creation_cost BIGINT NOT NULL,
                        created_at BIGINT NOT NULL,
                        updated_at BIGINT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_members (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        team_id VARCHAR(36) NOT NULL,
                        player_name VARCHAR(64) NOT NULL,
                        team_role VARCHAR(16) NOT NULL,
                        member_level INT NOT NULL,
                        member_experience BIGINT NOT NULL,
                        joined_at BIGINT NOT NULL,
                        CONSTRAINT fk_cloudteam_member_team
                            FOREIGN KEY (team_id) REFERENCES cloudteam_teams(id)
                            ON DELETE CASCADE
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_player_profiles (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        player_name VARCHAR(64) NOT NULL,
                        profession VARCHAR(32) NOT NULL,
                        profession_level INT NOT NULL,
                        profession_experience BIGINT NOT NULL,
                        updated_at BIGINT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_checkins (
                        player_uuid VARCHAR(36) NOT NULL,
                        team_id VARCHAR(36) NOT NULL,
                        checkin_date VARCHAR(10) NOT NULL,
                        lp_group VARCHAR(64) NOT NULL,
                        progress_awarded BIGINT NOT NULL,
                        created_at BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, checkin_date)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_creation_payments (
                        payment_id VARCHAR(36) PRIMARY KEY,
                        team_id VARCHAR(36) NOT NULL,
                        player_uuid VARCHAR(36) NOT NULL,
                        cost BIGINT NOT NULL,
                        payment_state VARCHAR(24) NOT NULL,
                        created_at BIGINT NOT NULL,
                        updated_at BIGINT NOT NULL,
                        CONSTRAINT fk_cloudteam_payment_team
                            FOREIGN KEY (team_id) REFERENCES cloudteam_teams(id)
                            ON DELETE CASCADE
                    )
                    """);
            createIndex(
                    statement,
                    "idx_cloudteam_members_team",
                    "cloudteam_members(team_id)");
            createIndex(
                    statement,
                    "idx_cloudteam_teams_status",
                    "cloudteam_teams(status)");
        }
    }

    private void createIndex(Statement statement, String name, String expression)
            throws SQLException {
        try {
            if (settings.type() == StorageSettings.Type.SQLITE) {
                statement.execute("CREATE INDEX IF NOT EXISTS " + name
                        + " ON " + expression);
            } else {
                statement.execute("CREATE INDEX " + name + " ON " + expression);
            }
        } catch (SQLException exception) {
            if (!isAlreadyExists(exception)) throw exception;
        }
    }

    private boolean isAlreadyExists(SQLException exception) {
        String message = exception.getMessage();
        return message != null && message.toLowerCase(java.util.Locale.ROOT)
                .contains("already exist");
    }
}
