import com.cloudxmc.cloudteam.command.TeamTabCompleter;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** 使用权限快照代理检查 use/admin 的执行策略与补全；不依赖运行中的 Bukkit 服务器。 */
public final class CloudTeamPermissionVerification {
    public static void main(String[] args) throws Exception {
        var yaml=YamlConfiguration.loadConfiguration(Path.of("src/main/resources/plugin.yml").toFile());
        var raw=(java.util.Map<?,?>)new org.yaml.snakeyaml.Yaml().load(java.nio.file.Files.readString(Path.of("src/main/resources/plugin.yml")));
        require(((java.util.Map<?,?>)raw.get("permissions")).keySet()
                .equals(Set.of("cloudteam.use","cloudteam.admin")),"only two permission nodes");
        require(yaml.getString("commands.cloudteam.permission").equals("cloudteam.use"),"main command permission");
        require(yaml.getBoolean("permissions.cloudteam.admin.children.cloudteam.use"),"admin inherits use");
        require(yaml.getString("permissions.cloudteam.use.default").equals("true"),"existing player default retained");
        var completer=new TeamTabCompleter();
        for(boolean use:List.of(false,true)) for(boolean admin:List.of(false,true)) {
            var sender=sender(use,admin);
            require(PermissionUtil.canUse(sender)==(use||admin),"canUse");
            require(PermissionUtil.isAdmin(sender)==admin,"isAdmin");
            var root=completer.onTabComplete(sender,null,"cloudteam",new String[]{""});
            require(root.contains("menu")== (use||admin),"ordinary completion");
            for(String action:List.of("reload","holo","spy")) require(root.contains(action)==admin,"admin completion "+action);
            require(completer.onTabComplete(sender,null,"cloudteam",new String[]{"spy",""}).contains("on")==admin,"spy arguments");
            require(completer.onTabComplete(sender,null,"cloudteam",new String[]{"holo",""}).contains("set")==admin,"holo arguments");
            if(!admin) require(completer.onTabComplete(sender,null,"cloudteam",new String[]{"menu",""}).isEmpty(),"no admin target completion");
        }
        String main=java.nio.file.Files.readString(Path.of("src/main/resources/menus/主菜单.yml"));
        var menu=new YamlConfiguration();
        menu.loadFromString(main);
        require(menu.getInt("items.game-menu.slot")==49,"game menu slot");
        require(menu.getInt("items.my-team-or-create.slot")==50,"my team slot");
        require(menu.getString("items.game-menu.action").equals("PLAYER_COMMAND:playermenu open menu"),"player menu command");
        System.out.println("CloudTeam permissions/menu PASS: use/admin matrix, hidden privileged completions, inheritance, slots 49/50 and player command.");
    }
    private static CommandSender sender(boolean use,boolean admin) {
        return (CommandSender) Proxy.newProxyInstance(CommandSender.class.getClassLoader(),new Class<?>[]{CommandSender.class},(proxy,method,args)->{
            if(method.getName().equals("hasPermission")) return switch((String)args[0]) {
                case "cloudteam.use" -> use;
                case "cloudteam.admin" -> admin;
                default -> false;
            };
            if(method.getName().equals("toString")) return "PermissionSnapshot";
            throw new UnsupportedOperationException(method.getName());
        });
    }
    private static void require(boolean ok,String label) { if(!ok) throw new AssertionError(label); }
}
