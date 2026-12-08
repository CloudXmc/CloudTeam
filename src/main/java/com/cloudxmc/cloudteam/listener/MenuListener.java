package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.gui.CloudTeamMenuHolder;
import com.cloudxmc.cloudteam.gui.MenuDefinition;
import com.cloudxmc.cloudteam.gui.MenuItemDefinition;
import com.cloudxmc.cloudteam.gui.MenuSound;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.event.inventory.ClickType;

public final class MenuListener implements Listener {

    private final CloudTeamPlugin plugin;

    public MenuListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!(holder instanceof CloudTeamMenuHolder menuHolder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }
        MenuDefinition definition = plugin.menuConfig().menu(menuHolder.pageKey());
        if (definition == null) return;
        MenuItemDefinition item = definition.itemsBySlot().get(event.getRawSlot());
        if (item == null) return;
        ClickType category = event.getClick().isLeftClick() ? ClickType.LEFT
                : event.getClick().isRightClick() ? ClickType.RIGHT : event.getClick();
        String action = menuHolder.boundAction(event.getRawSlot(), category);
        if (action == null) action = item.action(event.getClick());
        if (action == null || action.isBlank() || "NONE".equalsIgnoreCase(action)) return;
        if (plugin.menuService() == null) {
            plugin.messages().send(player, "general.database-loading", java.util.Map.of());
            return;
        }
        var service = plugin.menuService();
        String resolvedAction = action;
        // 背包关闭/替换不在 InventoryClickEvent 内执行；至少延后一 tick。
        SchedulerUtil.runAtEntity(player, () -> {
            if (!player.isOnline() || plugin.menuService() != service
                    || player.getOpenInventory().getTopInventory().getHolder() != menuHolder
                    || !service.currentMenu(player.getUniqueId(), menuHolder)) return;
            playClickSound(player, definition, resolvedAction);
            service.handleAction(player, menuHolder, resolvedAction);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof CloudTeamMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (plugin.menuService() != null) {
            plugin.menuService().clearState(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof CloudTeamMenuHolder holder
                && plugin.menuService() != null) {
            plugin.menuService().menuClosed(event.getPlayer().getUniqueId(), holder);
        }
    }

    private void playClickSound(
            Player player,
            MenuDefinition definition,
            String action
    ) {
        String actionName = action;
        int separator = action.indexOf(':');
        if (separator >= 0) actionName = action.substring(0, separator);
        MenuSound sound = switch (actionName) {
            case "CLOSE" -> definition.sounds().close();
            case "PREVIOUS_PAGE", "NEXT_PAGE" -> definition.sounds().page();
            default -> definition.sounds().click();
        };
        if (sound != null) sound.play(player);
    }
}
