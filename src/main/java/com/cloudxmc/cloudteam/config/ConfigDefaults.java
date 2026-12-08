package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** 仅补齐缺失配置；写入前保留原文件，解析失败时绝不覆盖。 */
public final class ConfigDefaults {
    private ConfigDefaults() { }

    public static YamlConfiguration load(JavaPlugin plugin, String resource) {
        Path file = plugin.getDataFolder().toPath().resolve(resource);
        if (!Files.exists(file)) plugin.saveResource(resource, false);
        try (var stream = plugin.getResource(resource)) {
            if (stream == null) throw new IllegalStateException("缺少内嵌配置：" + resource);
            YamlConfiguration current = new YamlConfiguration();
            current.options().parseComments(true);
            current.load(file.toFile());
            YamlConfiguration defaults = new YamlConfiguration();
            defaults.options().parseComments(true);
            defaults.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            List<String> added = supplement(current, defaults, resource);
            if (!added.isEmpty()) {
                Path directory = plugin.getDataFolder().toPath().resolve("upgrade-backups")
                        .resolve(plugin.getDescription().getVersion()).resolve("config");
                Files.createDirectories(directory);
                Path backup = Files.createTempFile(directory, file.getFileName() + "-", ".bak");
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
                Path pending = Files.createTempFile(file.getParent(), "cloudteam-config-", ".tmp");
                try {
                    current.save(pending.toFile());
                    Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(pending);
                }
                plugin.getLogger().info("已补齐配置 " + resource + "：" + String.join("、", added));
            }
            return current;
        } catch (Exception error) {
            throw new IllegalStateException("配置读取或补齐失败，请检查 " + resource + "：" + error.getMessage(), error);
        }
    }

    public static List<String> supplement(YamlConfiguration current, YamlConfiguration defaults,
                                           String resource) {
        List<String> added = new ArrayList<>();
        // 仅升级旧内置的一分钟邀请；其余自定义时长不覆盖，load 会先备份再写回。
        String invitationKey = "team-creation.invitation-validity-seconds";
        if (resource.equals("config/team-creation.yml") && current.contains(invitationKey, true)
                && current.getLong(invitationKey) == 60L) {
            current.set(invitationKey, defaults.get(invitationKey));
            current.setComments(invitationKey, defaults.getComments(invitationKey));
            added.add(invitationKey + "（旧默认邀请改为三天）");
        }
        if (resource.equals("messages.yml") && "<green>{player} 已在线，邀请将在 60 秒后失效。</green>"
                .equals(current.getString("team.target-online"))) {
            current.set("team.target-online", defaults.get("team.target-online"));
            added.add("team.target-online（移除固定时长）");
        }
        // 只迁移完全匹配的旧内置值，自定义曲线与敏感词列表保持原样。
        if (resource.equals("config.yml") && current.getIntegerList("professions.level-required-experience")
                .equals(List.of(100, 160, 240, 340, 460, 600, 760, 940, 1140, 0))) {
            current.set("professions.level-required-experience", defaults.get("professions.level-required-experience"));
            current.setComments("professions.level-required-experience", defaults.getComments("professions.level-required-experience"));
            added.add("professions.level-required-experience（旧默认曲线升级）");
        }
        if (resource.equals("config/team-name-rules.yml") && current.getStringList("team-name.banned-word.words")
                .equals(List.of("示例违规词", "badword_example"))) {
            current.set("team-name.banned-word.words", defaults.get("team-name.banned-word.words"));
            current.setComments("team-name.banned-word.words", defaults.getComments("team-name.banned-word.words"));
            added.add("team-name.banned-word.words（移除占位示例词）");
        }
        merge(current, defaults, "", resource, added);
        return List.copyOf(added);
    }

    private static void merge(YamlConfiguration current, ConfigurationSection defaults,
                              String parent, String resource, List<String> added) {
        for (String key : defaults.getKeys(false)) {
            String path = parent.isEmpty() ? key : parent + "." + key;
            // 旧自定义任务缺少 rule 表示统计所有有效行为，不能静默追加默认筛选条件。
            if (resource.equals("config/profession-tasks.yml") && path.matches("professions\\.[^.]+\\.tasks\\.[^.]+\\.rule")) continue;
            boolean missing = !current.contains(path, true);
            if (defaults.isConfigurationSection(key)) {
                if (missing) current.createSection(path);
                if (current.isConfigurationSection(path)) {
                    merge(current, defaults.getConfigurationSection(key), path, resource, added);
                }
            } else if (missing) {
                current.set(path, defaults.get(key));
                added.add(path);
            }
            if (missing) {
                current.setComments(path, defaults.getComments(key));
                current.setInlineComments(path, defaults.getInlineComments(key));
            }
        }
    }
}
