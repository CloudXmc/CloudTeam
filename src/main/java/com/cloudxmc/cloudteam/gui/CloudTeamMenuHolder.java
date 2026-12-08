package com.cloudxmc.cloudteam.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class CloudTeamMenuHolder implements InventoryHolder {

    private final String pageKey;
    private final String parentPage;
    private final MenuContext context;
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

    public void inventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
