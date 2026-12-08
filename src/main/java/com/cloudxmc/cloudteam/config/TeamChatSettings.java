package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;

/** 聊天限制只发布不可变数字/开关，不把 YAML 可变对象传到事件线程。 */
public record TeamChatSettings(boolean enabled, long minimumIntervalMillis, long windowMillis,
                               int maximumMessages, long duplicateMillis, int maximumLength,
                               boolean spyEnabled) {
    public static TeamChatSettings load(JavaPlugin plugin) {
        String path = "config/team-chat.yml";
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) plugin.saveResource(path, false);
        return from(YamlConfiguration.loadConfiguration(file));
    }
    public static TeamChatSettings from(YamlConfiguration yaml) {
        return new TeamChatSettings(yaml.getBoolean("enabled", true),
                Math.clamp(yaml.getLong("minimum-interval-ms", 1000), 0, 10000),
                Math.clamp(yaml.getLong("window-seconds", 8), 1, 60) * 1000,
                Math.clamp(yaml.getInt("maximum-messages", 4), 1, 20),
                Math.clamp(yaml.getLong("duplicate-seconds", 15), 0, 300) * 1000,
                Math.clamp(yaml.getInt("maximum-length", 120), 1, 256),
                yaml.getBoolean("spy-enabled", true));
    }
}
