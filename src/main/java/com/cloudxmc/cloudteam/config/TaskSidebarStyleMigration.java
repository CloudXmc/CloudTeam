package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Map;

/** 只升级完整匹配旧内置默认值的侧栏，不覆盖服主自行改过的内容。 */
public final class TaskSidebarStyleMigration {
    private TaskSidebarStyleMigration() { }
    public static void migrate(JavaPlugin plugin, File file) {
        try (var oldStream = plugin.getResource("defaults/task-sidebar-legacy.yml");
             var newStream = plugin.getResource("messages.yml")) {
            if (oldStream == null || newStream == null) return;
            var oldStyle = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(oldStream, StandardCharsets.UTF_8));
            var bundled = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(newStream, StandardCharsets.UTF_8));
            var existing = YamlConfiguration.loadConfiguration(file);
            if (!matchesLegacy(existing, oldStyle)) return;
            var backups = plugin.getDataFolder().toPath().resolve(
                    "upgrade-backups/" + plugin.getDescription().getVersion());
            Files.createDirectories(backups);
            var backup = Files.createTempFile(backups, "messages-before-sidebar-", ".yml");
            Files.copy(file.toPath(), backup, StandardCopyOption.REPLACE_EXISTING);
            var style = bundled.getConfigurationSection("team-task.sidebar");
            if (style == null) return;
            existing.set("team-task.sidebar", style.getValues(true));
            var temporary = Files.createTempFile(file.toPath().getParent(), "messages-sidebar-", ".tmp");
            try {
                existing.save(temporary.toFile());
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporary); }
            plugin.getLogger().info("已升级任务侧栏默认样式，原消息文件备份到 " + backup);
        } catch (Exception error) {
            plugin.getLogger().warning("任务侧栏样式升级失败，保留现有消息文件：" + error.getMessage());
        }
    }

    public static boolean matchesLegacy(YamlConfiguration existing, YamlConfiguration legacy) {
        var section = existing.getConfigurationSection("team-task.sidebar");
        if (section == null) return false;
        Map<String, Object> old = legacy.getValues(true);
        return section.getValues(true).equals(old);
    }
}
