package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class TeamTaskListener implements Listener {

    private final CloudTeamPlugin plugin;

    public TeamTaskListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (plugin.teamTaskService() != null) {
            plugin.teamTaskService().restore(event.getPlayer());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (plugin.teamTaskService() != null) {
            plugin.teamTaskService().playerQuit(event.getPlayer());
        }
    }
}
