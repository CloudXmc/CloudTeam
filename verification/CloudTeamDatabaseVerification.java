import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

public final class CloudTeamDatabaseVerification {

    public static void main(String[] args) throws Exception {
        Class.forName("org.sqlite.JDBC");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + Path.of(args[0]).toAbsolutePath());
             Statement statement = connection.createStatement()) {
            Set<String> tables = new HashSet<>();
            try (ResultSet result = statement.executeQuery("""
                    SELECT name FROM sqlite_master
                    WHERE type = 'table' AND name LIKE 'cloudteam_%'
                    """)) {
                while (result.next()) tables.add(result.getString(1));
            }
            Set<String> expected = Set.of(
                    "cloudteam_teams",
                    "cloudteam_members",
                    "cloudteam_player_profiles",
                    "cloudteam_checkins",
                    "cloudteam_creation_payments",
                    "cloudteam_invitations",
                    "cloudteam_applications",
                    "cloudteam_logs",
                    "cloudteam_profession_progress",
                    "cloudteam_discovered_biomes",
                    "cloudteam_profession_milestones",
                    "cloudteam_sync_events",
                    "cloudteam_sync_acks",
                    "cloudteam_membership_cooldowns",
                    "cloudteam_tasks");
            if (!tables.containsAll(expected)) {
                throw new AssertionError("数据库表不完整：" + tables);
            }
            try (ResultSet result = statement.executeQuery(
                    "PRAGMA table_info(cloudteam_teams)")) {
                boolean hasStatus = false;
                boolean hasJoinMode = false;
                boolean hasCreatorUuid = false;
                boolean hasCreatorName = false;
                boolean hasRecruiting = false;
                while (result.next()) {
                    if ("status".equals(result.getString("name"))) hasStatus = true;
                    if ("join_mode".equals(result.getString("name"))) hasJoinMode = true;
                    if ("creator_uuid".equals(result.getString("name"))) hasCreatorUuid = true;
                    if ("creator_name".equals(result.getString("name"))) hasCreatorName = true;
                    if ("recruiting".equals(result.getString("name"))) hasRecruiting = true;
                }
                if (!hasStatus) throw new AssertionError("teams 缺少 status 字段");
                if (!hasJoinMode) throw new AssertionError("teams 缺少 join_mode 字段");
                if (!hasCreatorUuid || !hasCreatorName) {
                    throw new AssertionError("teams 缺少创建者头像字段");
                }
                if (!hasRecruiting) {
                    throw new AssertionError("teams 缺少 recruiting 字段");
                }
            }
            try (ResultSet result = statement.executeQuery(
                    "PRAGMA table_info(cloudteam_members)")) {
                boolean hasDailyExperience = false;
                while (result.next()) {
                    if ("daily_experience".equals(result.getString("name"))) {
                        hasDailyExperience = true;
                    }
                }
                if (!hasDailyExperience) {
                    throw new AssertionError("members 缺少 daily_experience 字段");
                }
            }
            try (ResultSet result = statement.executeQuery(
                    "PRAGMA table_info(cloudteam_tasks)")) {
                boolean hasActiveSlot = false;
                while (result.next()) {
                    if ("active_slot".equals(result.getString("name"))) {
                        hasActiveSlot = true;
                    }
                }
                if (!hasActiveSlot) {
                    throw new AssertionError("tasks 缺少 active_slot 唯一约束字段");
                }
            }
            try (ResultSet result = statement.executeQuery(
                    "PRAGMA index_list(cloudteam_tasks)")) {
                boolean hasUniqueActiveIndex = false;
                while (result.next()) {
                    if ("uq_cloudteam_tasks_active_slot"
                            .equals(result.getString("name"))
                            && result.getInt("unique") == 1) {
                        hasUniqueActiveIndex = true;
                    }
                }
                if (!hasUniqueActiveIndex) {
                    throw new AssertionError("tasks 缺少活动任务唯一索引");
                }
            }
        }
        System.out.println("CloudTeam database OK");
    }
}
