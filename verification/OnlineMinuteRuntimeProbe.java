import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;

/** 仅供本地验证：只读查看测试玩家的成员经验，不修改运行中的数据库。 */
public final class OnlineMinuteRuntimeProbe {
    public static void main(String[] args) throws Exception {
        Class.forName("org.sqlite.JDBC");
        UUID uuid = UUID.nameUUIDFromBytes("OfflinePlayer:SidebarTest".getBytes(StandardCharsets.UTF_8));
        String path = Path.of(args[0]).toAbsolutePath().toString().replace('\\', '/');
        try (var connection = DriverManager.getConnection("jdbc:sqlite:file:" + path + "?mode=ro");
             var statement = connection.prepareStatement(
                     "SELECT member_level,member_experience,daily_experience FROM cloudteam_members WHERE player_uuid=?")) {
            statement.setString(1, uuid.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) throw new IllegalStateException("测试玩家尚未加入团队");
                System.out.println("{\"level\":" + rows.getInt(1) + ",\"experience\":" + rows.getLong(2)
                        + ",\"daily\":" + rows.getLong(3) + "}");
            }
        }
    }
}
