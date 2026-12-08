package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** 只在持有玩家的 Entity 上下文处理装备；护甲档位在本局死亡后保留。 */
public final class BedWarsEquipment {
    private BedWarsEquipment() { }
    public static void spawn(CloudTeamPlugin plugin, Player player, BedWarsRound round, int side) {
        player.getInventory().clear();
        player.getInventory().setItem(0, durable(Material.WOODEN_SWORD));
        // 退出床只在准备阶段使用；正式对局开始后必须移除，避免玩家绕过比赛规则主动退出。
        player.getInventory().setItem(8, null);
        player.getInventory().setHelmet(CompetitionArmor.create(Material.LEATHER_HELMET, side));
        player.getInventory().setChestplate(CompetitionArmor.create(Material.LEATHER_CHESTPLATE, side));
        armor(player, round.armor(player.getUniqueId()), side);
        refresh(player, round, side);
    }
    public static ItemStack durable(Material material) {
        var item = new ItemStack(material); var meta = item.getItemMeta(); meta.setUnbreakable(true); item.setItemMeta(meta); return item;
    }
    public static void armor(Player player, int tier, int side) {
        Material legs = tier >= 3 ? Material.DIAMOND_LEGGINGS
                : tier == 2 ? Material.IRON_LEGGINGS
                : tier == 1 ? Material.CHAINMAIL_LEGGINGS : Material.LEATHER_LEGGINGS;
        Material boots = tier >= 3 ? Material.DIAMOND_BOOTS
                : tier == 2 ? Material.IRON_BOOTS
                : tier == 1 ? Material.CHAINMAIL_BOOTS : Material.LEATHER_BOOTS;
        player.getInventory().setLeggings(CompetitionArmor.create(legs, side));
        player.getInventory().setBoots(CompetitionArmor.create(boots, side));
    }
    public static void refresh(Player player, BedWarsRound round, int side) {
        if (!round.open()) return;
        int sharpness = round.level(side, BedWarsRound.Upgrade.SHARPNESS);
        int protection = round.level(side, BedWarsRound.Upgrade.PROTECTION);
        var storage = player.getInventory().getStorageContents();
        for (var item : storage) if (item != null && item.getType().name().endsWith("_SWORD")) {
            if (sharpness > 0) item.addUnsafeEnchantment(Enchantment.SHARPNESS, sharpness);
        }
        player.getInventory().setStorageContents(storage);
        var armor = player.getInventory().getArmorContents();
        for (var item : armor) if (item != null && protection > 0)
            item.addUnsafeEnchantment(Enchantment.PROTECTION, protection);
        player.getInventory().setArmorContents(armor);
        int haste = round.level(side, BedWarsRound.Upgrade.HASTE);
        if (haste > 0) player.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, haste - 1, true, false));
    }
}
