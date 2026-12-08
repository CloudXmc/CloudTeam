package com.cloudxmc.cloudteam.command;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.Map;

/** 管理员监听子命令，主命令仅负责分派。 */
public final class ChatSpyCommand {
    private final CloudTeamPlugin plugin;
    public ChatSpyCommand(CloudTeamPlugin plugin) { this.plugin = plugin; }
    public boolean execute(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (!PermissionUtil.isAdmin(player)) {
            plugin.messages().send(player, "general.no-permission", Map.of());
            return true;
        }
        var service = plugin.teamChatService();
        if (service == null) {
            plugin.messages().send(player, "general.database-loading", Map.of());
            return true;
        }
        if (!service.spyAvailable()) {
            plugin.messages().send(player, "team-chat.spy-unavailable", Map.of());
            return true;
        }
        if (args.length > 2 || args.length == 2
                && !"on".equalsIgnoreCase(args[1]) && !"off".equalsIgnoreCase(args[1])) {
            plugin.messages().send(player, "team-chat.spy-usage", Map.of());
            return true;
        }
        boolean enabled = args.length == 2 ? "on".equalsIgnoreCase(args[1])
                : !service.spying(player.getUniqueId());
        service.spying(player.getUniqueId(), enabled);
        plugin.messages().send(player, enabled ? "team-chat.spy-on" : "team-chat.spy-off", Map.of());
        return true;
    }
}
