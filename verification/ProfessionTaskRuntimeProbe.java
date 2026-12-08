import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.UUID;

/** 只读验证隔离测试服退出后的任务终态，不修改数据库。 */
public final class ProfessionTaskRuntimeProbe {
    public static void main(String[] args) throws Exception {
        Class.forName("org.sqlite.JDBC");
        String uuid = UUID.nameUUIDFromBytes("OfflinePlayer:SidebarTest".getBytes(StandardCharsets.UTF_8)).toString();
        try (var connection = DriverManager.getConnection("jdbc:sqlite:file:"
                + Path.of(args[0]).toAbsolutePath().toString().replace('\\','/') + "?mode=ro");
             var query = connection.prepareStatement("SELECT task_type,task_status,progress,target FROM cloudteam_tasks WHERE player_uuid=? ORDER BY accepted_at DESC LIMIT 2")) {
            query.setString(1,uuid);
            try (var rows=query.executeQuery()) {
                if (!rows.next() || !rows.getString(1).equals("architect_2") || !rows.getString(2).equals("ABANDONED"))
                    throw new AssertionError("退出后进阶任务未放弃");
                if (!rows.next() || !rows.getString(1).equals("architect_1") || !rows.getString(2).equals("COMPLETED")
                        || rows.getLong(3)!=2 || rows.getLong(4)!=2) throw new AssertionError("实际建造完成未保存");
            }
        }
        System.out.println("Folia SQLite runtime: daily COMPLETED 2/2; advanced ABANDONED after disconnect PASS");
    }
}
