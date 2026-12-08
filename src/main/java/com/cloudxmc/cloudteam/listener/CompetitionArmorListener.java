package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.competition.CompetitionArmor;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockDispenseArmorEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** 仅锁定带比赛标记的头盔和胸甲，不影响普通背包与赛前装备恢复。 */
public final class CompetitionArmorListener implements Listener {
    private final CloudTeamPlugin plugin;
    public CompetitionArmorListener(CloudTeamPlugin plugin) { this.plugin = plugin; }

    private boolean active(Player player) {
        var service = plugin.competitionService();
        return service != null && service.restricted(player.getUniqueId())
                && !service.players().restoring(player.getUniqueId());
    }
    private boolean lockedSlot(Player player, int inventorySlot) {
        return (inventorySlot >= 36 && inventorySlot <= 39)
                && CompetitionArmor.isLocked(player.getInventory().getItem(inventorySlot));
    }
    private boolean replacesLocked(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        EquipmentSlot slot = item.getType().getEquipmentSlot();
        return slot == EquipmentSlot.HEAD && lockedSlot(player, 39)
                || slot == EquipmentSlot.CHEST && lockedSlot(player, 38)
                || slot == EquipmentSlot.LEGS && lockedSlot(player, 37)
                || slot == EquipmentSlot.FEET && lockedSlot(player, 36);
    }

    private boolean placingLockedArmor(InventoryClickEvent event, Player player) {
        ItemStack cursor = event.getCursor();
        if (!CompetitionArmor.isLocked(cursor)
                || event.getClickedInventory() != player.getInventory()
                || event.getSlotType() != InventoryType.SlotType.ARMOR) return false;
        EquipmentSlot equipmentSlot = cursor.getType().getEquipmentSlot();
        return (equipmentSlot == EquipmentSlot.HEAD && event.getSlot() == 39)
                || (equipmentSlot == EquipmentSlot.CHEST && event.getSlot() == 38)
                || (equipmentSlot == EquipmentSlot.LEGS && event.getSlot() == 37)
                || (equipmentSlot == EquipmentSlot.FEET && event.getSlot() == 36);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !active(player)) return;
        // 包含普通点击、Shift 脱下、数字键、副手键、丢弃和创造模式中键。
        // 光标上的锁定护甲允许放回它对应的装备槽，修复头盔被取下后无法重新穿戴。
        boolean puttingBack = placingLockedArmor(event, player);
        if (!puttingBack && (event.getClickedInventory() == player.getInventory() && lockedSlot(player, event.getSlot())
                || CompetitionArmor.isLocked(event.getCurrentItem()) || CompetitionArmor.isLocked(event.getCursor())
                || event.isShiftClick() && replacesLocked(player, event.getCurrentItem())
                || event.getAction() == InventoryAction.COLLECT_TO_CURSOR && replacesLocked(player, event.getCursor())))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void drag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !active(player)) return;
        boolean puttingBack = CompetitionArmor.isLocked(event.getOldCursor())
                && event.getRawSlots().size() == 1
                && event.getRawSlots().stream().anyMatch(raw -> {
                    if (event.getView().getInventory(raw) != player.getInventory()) return false;
                    int slot = event.getView().convertSlot(raw);
                    EquipmentSlot equipment = event.getOldCursor().getType().getEquipmentSlot();
                    return equipment == EquipmentSlot.HEAD && slot == 39
                            || equipment == EquipmentSlot.CHEST && slot == 38
                            || equipment == EquipmentSlot.LEGS && slot == 37
                            || equipment == EquipmentSlot.FEET && slot == 36;
                });
        if (!puttingBack && (CompetitionArmor.isLocked(event.getOldCursor()) || event.getRawSlots().stream().anyMatch(raw ->
                event.getView().getInventory(raw) == player.getInventory()
                        && lockedSlot(player, event.getView().convertSlot(raw))))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void interact(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                && event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        if (active(event.getPlayer()) && replacesLocked(event.getPlayer(), event.getItem()))
            event.setUseItemInHand(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void dispense(BlockDispenseArmorEvent event) {
        // 发射器事件只读取 UUID 和待穿戴物品，不跨 Region 访问目标玩家背包。
        if (!(event.getTargetEntity() instanceof Player player)) return;
        var service = plugin.competitionService();
        var slot = event.getItem().getType().getEquipmentSlot();
        if (service != null && service.restricted(player.getUniqueId())
                && (slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST
                || slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET)) event.setCancelled(true);
    }
}
