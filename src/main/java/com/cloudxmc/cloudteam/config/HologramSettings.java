package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.ConfigurationSection;
import java.util.UUID;

/** 全息榜只读配置，不把可变 YAML 对象交给计时器或 Region。 */
public record HologramSettings(boolean enabled, boolean onlyMaintenance, String world,
        double x, double y, double z, long intervalSeconds, int viewRange, int topSize, UUID entityId) {
    public static HologramSettings from(ConfigurationSection config) {
        UUID id = null;
        try { id = UUID.fromString(config.getString("hologram.entity-uuid", "")); }
        catch (IllegalArgumentException ignored) { }
        return new HologramSettings(config.getBoolean("hologram.enabled", false),
                config.getBoolean("hologram.only-maintenance-server", true),
                config.getString("hologram.world", "world"),
                finite(config.getDouble("hologram.x", 0.5), 0.5),
                finite(config.getDouble("hologram.y", 66), 66),
                finite(config.getDouble("hologram.z", 0.5), 0.5),
                Math.clamp(config.getLong("hologram.update-interval-seconds", 60), 10L, 86400L),
                Math.clamp(config.getInt("hologram.view-range", 20), 1, 128),
                Math.clamp(config.getInt("hologram.top-size", 3), 1, 10), id);
    }
    private static double finite(double value, double fallback) { return Double.isFinite(value) ? value : fallback; }
}
