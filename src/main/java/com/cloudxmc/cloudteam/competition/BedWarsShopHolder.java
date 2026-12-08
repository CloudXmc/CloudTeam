package com.cloudxmc.cloudteam.competition;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import java.util.UUID;
import java.util.Map;
import com.cloudxmc.cloudteam.config.BedWarsShopSettings;

/** 私有界面身份与本局票据，不以标题区分商店。 */
public final class BedWarsShopHolder implements InventoryHolder {
    private final UUID player,match;
    private final boolean upgrades;
    private final String category;
    private final BedWarsNpcs.Shop npc;
    private Inventory inventory;
    private BedWarsShopSettings settings;
    private Map<Integer, BedWarsShopSettings.Product> products = Map.of();
    public BedWarsShopHolder(UUID player,UUID match,boolean upgrades,String category,BedWarsNpcs.Shop npc) {
        this.player=player;this.match=match;this.upgrades=upgrades;this.category=category;this.npc=npc;
    }
    public UUID player(){return player;} public UUID match(){return match;}
    public boolean upgrades(){return upgrades;} public String category(){return category;}
    public BedWarsNpcs.Shop npc(){return npc;}
    public void inventory(Inventory value){inventory=value;}
    public void display(BedWarsShopSettings value, Map<Integer, BedWarsShopSettings.Product> products) {
        this.settings = value; this.products = Map.copyOf(products);
    }
    public BedWarsShopSettings settings(){return settings;}
    public BedWarsShopSettings.Product product(int slot){return products.get(slot);}
    @Override public Inventory getInventory(){return inventory;}
    public static boolean isMenu(Inventory inventory){var holder=inventory.getHolder();return holder!=null && holder.getClass().getName().equals(BedWarsShopHolder.class.getName());}
}
