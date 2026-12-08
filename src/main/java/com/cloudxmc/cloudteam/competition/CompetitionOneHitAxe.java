package com.cloudxmc.cloudteam.competition;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** 比赛专用一次性一击斧的创建、识别和消耗。 */
public final class CompetitionOneHitAxe {
    private static final NamespacedKey MARKER = new NamespacedKey("cloudteam", "competition-one-hit-axe");
    private CompetitionOneHitAxe() { }

    public static ItemStack create(String materialName, String name) {
        return create(materialName, name, java.util.List.of("<gray>命中敌方参赛者后立即消耗</gray>"));
    }

    public static ItemStack create(String materialName, String name, java.util.List<String> lore) {
        Material material;
        try { material = Material.valueOf(materialName); }
        catch (IllegalArgumentException ignored) { material = Material.NETHERITE_AXE; }
        if (!material.name().endsWith("_AXE")) material = Material.NETHERITE_AXE;
        ItemStack item = new ItemStack(material, 1);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MiniMessage.miniMessage().deserialize(name == null ? "<red><bold>一击斧</bold></red>" : name));
        meta.lore(lore.stream().map(MiniMessage.miniMessage()::deserialize).toList());
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(MARKER, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public static boolean is(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE);
    }

    public static void consume(ItemStack item) {
        if (item == null) return;
        if (item.getAmount() <= 1) item.setAmount(0);
        else item.setAmount(item.getAmount() - 1);
    }
}
