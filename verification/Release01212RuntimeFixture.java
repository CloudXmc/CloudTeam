import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.*;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

/** 仅本机隔离服的两账号验证探针，禁止用于正式服务器。 */
public final class Release01212RuntimeFixture extends JavaPlugin implements CommandExecutor, org.bukkit.event.Listener {
    private CloudTeamPlugin team;
    private static final String TEAM="菜单验证队";
    public void onEnable() {
        team=(CloudTeamPlugin)Bukkit.getPluginManager().getPlugin("CloudTeam");
        getCommand("menuprobe").setExecutor(this); Bukkit.getPluginManager().registerEvents(this,this);
    }
    @org.bukkit.event.EventHandler public void protect(org.bukkit.event.player.PlayerJoinEvent event) {
        if(Set.of("MenuCheck","MenuViewer").contains(event.getPlayer().getName())) {
            event.getPlayer().setGameMode(GameMode.CREATIVE); event.getPlayer().setInvulnerable(true);
        }
    }
    private void reply(Player player,String value) {
        SchedulerUtil.runAtEntity(player,() -> { if(player.isOnline())player.sendMessage(Component.text("MENUPROBE "+value)); });
    }
    public boolean onCommand(CommandSender sender, Command command,String label,String[] args) {
        if(!(sender instanceof Player player) || !Set.of("MenuCheck","MenuViewer").contains(player.getName()) || args.length==0)return true;
        UUID uuid=player.getUniqueId(); String name=player.getName(),action=args[0];
        switch(action) {
            case "admin" -> player.addAttachment(this,"cloudteam.admin",true);
            case "open" -> team.menuService().open(player,args[1]);
            case "grow", "multi" -> team.teamService().gainProfessionExperience(uuid,name,ProfessionType.ARCHITECT,
                    action.equals("multi")?2000:2).whenComplete((result,error) -> reply(player,error==null?"growth="+result.team():"ERROR "+error));
            case "invite" -> {
                Player target=Bukkit.getPlayerExact("MenuViewer"); UUID targetId=target.getUniqueId();
                team.teamService().findTeam(uuid).thenCompose(found -> team.teamService().invite(found.orElseThrow().id(),uuid,name,targetId,"MenuViewer"))
                        .whenComplete((result,error) -> reply(player,error==null?"invite="+result.status():"ERROR "+error));
            }
            case "clean" -> team.teamLogCleanupService().cleanNow().whenComplete((count,error) -> reply(player,error==null?"cleaned="+count:"ERROR "+error));
            default -> SchedulerUtil.runAsync(() -> {
                var db=new DatabaseManager(team,team.config());
                try {
                    db.initialize(); var repo=new TeamRepository(db,team.config().team());
                    if(action.equals("seed")) {
                        var old=repo.findTeamByNameKey(TEAM); if(old.isPresent())repo.disbandTeam(old.get().id(),old.get().leaderUuid());
                        repo.saveProfession(uuid,name,ProfessionType.ARCHITECT);
                        var reserved=repo.reserveTeam(uuid,name,TEAM,TEAM,new TeamTier(3,0),0);
                        if(!reserved.success())throw new IllegalStateException("reserve="+reserved);
                        repo.activateReservedTeam(reserved.teamId(),reserved.paymentId(),uuid,name);
                    }
                    var selected=repo.findTeamByPlayer(uuid).orElseThrow();
                    var admin=new TeamAdminRepository(db,repo,team.config());
                    if(Set.of("seed","preparecheckin","preparegrowth","preparemulti").contains(action)) {
                        int level=action.equals("preparecheckin")?2:action.equals("preparegrowth")?3:1;
                        long exp=action.equals("seed")?50:action.equals("preparecheckin")?110:action.equals("preparegrowth")?239:99;
                        admin.change(selected.id(),TeamAdminAction.LEVEL,level,uuid,name);
                        admin.change(selected.id(),TeamAdminAction.EXPERIENCE,exp,uuid,name);
                        if(action.equals("seed")||action.equals("preparecheckin"))try(var c=db.openConnection();var s=c.prepareStatement("DELETE FROM cloudteam_checkins WHERE player_uuid=?")) {s.setString(1,uuid.toString());s.executeUpdate();}
                    }
                    if(action.equals("logs"))try(var c=db.openConnection();var insert=c.prepareStatement("INSERT INTO cloudteam_logs (id,team_id,actor_uuid,actor_name,action_type,detail,created_at) VALUES (?,?,?,?,?,?,?)")) {
                        for(int i=0;i<2;i++) {
                            insert.setString(1,"runtime-01212-log-"+i);insert.setString(2,selected.id().toString());insert.setString(3,uuid.toString());
                            insert.setString(4,name);insert.setString(5,"NOTICE");insert.setString(6,"日志保留验证");insert.setLong(7,System.currentTimeMillis()-(i==0?8L:6L)*86400000L);insert.executeUpdate();
                        }
                    }
                    if(action.equals("expiry"))try(var c=db.openConnection();var s=c.prepareStatement("SELECT expires_at-created_at FROM cloudteam_invitations WHERE team_id=? ORDER BY created_at DESC LIMIT 1")) {
                        s.setString(1,selected.id().toString());try(var r=s.executeQuery()){reply(player,"validity-ms="+(r.next()?r.getLong(1):-1));}
                    }
                    if(action.equals("logstate"))try(var c=db.openConnection();var s=c.createStatement();var r=s.executeQuery("SELECT id FROM cloudteam_logs WHERE id LIKE 'runtime-01212-log-%' ORDER BY id")) {
                        var found=new ArrayList<String>();while(r.next())found.add(r.getString(1));reply(player,"logs="+found);
                    }
                    selected=repo.findTeamByPlayer(uuid).orElseThrow();
                    team.teamPresenceService().refresh(uuid,name);team.professionProgressionService().refresh(uuid,name);
                    reply(player,action+" team="+selected.id()+" level="+selected.level()+" exp="+selected.experience());
                } catch(Exception error) {getLogger().warning(error.toString());reply(player,"ERROR "+error);}
                finally {db.close();}
            });
        }
        return true;
    }
}
