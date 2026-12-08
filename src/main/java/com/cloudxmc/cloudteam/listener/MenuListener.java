package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.gui.CloudTeamMenuHolder;
import com.cloudxmc.cloudteam.gui.MenuDefinition;
import com.cloudxmc.cloudteam.gui.MenuItemDefinition;
import com.cloudxmc.cloudteam.gui.MenuActionResolver;
import com.cloudxmc.cloudteam.gui.MenuSound;
import com.cloudxmc.cloudteam.gui.TeamMenuIdentity;
import com.cloudxmc.cloudteam.gui.TeamLogoRenderer;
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

public final class MenuListener implements Listener {

    private final CloudTeamPlugin plugin;

    public MenuListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onInventoryClick(InventoryClickEvent event) {
        if(com.cloudxmc.cloudteam.competition.BedWarsShopHolder.isMenu(event.getView().getTopInventory())){event.setCancelled(true);return;}
        // 物资模板编辑器有独立守卫；旧类加载器菜单仍必须保持锁定。
        if (com.cloudxmc.cloudteam.competition.CompetitionLootMenu.isMenu(event.getView().getTopInventory())) {
            event.setCancelled(true); return;
        }
        InventoryHolder holder = event.getInventory().getHolder();
        if (TeamMenuIdentity.isTeamMenu(event.getView().getTopInventory())
                && (!(holder instanceof CloudTeamMenuHolder) || plugin.menuService() == null)) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player player) closeStaleMenu(player);
            return;
        }
        if (!(holder instanceof CloudTeamMenuHolder menuHolder)) {
            return;
        }
        event.setCancelled(true);
        // 数字键、Shift、副手交换、丢弃、双击和创造克隆只拦截，不执行菜单按钮。
        if (event.getClick() != org.bukkit.event.inventory.ClickType.LEFT
                && event.getClick() != org.bukkit.event.inventory.ClickType.RIGHT) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }
        if (event.getCurrentItem() == null || event.getCurrentItem().getType().isAir()) return;
        MenuDefinition definition = plugin.menuConfig().menu(menuHolder.pageKey());
        if (definition == null) return;
        MenuItemDefinition item = definition.itemsBySlot().get(event.getRawSlot());
        if (item == null) return;
        String action = MenuActionResolver.resolve(menuHolder, item, event.getRawSlot(), event.getClick());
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
        if(com.cloudxmc.cloudteam.competition.BedWarsShopHolder.isMenu(event.getView().getTopInventory())){event.setCancelled(true);return;}
        if (TeamMenuIdentity.isTeamMenu(event.getView().getTopInventory())
                || com.cloudxmc.cloudteam.competition.BedWarsShopHolder.isMenu(event.getView().getTopInventory())
                || com.cloudxmc.cloudteam.competition.CompetitionLootMenu.isMenu(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    /** 早期监听负责动作，末期守卫重新拒绝移动，避免其他常规监听重置取消状态。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void guardInventoryClick(InventoryClickEvent event) {
        if (TeamMenuIdentity.isTeamMenu(event.getView().getTopInventory())
                || com.cloudxmc.cloudteam.competition.BedWarsShopHolder.isMenu(event.getView().getTopInventory())
                || com.cloudxmc.cloudteam.competition.CompetitionLootMenu.isMenu(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void guardInventoryDrag(InventoryDragEvent event) {
        if (TeamMenuIdentity.isTeamMenu(event.getView().getTopInventory())
                || com.cloudxmc.cloudteam.competition.BedWarsShopHolder.isMenu(event.getView().getTopInventory())
                || com.cloudxmc.cloudteam.competition.CompetitionLootMenu.isMenu(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    private void closeStaleMenu(Player player) {
        var expected = player.getOpenInventory().getTopInventory();
        SchedulerUtil.runAtEntity(player, () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory() == expected) {
                player.closeInventory();
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        TeamLogoRenderer.cacheOnlineProfile(event.getPlayer());
        if (plugin.menuService() != null) {
            plugin.menuService().clearState(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        TeamLogoRenderer.cacheOnlineProfile(event.getPlayer());
        // 皮肤插件可能在登录事件之后才注入纹理，补采时仍由玩家 Entity 调度。
        Player player = event.getPlayer();
        for (long delay : new long[]{60L, 200L}) SchedulerUtil.runAtEntityDelayed(player, () -> {
            if (player.isOnline()) TeamLogoRenderer.cacheOnlineProfile(player);
        }, delay);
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
            case "CLOSE", "PLAYER_COMMAND" -> definition.sounds().close();
            case "PREVIOUS_PAGE", "NEXT_PAGE" -> definition.sounds().page();
            default -> definition.sounds().click();
        };
        if (sound != null) sound.play(player);
    }
}
