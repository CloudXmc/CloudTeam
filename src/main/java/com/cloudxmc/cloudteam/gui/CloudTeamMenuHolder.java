package com.cloudxmc.cloudteam.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.event.inventory.ClickType;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class CloudTeamMenuHolder implements InventoryHolder {

    private final String pageKey;
    private final String parentPage;
    private final MenuContext context;
    private final Map<Integer, Map<ClickType, String>> boundActions =
            new ConcurrentHashMap<>();
    private Inventory inventory;

    public CloudTeamMenuHolder(String pageKey, String parentPage, MenuContext context) {
        this.pageKey = pageKey;
        this.parentPage = parentPage;
        this.context = context;
    }

    public String pageKey() {
        return pageKey;
    }

    public String parentPage() {
        return parentPage;
    }

    public MenuContext context() {
        return context;
    }

    public void bindAction(int slot, ClickType clickType, String action) {
        boundActions.computeIfAbsent(slot, ignored -> new ConcurrentHashMap<>())
                .put(clickType, action);
    }

    public String boundAction(int slot, ClickType clickType) {
        Map<ClickType, String> actions = boundActions.get(slot);
        return actions == null ? null : actions.get(clickType);
    }

    public void inventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
