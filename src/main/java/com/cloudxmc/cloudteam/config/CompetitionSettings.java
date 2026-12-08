package com.cloudxmc.cloudteam.config;

import org.bukkit.plugin.java.JavaPlugin;

public record CompetitionSettings(boolean enabled, int invitationSeconds, int preparationSeconds,
                                  int durationSeconds, int cooldownSeconds, long maxBlocks, double voidY, int buildMaxY,
                                  int lootMinimum, int lootMaximum, boolean selectionParticles,
                                  int selectionRange, int selectionMaximum, boolean oneHitAxeEnabled,
                                  String oneHitAxeMaterial, String oneHitAxeName,
                                  int dailyPlayerLimit, int dailyTeamLimit,
                                  long winnerReward, long participationReward, long drawReward,
                                  java.util.List<String> deathReturnCommands,
                                  String finishReturnCommand, boolean finishEnableFlight) {
    private static final long MAX_ARENA_BLOCKS = 5_000_000;

    public static CompetitionSettings load(JavaPlugin plugin) {
        var yaml = ConfigDefaults.load(plugin, "config/team-competition.yml");
        return new CompetitionSettings(yaml.getBoolean("enabled", true),
                Math.clamp(yaml.getInt("invitation-seconds", 60), 15, 300),
                Math.clamp(yaml.getInt("preparation-seconds", 10), 5, 60),
                Math.clamp(yaml.getInt("duration-seconds", 1200), 60, 3600),
                Math.clamp(yaml.getInt("cooldown-seconds", 60), 60, 3600),
                Math.clamp(yaml.getLong("max-arena-blocks", MAX_ARENA_BLOCKS), 4096, MAX_ARENA_BLOCKS),
                Math.clamp(yaml.getDouble("void-y", 0), -2048, 2048),
                Math.clamp(yaml.getInt("build-max-y", 128), -2048, 2048),
                Math.clamp(yaml.getInt("barrels.minimum-items", 3), 1, 27),
                Math.clamp(yaml.getInt("barrels.maximum-items", 8), 1, 27),
                yaml.getBoolean("barrels.selection-particles.enabled", true),
                Math.clamp(yaml.getInt("barrels.selection-particles.range", 32), 4, 64),
                Math.clamp(yaml.getInt("barrels.selection-particles.max-visible", 16), 1, 32),
                yaml.getBoolean("one-hit-axe.enabled", false),
                axeMaterial(yaml.getString("one-hit-axe.material", "NETHERITE_AXE")),
                yaml.getString("one-hit-axe.name", "<red><bold>一击斧</bold></red>"),
                Math.clamp(yaml.getInt("daily-limit.player-matches", 0), 0, 20),
                Math.clamp(yaml.getInt("daily-limit.team-matches", 0), 0, 50),
                reward(yaml.getLong("rewards.winner", 1000L)),
                reward(yaml.getLong("rewards.participation", 250L)),
                reward(yaml.getLong("rewards.draw", 500L)),
                java.util.List.copyOf(yaml.getStringList("blocked-death-return-commands")),
                "", // 保留公开构造器兼容性；赛后外部传送指令已停用。
                yaml.getBoolean("finish-return.enable-flight", true));
    }

    private static long reward(long amount) { return Math.clamp(amount, 0L, 1_000_000_000_000L); }

    private static String axeMaterial(String configured) {
        if (configured == null || !configured.matches("[A-Z0-9_]+")
                || !configured.endsWith("_AXE")) return "NETHERITE_AXE";
        try { return org.bukkit.Material.valueOf(configured).name(); }
        catch (IllegalArgumentException ignored) { return "NETHERITE_AXE"; }
    }
}
