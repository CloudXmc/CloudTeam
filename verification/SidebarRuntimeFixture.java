import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.config.TeamSettings;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamRepository;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.logging.Logger;
public class SidebarRuntimeFixture {
  public static void main(String[] args) throws Exception {
    var mysql = new StorageSettings.MysqlSettings("127.0.0.1",3306,"cloudteam","root","",false,5000,"lib/mariadb.jar","https://example.invalid");
    var db = new DatabaseManager(Path.of("../ce-runtime/plugins/CloudTeam"), Logger.getAnonymousLogger(), new StorageSettings(StorageSettings.Type.SQLITE,"cloudteam.db",mysql,1,3000L));
    db.initialize();
    UUID uuid = UUID.nameUUIDFromBytes("OfflinePlayer:SidebarTest".getBytes(StandardCharsets.UTF_8));
    if (args.length > 0 && args[0].equals("seed")) {
      var repo = new TeamRepository(db, new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true));
      repo.saveProfession(uuid,"SidebarTest",ProfessionType.ARCHITECT);
      if (repo.findTeamByPlayer(uuid).isEmpty()) {
        var reservation = repo.reserveTeam(uuid,"SidebarTest","测试团队","测试团队",new TeamTier(3,0L),0L);
        if (!reservation.success()) throw new AssertionError(reservation);
        repo.activateReservedTeam(reservation.teamId(),reservation.paymentId(),uuid,"SidebarTest");
      }
    }
    try(var c = db.openConnection(); var s = c.prepareStatement("SELECT task_status, progress FROM cloudteam_tasks WHERE player_uuid = ? ORDER BY accepted_at DESC")) {
      s.setString(1,uuid.toString());
      try(var rows = s.executeQuery()) { while(rows.next()) System.out.println("TASK " + rows.getString(1) + " " + rows.getLong(2)); }
    }
    db.close();
  }
}
