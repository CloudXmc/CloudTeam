package com.cloudxmc.cloudteam.config;

import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

/** 起床战争规则的不可变快照；不在比赛 tick 中读取 YAML。 */
public record BedWarsSettings(int registrationSeconds, int minimumTeams, int maximumTeams, int membersPerTeam,
                              int respawnSeconds, int invulnerabilitySeconds, int bedsDestroySeconds,
                              int resourceUpgradeSeconds, int resourceSecondUpgradeSeconds,
                              int baseRadius, int generatorCap, int maxGenerators,
                              int ironSeconds, int goldSeconds, int diamondSeconds, int emeraldSeconds,
                              boolean generatorHolograms, int generatorHologramRange,
                              Material killRewardMaterial, int killRewardAmount) {
    public static BedWarsSettings load(JavaPlugin plugin) {
        var y = ConfigDefaults.load(plugin, "config/bedwars.yml");
        int first = Math.clamp(y.getInt("generators.upgrade-seconds", 180), 30, 3600);
        int maximum = Math.clamp(y.getInt("lobby.maximum-teams", 8), 3, 8);
        Material rewardMaterial;
        try { rewardMaterial = Material.valueOf(y.getString("kill-reward.material", "IRON_INGOT").toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException error) { rewardMaterial = Material.IRON_INGOT; }
        if (!com.cloudxmc.cloudteam.competition.BedWarsItems.CURRENCIES.contains(rewardMaterial)) rewardMaterial = Material.IRON_INGOT;
        return new BedWarsSettings(Math.clamp(y.getInt("lobby.registration-seconds", 60), 15, 300),
                Math.clamp(y.getInt("lobby.minimum-teams", 3), 3, maximum), maximum,
                Math.clamp(y.getInt("lobby.members-per-team", 5), 1, 5),
                Math.clamp(y.getInt("respawn-seconds", 3), 1, 30),
                Math.clamp(y.getInt("invulnerability-seconds", 3), 0, 10),
                Math.clamp(y.getInt("beds-destroy-seconds", 480), 0, 3600), first,
                Math.clamp(y.getInt("generators.second-upgrade-seconds", 360), first + 1, 7200),
                Math.clamp(y.getInt("base-radius", 8), 3, 24),
                Math.clamp(y.getInt("generators.item-cap", 48), 4, 128),
                Math.clamp(y.getInt("generators.max-points", 16), 4, 32),
                Math.clamp(y.getInt("generators.iron-seconds", 1), 1, 60),
                Math.clamp(y.getInt("generators.gold-seconds", 5), 1, 120),
                Math.clamp(y.getInt("generators.diamond-seconds", 20), 1, 300),
                Math.clamp(y.getInt("generators.emerald-seconds", 30), 1, 300),
                y.getBoolean("generators.hologram.enabled", true),
                Math.clamp(y.getInt("generators.hologram.range", 24), 4, 64), rewardMaterial,
                Math.clamp(y.getInt("kill-reward.amount", 8), 0, 64));
    }
}
