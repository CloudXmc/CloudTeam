import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.UUID;

/** 停服后只读验证隔离测试账号最终任务状态与计数。 */
public final class VarietyRuntimeProbe {
    public static void main(String[] args) throws Exception {
        Class.forName("org.sqlite.JDBC");
        String uuid=UUID.nameUUIDFromBytes("OfflinePlayer:VarietyCheck".getBytes(StandardCharsets.UTF_8)).toString();
        try(var connection=DriverManager.getConnection("jdbc:sqlite:file:"+Path.of(args[0]).toAbsolutePath().toString().replace('\\','/')+"?mode=ro");
            var query=connection.prepareStatement("SELECT task_type,task_status,progress,target FROM cloudteam_tasks WHERE player_uuid=? ORDER BY accepted_at DESC LIMIT 1")) {
            query.setString(1,uuid);
            try(var rows=query.executeQuery()) {
                if(!rows.next()||!rows.getString(1).equals("architect_1")||!rows.getString(2).equals("ABANDONED")||rows.getLong(3)!=1||rows.getLong(4)!=384)
                    throw new AssertionError("Task final state or material-filtered count incorrect");
            }
        }
        System.out.println("Folia SQLite final state PASS: architect_1 ABANDONED, progress 1/384.");
    }
}
