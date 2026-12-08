package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.service.TeamPresenceService;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

public final class TeamCombatListener implements Listener {

    private final CloudTeamPlugin plugin;

    public TeamCombatListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player damager = resolveDamager(event);
        if (damager == null || damager.equals(victim)) return;
        TeamPresenceService.Membership attackerTeam =
                plugin.teamPresenceService().membership(damager.getUniqueId());
        TeamPresenceService.Membership victimTeam =
                plugin.teamPresenceService().membership(victim.getUniqueId());
        if (attackerTeam == null || victimTeam == null
                || !attackerTeam.teamId().equals(victimTeam.teamId())) {
            return;
        }
        if (!attackerTeam.friendlyFire()) {
            event.setCancelled(true);
        }
    }

    private Player resolveDamager(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) return player;
        if (event.getDamager() instanceof Projectile projectile
                && projectile.getShooter() instanceof Player player) {
            return player;
        }
        return null;
    }
}
