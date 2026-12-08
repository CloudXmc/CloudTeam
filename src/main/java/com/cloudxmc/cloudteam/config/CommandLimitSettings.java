package com.cloudxmc.cloudteam.config;

import org.bukkit.plugin.java.JavaPlugin;

public record CommandLimitSettings(boolean enabled, long intervalMillis, boolean bypassAdmin) {
    public static CommandLimitSettings load(JavaPlugin plugin) {
        var yaml = ConfigDefaults.load(plugin, "config/command-limits.yml");
        return new CommandLimitSettings(yaml.getBoolean("command-limits.enabled", true),
                Math.clamp(yaml.getLong("command-limits.interval-millis", 1000L), 0L, 60000L),
                yaml.getBoolean("command-limits.bypass-admin", false));
    }
}
