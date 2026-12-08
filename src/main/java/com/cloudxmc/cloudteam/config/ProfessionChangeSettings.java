package com.cloudxmc.cloudteam.config;

import org.bukkit.plugin.java.JavaPlugin;

/** 转职只发布不可变设置，重载时由新服务读取。 */
public record ProfessionChangeSettings(boolean enabled, long cost) {
    public static ProfessionChangeSettings load(JavaPlugin plugin) {
        var yaml = ConfigDefaults.load(plugin, "config/profession-change.yml");
        return new ProfessionChangeSettings(yaml.getBoolean("enabled", true),
                Math.clamp(yaml.getLong("cost", 10000L), 1L, 1000000000L));
    }
}
