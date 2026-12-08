package com.cloudxmc.cloudteam.config;

import org.bukkit.plugin.java.JavaPlugin;

public record TeamLogSettings(boolean enabled, int retentionDays, int intervalSeconds,
                              boolean onlyMaintenanceServer, int batchSize, int maxBatches) {
    public static TeamLogSettings load(JavaPlugin plugin) {
        var yaml = ConfigDefaults.load(plugin, "config/team-logs.yml");
        return new TeamLogSettings(yaml.getBoolean("team-logs.enabled", true),
                Math.clamp(yaml.getInt("team-logs.retention-days", 7), 1, 3650),
                Math.clamp(yaml.getInt("team-logs.cleanup-interval-seconds", 3600), 60, 86400),
                yaml.getBoolean("team-logs.only-maintenance-server", true),
                Math.clamp(yaml.getInt("team-logs.batch-size", 1000), 1, 5000),
                Math.clamp(yaml.getInt("team-logs.max-batches", 10), 1, 100));
    }
    public long cutoff(long nowMillis) { return nowMillis - retentionDays * 86400000L; }
}
