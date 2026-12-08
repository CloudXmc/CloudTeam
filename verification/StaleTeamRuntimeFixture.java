import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.logging.Logger;

/** 只向隔离测试服预建一个供协议客户端解散的临时团队。 */
public final class StaleTeamRuntimeFixture {
    public static void main(String[] args) throws Exception {
        var mysql=new StorageSettings.MysqlSettings("127.0.0.1",3306,"test","root","",false,5000,"lib/mariadb.jar","https://example.invalid");
        var db=new DatabaseManager(Path.of("../ce-runtime/plugins/CloudTeam"),Logger.getAnonymousLogger(),
                new StorageSettings(StorageSettings.Type.SQLITE,"cloudteam.db",mysql,1,3000L));
        db.initialize();
        var repo=new TeamRepository(db,new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true));
        UUID leader=UUID.nameUUIDFromBytes("OfflinePlayer:TempTeamLeader".getBytes(StandardCharsets.UTF_8));
        repo.saveProfession(leader,"TempTeamLeader",ProfessionType.ARCHITECT);
        var reservation=repo.reserveTeam(leader,"TempTeamLeader","临时队伍","临时队伍",new TeamTier(3,0),0);
        if(!reservation.success()) throw new AssertionError(reservation);
        repo.activateReservedTeam(reservation.teamId(),reservation.paymentId(),leader,"TempTeamLeader");
        System.out.println("Temporary team created: "+reservation.teamId());
        db.close();
    }
}
