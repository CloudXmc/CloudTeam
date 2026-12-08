import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.*;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import java.util.*;

/** 隔离实服专用：模拟常规插件撤销 cancel，验证末期守卫、菜单与任务重载。绝不随安装包发布。 */
public final class Release01210RuntimeFixture extends JavaPlugin implements Listener, CommandExecutor {
    private CloudTeamPlugin team;
    private final java.util.concurrent.atomic.AtomicInteger guarded=new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger unguarded=new java.util.concurrent.atomic.AtomicInteger();
    @Override public void onEnable() {
        team=(CloudTeamPlugin)Bukkit.getPluginManager().getPlugin("CloudTeam");
        getCommand("ctprobe").setExecutor(this);
        Bukkit.getPluginManager().registerEvents(this,this);
    }
    @EventHandler(priority=EventPriority.NORMAL,ignoreCancelled=false)
    public void interfere(InventoryClickEvent event) {
        if(owned(event.getView().getTopInventory())) event.setCancelled(false);
    }
    @EventHandler(priority=EventPriority.NORMAL,ignoreCancelled=false)
    public void interfereDrag(InventoryDragEvent event) {
        if(owned(event.getView().getTopInventory())) event.setCancelled(false);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=false)
    public void inspect(InventoryClickEvent event) {
        if(owned(event.getView().getTopInventory())) { if(event.isCancelled()) guarded.incrementAndGet(); else unguarded.incrementAndGet(); }
    }
    private boolean owned(org.bukkit.inventory.Inventory inventory) {
        return inventory.getHolder()!=null && inventory.getHolder().getClass().getName().equals("com.cloudxmc.cloudteam.gui.CloudTeamMenuHolder");
    }
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if(!(sender instanceof Player player) || !Set.of("ReleaseCheck", "ReleaseOther").contains(player.getName())) return true;
        if(args.length==0) return true;
        switch(args[0]) {
            case "admin" -> { player.addAttachment(this,"cloudteam.admin",args.length>1 && args[1].equals("on")); player.sendMessage(Component.text("PROBE permission changed")); }
            case "status" -> player.sendMessage(Component.text("PROBE guarded="+guarded+" unguarded="+unguarded+" inventory="+
                    Arrays.stream(player.getInventory().getContents()).filter(Objects::nonNull).mapToInt(org.bukkit.inventory.ItemStack::getAmount).sum()+
                    " cursor="+player.getItemOnCursor().getAmount()));
            case "open" -> team.menuService().open(player,args[1],null,args.length>2 ? Map.of("team_id",args[2],"target_uuid",player.getUniqueId().toString(),"profession","architect") : Map.of());
            case "task" -> team.teamTaskService().accept(player,TeamTaskType.ARCHITECT_DAILY).whenComplete((result,error)->SchedulerUtil.runAtEntity(player,()->
                    player.sendMessage(Component.text("PROBE task="+(error==null?result.status():error.getClass().getSimpleName())))));
            case "taskstatus" -> player.sendMessage(Component.text("PROBE active="+(team.teamTaskService().activeTask(player.getUniqueId())!=null)));
            case "seed" -> {
                UUID uuid=player.getUniqueId(); String name=player.getName();
                SchedulerUtil.runAsync(()-> {
                    var db=new DatabaseManager(team,team.config());
                    try {
                        db.initialize(); var repo=new TeamRepository(db,team.config().team());
                        repo.saveProfession(uuid,name,ProfessionType.ARCHITECT);
                        if(repo.findTeamByPlayer(uuid).isEmpty()) {
                            String teamName=name.equals("ReleaseCheck")?"审查小队":"审查他队";
                            var reserve=repo.reserveTeam(uuid,name,teamName,teamName,new TeamTier(3,0),0);
                            if(reserve.success()) repo.activateReservedTeam(reserve.teamId(),reserve.paymentId(),uuid,name);
                        }
                        team.teamPresenceService().refresh(uuid,name);
                        team.professionProgressionService().refresh(uuid,name);
                        SchedulerUtil.runAtEntity(player,()->player.sendMessage(Component.text("PROBE seeded")));
                    } catch(Exception error) { getLogger().warning(error.toString()); }
                    finally { db.close(); }
                });
            }
        }
        return true;
    }
}
