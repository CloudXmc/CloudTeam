import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.*;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

/** 隔离实服探针，仅允许两个固定测试账号；禁止放入正式服务器或安装包。 */
public final class Release01211RuntimeFixture extends JavaPlugin implements CommandExecutor, org.bukkit.event.Listener {
    private CloudTeamPlugin team;
    private static final String RAW = "#97d9e1云#a4dbe3朵#b2dee5管#bfe1e8理#cce3ea组";
    public void onEnable() {
        team = (CloudTeamPlugin)Bukkit.getPluginManager().getPlugin("CloudTeam");
        getCommand("rgbprobe").setExecutor(this);
        Bukkit.getPluginManager().registerEvents(this,this);
    }
    @org.bukkit.event.EventHandler
    public void protect(org.bukkit.event.player.PlayerJoinEvent event) {
        if (Set.of("RGBCheck", "RGBViewer").contains(event.getPlayer().getName())) {
            event.getPlayer().setGameMode(GameMode.CREATIVE);
            event.getPlayer().setInvulnerable(true);
        }
    }
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player) || !Set.of("RGBCheck", "RGBViewer").contains(player.getName()) || args.length == 0) return true;
        switch (args[0]) {
            case "admin" -> player.addAttachment(this,"cloudteam.admin",true);
            case "open" -> team.menuService().open(player,args[1]);
            case "hold" -> {
                player.getInventory().clear();
                player.getInventory().setHeldItemSlot(0);
                if (!args[1].equals("AIR")) player.getInventory().setItemInMainHand(new ItemStack(Material.valueOf(args[1]),3));
                player.sendMessage(Component.text("RGBPROBE held=" + player.getInventory().getItemInMainHand().getType()));
            }
            case "seed", "join", "logo" -> {
                UUID uuid = player.getUniqueId(); String name = player.getName(), action = args[0];
                if (action.equals("seed")) team.menuService().clearState(uuid);
                SchedulerUtil.runAsync(() -> {
                    var db = new DatabaseManager(team,team.config());
                    try {
                        db.initialize(); var repo = new TeamRepository(db,team.config().team());
                        if (action.equals("seed")) {
                            var valid = team.teamService().validateName(RAW);
                            if (!valid.valid()) throw new IllegalStateException(valid.failure().name());
                            repo.saveProfession(uuid,name,ProfessionType.ARCHITECT);
                            var reserve = repo.reserveTeam(uuid,name,valid.displayName(),valid.nameKey(),new TeamTier(3,0),0);
                            if (!reserve.success()) throw new IllegalStateException("reserve=" + reserve);
                            repo.activateReservedTeam(reserve.teamId(),reserve.paymentId(),uuid,name);
                        } else if (action.equals("join")) {
                            repo.saveProfession(uuid,name,ProfessionType.ARCHITECT);
                            var selected = repo.findTeamByNameKey("云朵管理组").orElseThrow();
                            repo.createInvitation(selected.id(),selected.leaderUuid(),uuid,name,System.currentTimeMillis()+60000);
                            var invitation = repo.listInvitations(uuid,System.currentTimeMillis()).getFirst();
                            if (!repo.resolveInvitation(invitation.id(),uuid,name,true,0).success()) throw new IllegalStateException("join failed");
                        }
                        var selected = repo.findTeamByPlayer(uuid).orElseThrow();
                        String result = "RGBPROBE " + action + " team=" + selected.id() + " logo=" + (selected.logoData()==null?"default":"custom")
                                + " creator=" + selected.creatorUuid();
                        team.teamPresenceService().refresh(uuid,name);
                        team.professionProgressionService().refresh(uuid,name);
                        SchedulerUtil.runAtEntity(player,() -> player.sendMessage(Component.text(result)));
                    } catch (Exception error) {
                        getLogger().warning(error.toString());
                        SchedulerUtil.runAtEntity(player,() -> player.sendMessage(Component.text("RGBPROBE ERROR " + error)));
                    } finally { db.close(); }
                });
            }
        }
        return true;
    }
}
