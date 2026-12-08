package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.competition.CompetitionOneHitAxe;
import org.bukkit.entity.Player;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/** 只在正式比赛内处理一击斧，避免普通世界被特殊道具影响。 */
public final class CompetitionOneHitAxeListener implements Listener {
    private final CloudTeamPlugin plugin;
    public CompetitionOneHitAxeListener(CloudTeamPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void hit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim) || !(event.getDamager() instanceof Player attacker)) return;
        var service = plugin.competitionService();
        if (service == null || !service.fighting(attacker.getUniqueId()) || !service.fighting(victim.getUniqueId())
                || service.sameSide(attacker.getUniqueId(), victim.getUniqueId())) return;
        if (com.cloudxmc.cloudteam.scheduler.SchedulerUtil.isFolia()
                && !org.bukkit.Bukkit.isOwnedByCurrentRegion(attacker)) { event.setCancelled(true); return; }
        var axe = attacker.getInventory().getItemInMainHand();
        if (!CompetitionOneHitAxe.is(axe)) return;
        // 直接走比赛淘汰状态机，避免依赖不同服务端对 Double.MAX_VALUE 伤害的截断行为。
        event.setCancelled(true);
        if(service.bedwars().protectedNow(victim.getUniqueId()))return;
        service.bedwars().attacked(attacker.getUniqueId());
        service.die(victim.getUniqueId(), false, attacker.getUniqueId());
        CompetitionOneHitAxe.consume(axe);
        attacker.getInventory().setItemInMainHand(axe.getAmount() <= 0 ? new org.bukkit.inventory.ItemStack(Material.AIR) : axe);
        // 一击斧命中后立即消耗，并播放破坏音效；调用发生在攻击者实体所属区域。
        attacker.getWorld().playSound(attacker.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.0f);
    }
}
