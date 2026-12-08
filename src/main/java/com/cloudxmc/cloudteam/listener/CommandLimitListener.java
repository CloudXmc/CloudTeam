package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** 清理指令限流会话，避免离线玩家 UUID 累积。 */
public final class CommandLimitListener implements Listener {
    private final CloudTeamPlugin plugin;
    public CommandLimitListener(CloudTeamPlugin plugin) { this.plugin = plugin; }
    @EventHandler public void onQuit(PlayerQuitEvent event) {
        if (plugin.commandRateLimiter() != null) plugin.commandRateLimiter().clear(event.getPlayer().getUniqueId());
    }
}
