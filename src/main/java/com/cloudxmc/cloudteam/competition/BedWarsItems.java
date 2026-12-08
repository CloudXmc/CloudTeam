package com.cloudxmc.cloudteam.competition;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

/** 资源带本局签名；商店只扣本局生成的四种货币，不能用改名物品或外部菜单物品支付。 */
public final class BedWarsItems {
    public static final NamespacedKey CURRENCY = new NamespacedKey("cloudteam", "bedwars-currency");
    public static final NamespacedKey DROP = new NamespacedKey("cloudteam", "bedwars-drop");
    public static final NamespacedKey UTILITY = new NamespacedKey("cloudteam", "bedwars-utility");
    public static final Set<Material> CURRENCIES = Set.of(Material.IRON_INGOT, Material.GOLD_INGOT, Material.DIAMOND, Material.EMERALD);
    private BedWarsItems() { }
    public static ItemStack currency(Material type, int amount, UUID match) {
        if (!CURRENCIES.contains(type)) throw new IllegalArgumentException("不支持的货币");
        var item = new ItemStack(type, amount); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(CURRENCY, PersistentDataType.STRING, match.toString()); item.setItemMeta(meta); return item;
    }
    public static boolean currency(ItemStack item, Material type, UUID match) {
        return item != null && match != null && CURRENCIES.contains(type) && item.getType() == type && item.hasItemMeta()
                && match.toString().equals(item.getItemMeta().getPersistentDataContainer().get(CURRENCY, PersistentDataType.STRING));
    }
    public static boolean drop(Item item, UUID match) {
        return match != null && match.toString().equals(item.getPersistentDataContainer().get(DROP, PersistentDataType.STRING));
    }
    public static boolean markedDrop(Item item) { return item.getPersistentDataContainer().has(DROP, PersistentDataType.STRING); }
    public static void markDrop(Item item, UUID match) {
        item.getPersistentDataContainer().set(DROP, PersistentDataType.STRING, match.toString());
    }
    public static int count(ItemStack[] storage, Material type, UUID match) {
        int amount = 0;
        for (var item : storage) if (currency(item, type, match)) amount += item.getAmount();
        return amount;
    }
    /** 调用者使用克隆库存；预检、扣资源、放商品全部完成后一次 setStorageContents 提交。 */
    public static boolean pay(ItemStack[] storage, Material type, int price, UUID match) {
        if (price < 0 || count(storage, type, match) < price) return false;
        int remaining = price;
        for (int i = 0; i < storage.length && remaining > 0; i++) if (currency(storage[i], type, match)) {
            int take = Math.min(remaining, storage[i].getAmount()); remaining -= take;
            if (take == storage[i].getAmount()) storage[i] = null; else storage[i].setAmount(storage[i].getAmount() - take);
        }
        return true;
    }
    public static ItemStack[] copy(ItemStack[] storage) {
        return Arrays.stream(storage).map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new);
    }
    public static boolean add(ItemStack[] storage, ItemStack item) {
        int remaining = item.getAmount();
        for (int i = 0; i < storage.length && remaining > 0; i++) {
            if (i == 8 || storage[i] == null || !storage[i].isSimilar(item)) continue;
            int amount = Math.min(remaining, Math.max(0, storage[i].getMaxStackSize() - storage[i].getAmount()));
            storage[i].setAmount(storage[i].getAmount() + amount); remaining -= amount;
        }
        for (int i = 0; i < storage.length && remaining > 0; i++) if (i != 8 && (storage[i] == null || storage[i].getType().isAir())) {
            int amount = Math.min(remaining, item.getMaxStackSize()); storage[i] = item.clone(); storage[i].setAmount(amount); remaining -= amount;
        }
        return remaining == 0;
    }
}
