import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.logging.Logger;

/** 仅操作本任务隔离测试服，生成一个测试团队并准备旧默认迁移。 */
public final class PrepareVarietyRuntime {
    public static void main(String[] args) throws Exception {
        Path data=Path.of("../ce-runtime/plugins/CloudTeam");
        var mysql=new StorageSettings.MysqlSettings("127.0.0.1",3306,"test","root","",false,5000,"lib/mysql.jar","https://example.invalid");
        var db=new DatabaseManager(data,Logger.getAnonymousLogger(),new StorageSettings(StorageSettings.Type.SQLITE,"cloudteam.db",mysql,1,5000));
        db.initialize();
        var teams=new TeamRepository(db,new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true));
        String player="VarietyCheck";
        UUID uuid=UUID.nameUUIDFromBytes(("OfflinePlayer:"+player).getBytes(StandardCharsets.UTF_8));
        teams.saveProfession(uuid,player,ProfessionType.ARCHITECT);
        var reserved=teams.reserveTeam(uuid,player,"分类测试","分类测试",new TeamTier(3,0),0);
        if(!reserved.success())throw new IllegalStateException("测试账号已被占用，不能重写既有团队");
        teams.activateReservedTeam(reserved.teamId(),reserved.paymentId(),uuid,player);
        db.close();
        Files.copy(data.resolve("config/profession-tasks.yml"),Path.of("target/runtime-tasks-before-0.12.7.yml"),StandardCopyOption.REPLACE_EXISTING);
        Files.copy(Path.of("src/main/resources/defaults/profession-tasks-legacy.yml"),data.resolve("config/profession-tasks.yml"),StandardCopyOption.REPLACE_EXISTING);
        System.out.println("Isolated runtime fixture ready: VarietyCheck, architect, old defaults for migration.");
    }
}
