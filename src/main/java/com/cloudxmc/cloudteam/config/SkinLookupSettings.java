package com.cloudxmc.cloudteam.config;

import org.bukkit.plugin.java.JavaPlugin;

/** 离线服头像查询配置；读取/重载统一经配置默认值封装。 */
public record SkinLookupSettings(boolean enabled, int failedMinutes) {
    public static SkinLookupSettings load(JavaPlugin plugin) {
        var yaml = ConfigDefaults.load(plugin, "config/skin-cache.yml");
        return new SkinLookupSettings(yaml.getBoolean("lookup-by-name", false),
                Math.clamp(yaml.getInt("failed-lookup-cache-minutes", 60), 5, 1440));
    }
}
