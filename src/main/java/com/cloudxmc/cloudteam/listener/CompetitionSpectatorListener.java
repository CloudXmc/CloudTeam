package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import java.util.UUID;

/** 观战、准备和复活等待时的原生事件兜底；仅读取比赛状态，不触碰其他区域的活体状态。 */
public final class CompetitionSpectatorListener implements Listener {
    private final CloudTeamPlugin plugin;

    public CompetitionSpectatorListener(CloudTeamPlugin plugin) { this.plugin = plugin; }

    private boolean blocked(UUID id) {
        var service = plugin.competitionService();
        return service != null && service.participant(id) && !service.fighting(id);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void swing(PlayerAnimationEvent event) {
        if (blocked(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void attack(EntityDamageByEntityEvent event) {
        // 包括盔甲架、生物、载具，补齐旧伤害监听只处理玩家目标的缺口。
        if (event.getDamager() instanceof Player player && blocked(player.getUniqueId()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void launch(ProjectileLaunchEvent event) {
        if (event.getEntity().getShooter() instanceof Player player && blocked(player.getUniqueId()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void consume(PlayerItemConsumeEvent event) {
        if (blocked(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }
}
