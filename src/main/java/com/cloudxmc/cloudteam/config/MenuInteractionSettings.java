package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** 聊天输入交互配置，加载后发布不可变快照。 */
public record MenuInteractionSettings(int inputTimeoutSeconds, Set<String> cancelInputs) {
    public static MenuInteractionSettings load(JavaPlugin plugin) {
        String path = "config/menu-interactions.yml";
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) plugin.saveResource(path, false);
        return from(YamlConfiguration.loadConfiguration(file));
    }

    public static MenuInteractionSettings from(YamlConfiguration yaml) {
        List<String> words = yaml.getStringList("cancel-inputs");
        if (words.isEmpty()) words = List.of("T", "取消", "cancel");
        return new MenuInteractionSettings(Math.clamp(yaml.getInt("input-timeout-seconds", 60), 15, 300),
                words.stream().map(word -> word.trim().toLowerCase(Locale.ROOT))
                        .filter(word -> !word.isEmpty()).collect(Collectors.toUnmodifiableSet()));
    }

    public boolean cancels(String text) {
        return text != null && cancelInputs.contains(text.trim().toLowerCase(Locale.ROOT));
    }
}
