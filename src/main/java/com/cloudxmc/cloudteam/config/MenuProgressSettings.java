package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

/** 菜单成长条的不可变样式；文件只在配置加载/重载阶段读取。 */
public record MenuProgressSettings(int segments, String symbol,
                                   String completedFormat, String remainingFormat) {
    public MenuProgressSettings {
        segments = Math.clamp(segments, 5, 40);
        if (symbol == null || symbol.isBlank() || symbol.codePointCount(0, symbol.length()) != 1
                || symbol.contains("<") || symbol.contains(">") || symbol.contains("§")
                || symbol.codePoints().anyMatch(Character::isISOControl)) symbol = "|";
        completedFormat = format(completedFormat, "<gradient:#69F0AE:#40C4FF>{bar}</gradient>");
        remainingFormat = format(remainingFormat, "<dark_gray>{bar}</dark_gray>");
    }

    public static MenuProgressSettings defaults() {
        return new MenuProgressSettings(25, "|", null, null);
    }

    public static MenuProgressSettings load(JavaPlugin plugin) {
        return from(ConfigDefaults.load(plugin, "config/menu-progress.yml"));
    }

    public static MenuProgressSettings from(ConfigurationSection yaml) {
        return new MenuProgressSettings(yaml.getInt("segments", 25),
                yaml.getString("symbol", "|"), yaml.getString("completed-format"),
                yaml.getString("remaining-format"));
    }

    private static String format(String value, String fallback) {
        return value == null || !value.contains("{bar}") ? fallback : value;
    }
}
