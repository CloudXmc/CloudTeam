import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.*;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.integration.PacketTaskSidebar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

/** 隔离服样式/协议验证；禁止放入正式服。预览仅使用合成任务快照，不产生奖励。 */
public final class Release01213RuntimeFixture extends JavaPlugin implements CommandExecutor, org.bukkit.event.Listener {
    private CloudTeamPlugin team;
    private PacketTaskSidebar preview;
    private TeamTaskRecord sample;
    public void onEnable() {
        team=(CloudTeamPlugin)Bukkit.getPluginManager().getPlugin("CloudTeam");
        preview=new PacketTaskSidebar(team);
        getCommand("styleprobe").setExecutor(this); Bukkit.getPluginManager().registerEvents(this,this);
    }
    public void onDisable() {if(preview!=null)preview.close();}
    @org.bukkit.event.EventHandler public void protect(org.bukkit.event.player.PlayerJoinEvent event) {
        if(event.getPlayer().getName().equals("StyleCheck")) {
            event.getPlayer().setGameMode(GameMode.CREATIVE); event.getPlayer().setInvulnerable(true);
        }
    }
    private void reply(Player player,String value) {
        SchedulerUtil.runAtEntity(player,() -> { if(player.isOnline())player.sendMessage(Component.text("STYLEPROBE "+value)); });
    }
    public boolean onCommand(CommandSender sender, Command command,String label,String[] args) {
        if(!(sender instanceof Player player) || !player.getName().equals("StyleCheck") || args.length==0)return true;
        UUID uuid=player.getUniqueId(); String name=player.getName(),action=args[0];
        switch(action) {
            case "admin" -> player.addAttachment(this,"cloudteam.admin",true);
            case "open" -> team.menuService().open(player,args[1]);
            case "preview" -> {
                long now=System.currentTimeMillis();
                sample=new TeamTaskRecord(UUID.randomUUID(),uuid,UUID.randomUUID(),TeamTaskType.ARCHITECT_DAILY,"ACTIVE",192,384,now,now+2700000,null);
                preview.track(uuid);preview.show(player,sample);reply(player,"preview");
            }
            case "urgent" -> {
                long now=System.currentTimeMillis();
                sample=new TeamTaskRecord(sample.id(),uuid,sample.teamId(),sample.type(),"ACTIVE",192,384,now,now+59000,null);
                preview.show(player,sample); reply(player,"urgent");
            }
            case "rows" -> {
                // 测试模拟新的只读消息快照，验证同一 objective 增减行，不修改正式配置文件。
                try {
                    var field=team.messages().getClass().getDeclaredField("messages");field.setAccessible(true);
                    var source=(org.bukkit.configuration.file.YamlConfiguration)field.get(team.messages());
                    var next=new org.bukkit.configuration.file.YamlConfiguration();next.loadFromString(source.saveToString());
                    int count=Integer.parseInt(args[1]);
                    next.set("team-task.sidebar.lines",count==13?List.of("rule","task","profession","target","spacer-progress","progress","bar","spacer-time","remaining","started","deadline","rule","quit-rule")
                            :count==4?List.of("task","progress","bar","remaining"):List.of("task","profession","spacer-progress","progress","bar","spacer-time","remaining","deadline","quit-rule"));
                    field.set(team.messages(),next);preview.show(player,sample);reply(player,"rows="+count);
                } catch(Exception error){reply(player,"ERROR "+error);}
            }
            case "clear" -> {preview.clear(player);preview.forget(uuid);reply(player,"cleared");}
            case "complete" -> {
                var task=team.teamTaskService().activeTask(uuid);
                if(task!=null)team.teamTaskService().addProgress(uuid,task.type(),task.target());reply(player,"complete");
            }
            case "state" -> SchedulerUtil.runAsync(() -> {
                var db=new DatabaseManager(team,team.config());
                try {db.initialize();var repo=new TeamTaskRepository(db);var task=repo.findActive(uuid,System.currentTimeMillis());reply(player,"active="+task.isPresent());}
                catch(Exception error){reply(player,"ERROR "+error);}finally{db.close();}
            });
            default -> SchedulerUtil.runAsync(() -> {
                var db=new DatabaseManager(team,team.config());
                try {
                    db.initialize();var repo=new TeamRepository(db,team.config().team());
                    if(action.equals("seed")) {
                        var old=repo.findTeamByNameKey("排版验证队");if(old.isPresent())repo.disbandTeam(old.get().id(),old.get().leaderUuid());
                        repo.saveProfession(uuid,name,ProfessionType.ARCHITECT);
                        var reserved=repo.reserveTeam(uuid,name,"排版验证队","排版验证队",new TeamTier(3,0),0);
                        if(!reserved.success())throw new IllegalStateException("reserve="+reserved);
                        repo.activateReservedTeam(reserved.teamId(),reserved.paymentId(),uuid,name);
                        try(var c=db.openConnection();var s=c.prepareStatement("DELETE FROM cloudteam_tasks WHERE player_uuid=?")){s.setString(1,uuid.toString());s.executeUpdate();}
                        try(var c=db.openConnection();var s=c.prepareStatement("DELETE FROM cloudteam_checkins WHERE player_uuid=?")){s.setString(1,uuid.toString());s.executeUpdate();}
                    }
                    team.teamPresenceService().refresh(uuid,name);team.professionProgressionService().refresh(uuid,name);reply(player,action+" ok");
                }catch(Exception error){getLogger().warning(error.toString());reply(player,"ERROR "+error);}finally{db.close();}
            });
        }
        return true;
    }
}
