package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.ProfessionActivity;
import net.kaleidoscope.cookery.api.event.MillstoneGrindCompleteEvent;
import net.kaleidoscope.cookery.api.event.PotExtractDishEvent;
import net.kaleidoscope.cookery.api.event.ShawarmaExtractEvent;
import net.kaleidoscope.cookery.api.event.SickleHarvestEvent;
import net.kaleidoscope.cookery.api.event.StockpotExtractDishEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class CookeryEventListener implements Listener {

    private final CloudTeamPlugin plugin;

    public CookeryEventListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPotExtract(PotExtractDishEvent event) {
        award(event.getPlayer(), ProfessionType.CHEF, "pot");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStockpotExtract(StockpotExtractDishEvent event) {
        award(event.getPlayer(), ProfessionType.CHEF, "stockpot");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShawarmaExtract(ShawarmaExtractEvent event) {
        award(event.getPlayer(), ProfessionType.CHEF, "shawarma");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMillstone(MillstoneGrindCompleteEvent event) {
        if (event.player() != null) {
            award(event.player(), ProfessionType.CHEF, "millstone");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSickleHarvest(SickleHarvestEvent event) {
        // 镰刀事件未提供逐株快照时只增加原成长，不冒充指定作物委托。
        award(event.player(), ProfessionType.FARMER, "sickle");
    }

    private void award(Player player, ProfessionType profession, String source) {
        if (player == null) return;
        plugin.professionProgressionService().award(player, profession,
                ProfessionActivity.of(source, profession == ProfessionType.CHEF
                        ? ("millstone".equals(source) ? "MILLSTONE_PRODUCT" : "COOKERY_DISH") : ""));
    }
}
