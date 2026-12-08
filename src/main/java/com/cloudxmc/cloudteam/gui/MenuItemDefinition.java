package com.cloudxmc.cloudteam.gui;

import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;

import java.util.List;
import java.util.Map;

public record MenuItemDefinition(
        String id,
        List<Integer> slots,
        Material material,
        String head,
        String headBase,
        String displayName,
        List<String> lore,
        int customModelData,
        String defaultAction,
        Map<ClickType, String> clickActions
) {
    public String action(ClickType clickType) {
        if (clickType == ClickType.LEFT && clickActions.containsKey(ClickType.LEFT)) {
            return clickActions.get(ClickType.LEFT);
        }
        if (clickType == ClickType.RIGHT && clickActions.containsKey(ClickType.RIGHT)) {
            return clickActions.get(ClickType.RIGHT);
        }
        return defaultAction;
    }
}
