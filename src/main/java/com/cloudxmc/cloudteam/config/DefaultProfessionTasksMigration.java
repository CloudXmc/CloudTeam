package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/** 只替换完整匹配旧默认的任务配置；服主自定义目标保持不动。 */
public final class DefaultProfessionTasksMigration {
    private DefaultProfessionTasksMigration() { }
    public static boolean matchesLegacy(YamlConfiguration existing, YamlConfiguration legacy) {
        return leaves(existing).equals(leaves(legacy));
    }
    private static Map<String, Object> leaves(YamlConfiguration yaml) {
        Map<String, Object> result = new HashMap<>();
        for (String key : yaml.getKeys(true)) {
            if (!yaml.isConfigurationSection(key)) result.put(key, yaml.get(key));
        }
        return result;
    }
    public static void migrate(JavaPlugin plugin, File file) {
        try (var oldInput = plugin.getResource("defaults/profession-tasks-legacy.yml");
             var newInput = plugin.getResource("config/profession-tasks.yml")) {
            if (oldInput == null || newInput == null) return;
            var legacy = YamlConfiguration.loadConfiguration(new InputStreamReader(oldInput, StandardCharsets.UTF_8));
            if (!matchesLegacy(YamlConfiguration.loadConfiguration(file), legacy)) return;
            var backups = plugin.getDataFolder().toPath().resolve("upgrade-backups/" + plugin.getDescription().getVersion());
            Files.createDirectories(backups);
            var backup = Files.createTempFile(backups, "profession-tasks-before-variety-", ".yml");
            Files.copy(file.toPath(), backup, StandardCopyOption.REPLACE_EXISTING);
            var temporary = Files.createTempFile(file.toPath().getParent(), "profession-tasks-", ".tmp");
            try {
                Files.copy(newInput, temporary, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporary); }
            plugin.getLogger().info("已升级职业委托难度与分类，原任务配置备份到 " + backup);
        } catch (Exception error) {
            plugin.getLogger().warning("职业委托配置升级失败，保留现有配置：" + error.getMessage());
        }
    }
}
