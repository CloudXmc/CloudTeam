package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.service.TeamPresenceService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.Map;

public final class TeamChatListener implements Listener {

    private final CloudTeamPlugin plugin;

    public TeamChatListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (plugin.menuService() == null || plugin.teamPresenceService() == null) return;
        Player player = event.getPlayer();
        if (plugin.menuService().isCapturingInput(player.getUniqueId())) return;
        if (!plugin.teamPresenceService().personalTeamChat(player.getUniqueId())) return;
        TeamPresenceService.Membership membership =
                plugin.teamPresenceService().membership(player.getUniqueId());
        if (membership == null || !membership.teamChatEnabled()) return;
        event.setCancelled(true);
        String content = PlainTextComponentSerializer.plainText().serialize(event.message());
        Component component = MiniMessage.miniMessage().deserialize(
                plugin.messages().plain("team.chat-format", Map.of(
                        "team", MiniMessage.miniMessage().escapeTags(membership.teamName()),
                        "player", MiniMessage.miniMessage().escapeTags(player.getName()),
                        "message", MiniMessage.miniMessage().escapeTags(content))));
        plugin.teamPresenceService().sendToTeam(membership.teamId(), component);
    }
}
