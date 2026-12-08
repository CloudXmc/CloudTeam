package com.cloudxmc.cloudteam.competition;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;

/** 比赛阵营装备工厂；调用者必须处于穿戴玩家的 Entity 上下文。 */
public final class CompetitionArmor {
    private static final NamespacedKey MARKER = new NamespacedKey("cloudteam", "competition-armor");
    private CompetitionArmor() { }

    public static ItemStack create(Material material, boolean red) {
        return create(material, red ? 0 : 1);
    }
    public static ItemStack create(Material material, int side) {
        var item = new ItemStack(material);
        var meta = item.getItemMeta();
        if (meta instanceof LeatherArmorMeta leather) leather.setColor(BedWarsSide.values()[side].color());
        // 不可损坏避免标识装备被打碎；绑定诅咒与事件守卫共同防止脱下、替换。
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.BINDING_CURSE, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);
        meta.getPersistentDataContainer().set(MARKER, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public static boolean isLocked(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE);
    }
}
