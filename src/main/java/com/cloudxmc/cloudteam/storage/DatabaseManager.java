package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.config.StorageSettings;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.logging.Logger;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DatabaseManager {

    private final JavaPlugin plugin;
    private final CloudTeamConfig config;
    private final Path dataFolder;
    private final Logger logger;
    private final AtomicBoolean ready = new AtomicBoolean(false);
    private StorageSettings settings;
    private Path sqlitePath;
    private java.sql.Driver mysqlDriver;

    public DatabaseManager(JavaPlugin plugin, CloudTeamConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.dataFolder = plugin.getDataFolder().toPath();
        this.logger = plugin.getLogger();
    }

    public DatabaseManager(Path dataFolder, Logger logger, StorageSettings settings) {
        this.plugin = null;
        this.config = null;
        this.dataFolder = dataFolder;
        this.logger = logger;
        this.settings = settings;
    }

    public void initialize() throws Exception {
        if (settings == null) settings = config.storage();
        if (settings.type() == StorageSettings.Type.SQLITE) {
            Class.forName("org.sqlite.JDBC");
            File directory = dataFolder.toFile();
            if (!directory.exists() && !directory.mkdirs()) {
                throw new IllegalStateException("无法创建插件数据目录");
            }
            sqlitePath = dataFolder.resolve(settings.sqliteFile()).toAbsolutePath();
        } else {
            Path driverPath = dataFolder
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
        logger.info("数据库初始化完成：" + settings.type());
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
                        creator_uuid VARCHAR(36) NOT NULL DEFAULT '',
                        creator_name VARCHAR(64) NOT NULL DEFAULT '',
                        leader_uuid VARCHAR(36) NOT NULL,
                        leader_name VARCHAR(64) NOT NULL,
                        member_limit INT NOT NULL,
                        team_level INT NOT NULL,
                        team_experience BIGINT NOT NULL,
                        team_total_experience BIGINT NOT NULL DEFAULT 0,
                        notice VARCHAR(512) NOT NULL,
                        description VARCHAR(512) NOT NULL,
                        logo_data TEXT,
                        status VARCHAR(16) NOT NULL,
                        creation_cost BIGINT NOT NULL,
                        join_mode VARCHAR(16) NOT NULL,
                        recruiting INT NOT NULL DEFAULT 1,
                        friendly_fire INT NOT NULL,
                        team_chat INT NOT NULL,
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
                        daily_date VARCHAR(10) NOT NULL DEFAULT '',
                        daily_experience BIGINT NOT NULL DEFAULT 0,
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
                    CREATE TABLE IF NOT EXISTS cloudteam_profession_progress (
                        player_uuid VARCHAR(36) NOT NULL,
                        profession VARCHAR(32) NOT NULL,
                        profession_level INT NOT NULL,
                        profession_experience BIGINT NOT NULL,
                        daily_date VARCHAR(10) NOT NULL,
                        daily_experience BIGINT NOT NULL,
                        updated_at BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, profession)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_discovered_biomes (
                        player_uuid VARCHAR(36) NOT NULL,
                        biome_key VARCHAR(128) NOT NULL,
                        discovered_at BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, biome_key)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_profession_milestones (
                        player_uuid VARCHAR(36) NOT NULL,
                        profession VARCHAR(32) NOT NULL,
                        milestone_level INT NOT NULL,
                        claimed_at BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, profession, milestone_level)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_sync_events (
                        event_id VARCHAR(36) PRIMARY KEY,
                        server_id VARCHAR(64) NOT NULL,
                        team_id VARCHAR(36) NOT NULL,
                        event_type VARCHAR(32) NOT NULL,
                        payload TEXT,
                        created_at BIGINT NOT NULL,
                        expires_at BIGINT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_sync_acks (
                        event_id VARCHAR(36) NOT NULL,
                        server_id VARCHAR(64) NOT NULL,
                        processed_at BIGINT NOT NULL,
                        PRIMARY KEY (event_id, server_id),
                        CONSTRAINT fk_cloudteam_sync_ack_event
                            FOREIGN KEY (event_id) REFERENCES cloudteam_sync_events(event_id)
                            ON DELETE CASCADE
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
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_invitations (
                        id VARCHAR(36) PRIMARY KEY,
                        team_id VARCHAR(36) NOT NULL,
                        inviter_uuid VARCHAR(36) NOT NULL,
                        target_uuid VARCHAR(36) NOT NULL,
                        invitation_status VARCHAR(16) NOT NULL,
                        created_at BIGINT NOT NULL,
                        expires_at BIGINT NOT NULL,
                        resolved_at BIGINT,
                        CONSTRAINT fk_cloudteam_invitation_team
                            FOREIGN KEY (team_id) REFERENCES cloudteam_teams(id)
                            ON DELETE CASCADE
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_applications (
                        id VARCHAR(36) PRIMARY KEY,
                        team_id VARCHAR(36) NOT NULL,
                        player_uuid VARCHAR(36) NOT NULL,
                        player_name VARCHAR(64) NOT NULL,
                        profession VARCHAR(32) NOT NULL,
                        profession_level INT NOT NULL,
                        message VARCHAR(255) NOT NULL,
                        application_status VARCHAR(16) NOT NULL,
                        created_at BIGINT NOT NULL,
                        expires_at BIGINT NOT NULL,
                        resolved_at BIGINT,
                        CONSTRAINT fk_cloudteam_application_team
                            FOREIGN KEY (team_id) REFERENCES cloudteam_teams(id)
                            ON DELETE CASCADE
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_logs (
                        id VARCHAR(36) PRIMARY KEY,
                        team_id VARCHAR(36) NOT NULL,
                        actor_uuid VARCHAR(36) NOT NULL,
                        actor_name VARCHAR(64) NOT NULL,
                        action_type VARCHAR(32) NOT NULL,
                        detail VARCHAR(512) NOT NULL,
                        created_at BIGINT NOT NULL,
                        CONSTRAINT fk_cloudteam_log_team
                            FOREIGN KEY (team_id) REFERENCES cloudteam_teams(id)
                            ON DELETE CASCADE
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_membership_cooldowns (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        allow_after BIGINT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_tasks (
                        id VARCHAR(36) PRIMARY KEY,
                        player_uuid VARCHAR(36) NOT NULL,
                        active_slot VARCHAR(36) UNIQUE,
                        team_id VARCHAR(36) NOT NULL,
                        task_type VARCHAR(32) NOT NULL,
                        task_status VARCHAR(16) NOT NULL,
                        progress BIGINT NOT NULL,
                        target BIGINT NOT NULL,
                        accepted_at BIGINT NOT NULL,
                        deadline_at BIGINT NOT NULL,
                        completed_at BIGINT
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloudteam_profession_changes (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        operation_id VARCHAR(36) NOT NULL,
                        team_id VARCHAR(36) NOT NULL,
                        old_profession VARCHAR(32) NOT NULL,
                        new_profession VARCHAR(32) NOT NULL,
                        cost BIGINT NOT NULL,
                        payment_state VARCHAR(24) NOT NULL,
                        updated_at BIGINT NOT NULL
                    )
                    """);
            addColumnIfMissing(connection, "cloudteam_player_profiles", "profession_changed_at",
                    "BIGINT NOT NULL DEFAULT 0");
            boolean addedTeamTotalExperience = addColumnIfMissing(connection, "cloudteam_teams", "team_total_experience",
                    "BIGINT");
            addColumnIfMissing(connection, "cloudteam_teams", "join_mode",
                    "VARCHAR(16) NOT NULL DEFAULT 'APPLICATION'");
            addColumnIfMissing(connection, "cloudteam_teams", "recruiting",
                    "INT NOT NULL DEFAULT 1");
            addColumnIfMissing(connection, "cloudteam_teams", "friendly_fire",
                    "INT NOT NULL DEFAULT 0");
            addColumnIfMissing(connection, "cloudteam_teams", "team_chat",
                    "INT NOT NULL DEFAULT 1");
            addColumnIfMissing(connection, "cloudteam_teams", "creator_uuid",
                    "VARCHAR(36) NOT NULL DEFAULT ''");
            addColumnIfMissing(connection, "cloudteam_teams", "creator_name",
                    "VARCHAR(64) NOT NULL DEFAULT ''");
            addColumnIfMissing(connection, "cloudteam_teams", "notice_author_name",
                    "VARCHAR(64) NOT NULL DEFAULT ''");
            addColumnIfMissing(connection, "cloudteam_teams", "notice_updated_at",
                    "BIGINT NOT NULL DEFAULT 0");
            if (addedTeamTotalExperience) migrateTeamExperience(connection);
            addColumnIfMissing(connection, "cloudteam_tasks", "active_slot",
                    "VARCHAR(36)");
            try (Statement backfillStatement = connection.createStatement()) {
                backfillStatement.executeUpdate("""
                        UPDATE cloudteam_teams
                        SET creator_uuid = leader_uuid, creator_name = leader_name
                        WHERE creator_uuid = '' OR creator_name = ''
                        """);
                // 0.10.14 起团队只有队长与成员，历史副队长记录统一降为普通成员。
                backfillStatement.executeUpdate("""
                        UPDATE cloudteam_members
                        SET team_role = 'MEMBER'
                        WHERE team_role NOT IN ('LEADER', 'MEMBER')
                        """);
            }
            backfillTaskActiveSlots(connection);
            addColumnIfMissing(connection, "cloudteam_members", "daily_date",
                    "VARCHAR(10) NOT NULL DEFAULT ''");
            addColumnIfMissing(connection, "cloudteam_members", "daily_experience",
                    "BIGINT NOT NULL DEFAULT 0");
            createIndex(
                    statement,
                    "idx_cloudteam_members_team",
                    "cloudteam_members(team_id)");
            createIndex(
                    statement,
                    "idx_cloudteam_teams_status",
                    "cloudteam_teams(status)");
            createIndex(
                    statement,
                    "idx_cloudteam_invitations_target",
                    "cloudteam_invitations(target_uuid, invitation_status)");
            createIndex(
                    statement,
                    "idx_cloudteam_applications_team",
                    "cloudteam_applications(team_id, application_status)");
            createIndex(
                    statement,
                    "idx_cloudteam_logs_team",
                    "cloudteam_logs(team_id, created_at)");
            createIndex(statement, "idx_cloudteam_logs_created", "cloudteam_logs(created_at, id)");
            createIndex(
                    statement,
                    "idx_cloudteam_profession_level",
                    "cloudteam_profession_progress(profession, profession_level)");
            createIndex(
                    statement,
                    "idx_cloudteam_sync_expiry",
                    "cloudteam_sync_events(expires_at)");
            createIndex(
                    statement,
                    "idx_cloudteam_sync_team",
                    "cloudteam_sync_events(team_id, created_at)");
            createIndex(
                    statement,
                    "idx_cloudteam_tasks_player_status",
                    "cloudteam_tasks(player_uuid, task_status)");
            createIndex(statement, "idx_cloudteam_tasks_daily",
                    "cloudteam_tasks(player_uuid, task_status, completed_at)");
            createIndex(
                    statement,
                    "idx_cloudteam_tasks_team",
                    "cloudteam_tasks(team_id)");
            createUniqueIndex(
                    statement,
                    "uq_cloudteam_tasks_active_slot",
                    "cloudteam_tasks(active_slot)");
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
            if (exception.getErrorCode() != 1061 && !isAlreadyExists(exception)) throw exception;
        }
    }

    private void createUniqueIndex(
            Statement statement,
            String name,
            String expression
    ) throws SQLException {
        try {
            if (settings.type() == StorageSettings.Type.SQLITE) {
                statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS " + name
                        + " ON " + expression);
            } else {
                statement.execute("CREATE UNIQUE INDEX " + name + " ON " + expression);
            }
        } catch (SQLException exception) {
            if (exception.getErrorCode() != 1061 && !isAlreadyExists(exception)) throw exception;
        }
    }

    private boolean isAlreadyExists(SQLException exception) {
        String message = exception.getMessage();
        return message != null && message.toLowerCase(java.util.Locale.ROOT)
                .contains("already exist");
    }

    private boolean addColumnIfMissing(
            Connection connection,
            String table,
            String column,
            String definition
    ) throws SQLException {
        var metadata = connection.getMetaData();
        try (ResultSet columns = metadata.getColumns(
                connection.getCatalog(), null, table, column)) {
            if (columns.next()) return false;
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            return true;
        } catch (SQLException exception) {
            if (!isAlreadyExists(exception)) throw exception;
            return false;
        }
    }

    private void migrateTeamExperience(Connection connection) throws SQLException {
        var team = config == null
                ? new com.cloudxmc.cloudteam.config.TeamSettings(10, 2,
                        java.util.List.of(100L, 160L, 240L, 340L, 460L, 600L, 760L, 940L, 1140L, 0L), true)
                : config.team();
        var legacy = new java.util.ArrayList<Object[]>();
        try (Statement select = connection.createStatement();
             ResultSet rows = select.executeQuery("SELECT id, team_level, team_experience FROM cloudteam_teams")) {
            while (rows.next()) legacy.add(new Object[]{rows.getString("id"),
                    rows.getInt("team_level"), rows.getLong("team_experience")});
        }
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE cloudteam_teams SET team_total_experience = ? WHERE id = ?")) {
            for (Object[] row : legacy) {
                int level = Math.clamp((int) row[1], 1, team.maxLevel());
                long remainder = Math.max(0L, (long) row[2]);
                long total = team.totalRequiredExperience(level);
                if (level < team.maxLevel()) {
                    long required = team.requiredExperience(level);
                    if (required > 0L) remainder = Math.min(remainder, required - 1L);
                } else remainder = 0L;
                total = total > Long.MAX_VALUE - remainder ? Long.MAX_VALUE : total + remainder;
                update.setLong(1, team.cappedTotalExperience(total));
                update.setString(2, (String) row[0]);
                update.addBatch();
            }
                update.executeBatch();
        }
    }

    private void backfillTaskActiveSlots(Connection connection) throws SQLException {
        java.util.Set<String> seenPlayers = new java.util.HashSet<>();
        try (Statement select = connection.createStatement();
             ResultSet result = select.executeQuery("""
                     SELECT id, player_uuid
                     FROM cloudteam_tasks
                     WHERE task_status = 'ACTIVE'
                     ORDER BY accepted_at DESC
                     """)) {
            while (result.next()) {
                String playerUuid = result.getString("player_uuid");
                String taskId = result.getString("id");
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_tasks
                        SET active_slot = ?, task_status = ?,
                            completed_at = CASE WHEN ? THEN accepted_at ELSE completed_at END
                        WHERE id = ?
                        """)) {
                    boolean keep = seenPlayers.add(playerUuid);
                    update.setString(1, keep ? playerUuid : null);
                    update.setString(2, keep ? "ACTIVE" : "FAILED");
                    update.setBoolean(3, !keep);
                    update.setString(4, taskId);
                    update.executeUpdate();
                }
            }
        }
    }
}
