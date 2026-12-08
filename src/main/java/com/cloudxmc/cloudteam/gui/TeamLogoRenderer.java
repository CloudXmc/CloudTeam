package com.cloudxmc.cloudteam.gui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.Base64;
import java.util.UUID;

/** 队标只生成展示副本；调用方必须位于打开菜单的玩家 Entity 上下文。 */
public final class TeamLogoRenderer {
    private TeamLogoRenderer() { }

    public static ItemStack create(String serialized, UUID creatorUuid) {
        if (serialized != null && !serialized.isBlank()) {
            try {
                ItemStack custom = ItemStack.deserializeBytes(Base64.getDecoder().decode(serialized));
                if (!custom.getType().isAir()) {
                    custom.setAmount(1);
                    return custom;
                }
            } catch (RuntimeException ignored) {
                // 无效历史数据回退默认外观，不访问或消耗玩家背包中的物品。
            }
        }
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(creatorUuid));
            head.setItemMeta(meta);
        }
        return head;
    }
}
