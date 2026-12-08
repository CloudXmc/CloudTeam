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
                () -> plugin.teamHealthService().refresh(event.getPlayer().getUniqueId()), 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (plugin.teamHealthService() != null) {
            plugin.teamHealthService().remove(event.getPlayer());
        }
    }
}
