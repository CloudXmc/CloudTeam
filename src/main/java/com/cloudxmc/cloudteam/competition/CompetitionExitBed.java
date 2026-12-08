package com.cloudxmc.cloudteam.competition;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** 比赛期间放在最后一个快捷栏位的退出比赛床，使用 PDC 防止普通床误触发退出。 */
public final class CompetitionExitBed {
    private static final String KEY = "competition-exit-bed";

    private CompetitionExitBed() { }

    public static ItemStack create(NamespacedKey key, boolean red) {
        return create(key, red, "<yellow><bold>退出比赛</bold></yellow>", java.util.List.of("<gray>右键退出当前比赛</gray>"));
    }

    public static ItemStack create(NamespacedKey key, boolean red, String name, java.util.List<String> lore) {
        ItemStack item = new ItemStack(red ? Material.RED_BED : Material.BLUE_BED);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage()
                .deserialize(name));
        meta.lore(lore.stream().map(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage()::deserialize).toList());
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public static boolean is(ItemStack item, NamespacedKey key) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }
}
