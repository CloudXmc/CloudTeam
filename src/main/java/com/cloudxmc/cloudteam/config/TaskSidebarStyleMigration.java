package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.List;

/** 只升级完整匹配旧内置默认值的侧栏，不覆盖服主自行改过的内容。 */
public final class TaskSidebarStyleMigration {
    private TaskSidebarStyleMigration() { }
    public static void migrate(JavaPlugin plugin, File file) {
        try (var oldStream = plugin.getResource("defaults/task-sidebar-legacy.yml");
             var recentStream = plugin.getResource("defaults/task-sidebar-0.12.12.yml");
             var compactStream = plugin.getResource("defaults/task-sidebar-0.12.13.yml");
             var newStream = plugin.getResource("messages.yml")) {
            if (oldStream == null || recentStream == null || compactStream == null || newStream == null) return;
            var oldStyle = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(oldStream, StandardCharsets.UTF_8));
            var bundled = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(newStream, StandardCharsets.UTF_8));
            var recentStyle = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(recentStream, StandardCharsets.UTF_8));
            var compactStyle = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(compactStream, StandardCharsets.UTF_8));
            var existing = new YamlConfiguration();
            existing.options().parseComments(true);
            existing.load(file);
            if (!applyStyle(existing, bundled, List.of(oldStyle, recentStyle, compactStyle))) return;
            var backups = plugin.getDataFolder().toPath().resolve(
                    "upgrade-backups/" + plugin.getDescription().getVersion());
            Files.createDirectories(backups);
            var backup = Files.createTempFile(backups, "messages-before-sidebar-", ".yml");
            Files.copy(file.toPath(), backup, StandardCopyOption.REPLACE_EXISTING);
            var temporary = Files.createTempFile(file.toPath().getParent(), "messages-sidebar-", ".tmp");
            try {
                existing.save(temporary.toFile());
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporary); }
            plugin.getLogger().info("已更新任务侧栏样式或补齐原行序，原消息文件备份到 " + backup);
        } catch (Exception error) {
            plugin.getLogger().warning("任务侧栏样式升级失败，保留现有消息文件：" + error.getMessage());
        }
    }

    /** 仅识别的完整旧默认换肤；自定义样式补入旧行序，避免缩短默认布局误隐藏自定义行。 */
    public static boolean applyStyle(YamlConfiguration existing, YamlConfiguration bundled,
                                     List<YamlConfiguration> legacyStyles) {
        String path = "team-task.sidebar";
        var style = bundled.getConfigurationSection(path);
        if (style == null || !existing.isConfigurationSection(path)) return false;
        if (legacyStyles.stream().anyMatch(legacy -> matchesLegacy(existing, legacy))) {
            existing.set(path, null);
            existing.createSection(path, style.getValues(true));
            for (String key : style.getKeys(false)) existing.setComments(path + "." + key, style.getComments(key));
            return true;
        }
        if (!existing.contains(path + ".lines", true)) {
            existing.set(path + ".lines", List.of("rule", "task", "profession", "target", "spacer-progress",
                    "progress", "bar", "spacer-time", "remaining", "started", "deadline", "rule", "quit-rule"));
            existing.setComments(path + ".lines", List.of("保留自定义侧栏原 13 行顺序；可自行调整，最多显示 15 行。"));
            return true;
        }
        return false;
    }

    public static boolean matchesLegacy(YamlConfiguration existing, YamlConfiguration legacy) {
        var section = existing.getConfigurationSection("team-task.sidebar");
        if (section == null) return false;
        Map<String, Object> old = legacy.getValues(true);
        return section.getValues(true).equals(old);
    }
}
