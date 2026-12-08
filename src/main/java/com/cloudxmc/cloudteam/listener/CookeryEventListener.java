package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.ProfessionType;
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
        award(event.getPlayer(), ProfessionType.CHEF);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStockpotExtract(StockpotExtractDishEvent event) {
        award(event.getPlayer(), ProfessionType.CHEF);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShawarmaExtract(ShawarmaExtractEvent event) {
        award(event.getPlayer(), ProfessionType.CHEF);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMillstone(MillstoneGrindCompleteEvent event) {
        if (event.player() != null) {
            award(event.player(), ProfessionType.CHEF);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSickleHarvest(SickleHarvestEvent event) {
        award(event.player(), ProfessionType.FARMER);
    }

    private void award(Player player, ProfessionType profession) {
        if (player == null) return;
        plugin.professionProgressionService().award(player, profession);
    }
}
