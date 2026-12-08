import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;

/** 仅用于 ce-runtime 验证玩家命令及菜单切换，不代替真实 PlayerMenu 的兼容性测试。 */
public final class GameMenuRuntimeFixture extends JavaPlugin implements CommandExecutor {
    @Override public void onEnable() { getCommand("playermenu").setExecutor(this); }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        if(!(sender instanceof Player player)||!player.getName().equals("VarietyCheck")) return false;
        if(args.length!=2||!args[0].equals("open")||!args[1].equals("menu")) return false;
        boolean owned=Bukkit.isOwnedByCurrentRegion(player);
        boolean closed=player.getOpenInventory().getTopInventory().getSize()==5;
        player.sendMessage(Component.text("Fixture player command: owned="+owned+",closed="+closed+",op="+player.isOp()));
        player.openInventory(Bukkit.createInventory(null,9,Component.text("游戏菜单测试")));
        return true;
    }
}
