package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;

/** 防止替换、踩踏、耕地、流体及实体改变原始地图；搭建边界仍由比赛监听器校验。 */
public final class CompetitionMapProtection implements Listener {
    private final CloudTeamPlugin plugin;
    public CompetitionMapProtection(CloudTeamPlugin plugin) { this.plugin = plugin; }
    private boolean original(org.bukkit.block.Block block) {
        var service = plugin.competitionService();
        return service != null && service.arenas().arena() != null
                && service.arenas().arena().contains(block.getLocation())
                && !block.getType().isAir() && !service.bedwars().placed(block, false);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void replace(BlockPlaceEvent event) {
        var service = plugin.competitionService();
        if (service != null && com.cloudxmc.cloudteam.util.PermissionUtil.isAdmin(event.getPlayer())
                && service.arenas().editing(event.getPlayer().getUniqueId())) return;
        if (service == null || !service.restricted(event.getPlayer().getUniqueId())) return;
        if (event instanceof BlockMultiPlaceEvent multiple) {
            if (multiple.getReplacedBlockStates().stream().anyMatch(state -> !state.getType().isAir())) event.setCancelled(true);
        } else if (!event.getBlockReplacedState().getType().isAir()) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void entityChange(EntityChangeBlockEvent event) { if (original(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void interact(PlayerInteractEvent event) {
        var service=plugin.competitionService();
        if (service != null && com.cloudxmc.cloudteam.util.PermissionUtil.isAdmin(event.getPlayer())
                && service.arenas().editing(event.getPlayer().getUniqueId())) return;
        if (service == null || !service.restricted(event.getPlayer().getUniqueId()) || event.getClickedBlock() == null) return;
        var block=event.getClickedBlock(); if (!original(block)) return;
        if (event.getAction()==Action.PHYSICAL) event.setCancelled(true);
        if (event.getAction()==Action.RIGHT_CLICK_BLOCK && event.getItem()!=null) {
            String item=event.getItem().getType().name();
            if(item.endsWith("_HOE")||item.endsWith("_SHOVEL")||item.endsWith("_AXE")||item.equals("FLINT_AND_STEEL"))
                event.setUseInteractedBlock(Event.Result.DENY);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void flow(BlockFromToEvent event) { if (original(event.getToBlock())) event.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void form(BlockFormEvent event) { if (original(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void bucketFill(PlayerBucketFillEvent event) {
        var service=plugin.competitionService();
        if(service!=null&&com.cloudxmc.cloudteam.util.PermissionUtil.isAdmin(event.getPlayer())
                &&service.arenas().editing(event.getPlayer().getUniqueId()))return;
        if(service!=null&&service.restricted(event.getPlayer().getUniqueId())&&original(event.getBlock()))event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void bucketEmpty(PlayerBucketEmptyEvent event) {
        var service=plugin.competitionService();
        if(service!=null&&com.cloudxmc.cloudteam.util.PermissionUtil.isAdmin(event.getPlayer())
                &&service.arenas().editing(event.getPlayer().getUniqueId()))return;
        if(service!=null&&service.restricted(event.getPlayer().getUniqueId())&&original(event.getBlock()))event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void harvest(PlayerHarvestBlockEvent event) {
        var service=plugin.competitionService();
        if(service!=null&&com.cloudxmc.cloudteam.util.PermissionUtil.isAdmin(event.getPlayer())
                &&service.arenas().editing(event.getPlayer().getUniqueId()))return;
        if(service!=null&&service.restricted(event.getPlayer().getUniqueId())&&original(event.getHarvestedBlock()))event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void fertilize(BlockFertilizeEvent event) {
        if(event.getBlocks().stream().anyMatch(state->original(state.getBlock())))event.setCancelled(true);
    }
}
