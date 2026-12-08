package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class TeamHealthListener implements Listener {

    private final CloudTeamPlugin plugin;

    public TeamHealthListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (plugin.teamHealthService() == null) return;
        SchedulerUtil.runAtEntityDelayed(event.getPlayer(),
                () -> {
                    plugin.teamHealthService().refresh(event.getPlayer().getUniqueId());
                    if (plugin.teamPresenceService() != null) {
                        plugin.teamPresenceService().refresh(
                                event.getPlayer().getUniqueId(),
                                event.getPlayer().getName());
                    }
                    if (plugin.placeholderCacheService() != null) {
                        plugin.placeholderCacheService().refresh(
                                event.getPlayer().getUniqueId(),
                                event.getPlayer().getName());
                    }
                    if (plugin.memberProgressionService() != null) {
                        plugin.memberProgressionService().playerJoined(
                                event.getPlayer().getUniqueId(),
                                event.getPlayer().getName());
                    }
                }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (plugin.teamHealthService() != null) {
            plugin.teamHealthService().remove(event.getPlayer());
        }
        if (plugin.teamPresenceService() != null) {
            plugin.teamPresenceService().clear(event.getPlayer().getUniqueId());
        }
        if (plugin.placeholderCacheService() != null) {
            plugin.placeholderCacheService().clear(event.getPlayer().getUniqueId());
        }
        if (plugin.memberProgressionService() != null) {
            plugin.memberProgressionService().playerQuit(
                    event.getPlayer().getUniqueId());
        }
    }
}
