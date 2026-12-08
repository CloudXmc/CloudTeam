package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.competition.CompetitionService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;

/**
 * 比赛期间的飞行隔离。SweetFlight 等飞行插件最终仍会经过 Bukkit 的飞行状态，
 * 因此这里同时拦截切换事件，并在移动事件中兜底关闭外部插件重新打开的飞行状态。
 */
public final class CompetitionFlightListener implements Listener {
    private final CloudTeamPlugin plugin;

    public CompetitionFlightListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
        if (plugin.getServer().getPluginManager().getPlugin("SweetFlight") != null
                || plugin.getServer().getPluginManager().getPlugin("sweetfilght") != null
                || plugin.getServer().getPluginManager().getPlugin("SweetFilght") != null) {
            plugin.getLogger().info("已启用 SweetFlight 飞行隔离兼容：准备和比赛禁飞，观战独立允许飞行，结束后恢复原状态。");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void toggle(PlayerToggleFlightEvent event) {
        var service = service();
        if (service == null) return;
        if (service.spectating(event.getPlayer().getUniqueId())) {
            event.setCancelled(true); event.getPlayer().setAllowFlight(true); event.getPlayer().setFlying(true); return;
        }
        if (!service.flightBlocked(event.getPlayer().getUniqueId())) return;
        if(event.getPlayer().getGameMode()==org.bukkit.GameMode.SPECTATOR)return;
        event.setCancelled(true);
        disable(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(PlayerMoveEvent event) {
        var service = service();
        if (service == null) return;
        if (service.spectating(event.getPlayer().getUniqueId())) {
            if (!event.getPlayer().getAllowFlight()) event.getPlayer().setAllowFlight(true);
            if (!event.getPlayer().isFlying()) event.getPlayer().setFlying(true);
            return;
        }
        if (!service.flightBlocked(event.getPlayer().getUniqueId())) return;
        if(event.getPlayer().getGameMode()==org.bukkit.GameMode.SPECTATOR)return;
        if (event.getPlayer().isFlying() || event.getPlayer().getAllowFlight()) disable(event.getPlayer());
    }

    private CompetitionService service() {
        return plugin.competitionService();
    }

    private void disable(org.bukkit.entity.Player player) {
        if (player.isFlying()) player.setFlying(false);
        if (player.getAllowFlight()) player.setAllowFlight(false);
    }
}
