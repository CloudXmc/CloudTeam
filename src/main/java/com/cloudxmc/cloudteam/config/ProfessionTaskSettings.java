package com.cloudxmc.cloudteam.config;

import com.cloudxmc.cloudteam.model.ProfessionTaskDefinition;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.model.ProfessionTaskRule;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 独立配置读取后发布不可变快照，菜单、后端与侧栏使用同一份定义。 */
public final class ProfessionTaskSettings {
    private final Map<TeamTaskType, ProfessionTaskDefinition> definitions;
    private ProfessionTaskSettings(Map<TeamTaskType, ProfessionTaskDefinition> definitions) {
        this.definitions = Map.copyOf(definitions);
    }

    public static ProfessionTaskSettings load(JavaPlugin plugin) {
        String path = "config/profession-tasks.yml";
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) plugin.saveResource(path, false);
        DefaultProfessionTasksMigration.migrate(plugin, file);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        try (var input = plugin.getResource(path)) {
            if (input != null) yaml.setDefaults(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(input, StandardCharsets.UTF_8)));
        } catch (Exception error) {
            plugin.getLogger().warning("读取职业任务默认配置失败：" + error.getMessage());
        }
        return from(yaml);
    }

    public static ProfessionTaskSettings from(YamlConfiguration yaml) {
        Map<TeamTaskType, ProfessionTaskDefinition> entries = new EnumMap<>(TeamTaskType.class);
        for (TeamTaskType type : TeamTaskType.values()) {
            if (!type.professional()) {
                entries.put(type, new ProfessionTaskDefinition(type, type.displayName(),
                        type.description(), "", "", type.target(), type.durationSeconds(), "PAPER"));
                continue;
            }
            String base = "professions." + type.profession().id();
            String path = base + ".tasks." + type.tier();
            entries.put(type, new ProfessionTaskDefinition(type,
                    yaml.getString(path + ".name", type.displayName()),
                    yaml.contains(path + ".objective", true)
                            ? yaml.getString(path + ".objective")
                            : yaml.getString(base + ".objective", type.description()),
                    yaml.getString(base + ".unit", ""),
                    yaml.getString("tiers." + type.tier(), String.valueOf(type.tier())),
                    Math.clamp(yaml.getLong(path + ".target", 1), 1, 1_000_000),
                    Math.clamp(yaml.getLong(path + ".duration-minutes", 60), 1, 1440) * 60,
                    yaml.getString(path + ".material", "PAPER"), rule(yaml, path)));
        }
        return new ProfessionTaskSettings(entries);
    }
    public ProfessionTaskDefinition definition(TeamTaskType type) { return definitions.get(type); }
    private static ProfessionTaskRule rule(YamlConfiguration yaml, String path) {
        // 旧自定义配置没有 rule 时保持原计数；不把新版默认筛选静默套到旧目标文案。
        if (!yaml.contains(path + ".rule", true)) return ProfessionTaskRule.any();
        String base = path + ".rule";
        return new ProfessionTaskRule(java.util.Set.copyOf(yaml.getStringList(base + ".sources")),
                java.util.Set.copyOf(yaml.getStringList(base + ".keys")),
                Math.clamp(yaml.getInt(base + ".minimum-level", 0), 0, 100),
                yaml.getString(base + ".environment", ""), yaml.getBoolean(base + ".distinct", false));
    }
    public List<ProfessionTaskDefinition> forProfession(ProfessionType profession) {
        return TeamTaskType.forProfession(profession).stream().map(definitions::get).toList();
    }
}
