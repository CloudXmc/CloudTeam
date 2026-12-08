package com.cloudxmc.cloudteam.gui;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class MenuConfigService {

    private static final Map<String, String> MENU_FILES = menuFiles();

    private final JavaPlugin plugin;
    private final Map<String, MenuDefinition> menus = new ConcurrentHashMap<>();
    private volatile com.cloudxmc.cloudteam.config.MenuProgressSettings progressSettings =
            com.cloudxmc.cloudteam.config.MenuProgressSettings.defaults();
    private static final DateTimeFormatter BACKUP_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    public MenuConfigService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        progressSettings = com.cloudxmc.cloudteam.config.MenuProgressSettings.load(plugin);
        menus.clear();
        File directory = new File(plugin.getDataFolder(), "menus");
        if (!directory.exists() && !directory.mkdirs()) {
            plugin.getLogger().severe("无法创建菜单目录");
            return;
        }
        for (Map.Entry<String, String> menuEntry : MENU_FILES.entrySet()) {
            String key = menuEntry.getKey();
            String fileName = menuEntry.getValue();
            File file = new File(directory, fileName);
            if (!file.exists()) {
                File legacy = new File(directory, key + ".yml");
                if (legacy.exists()) {
                    try {
                        Files.move(legacy.toPath(), file.toPath(),
                                StandardCopyOption.REPLACE_EXISTING);
                        plugin.getLogger().info("已迁移中文菜单文件："
                                + legacy.getName() + " -> " + fileName);
                    } catch (Exception exception) {
                        plugin.getLogger().warning("迁移菜单文件失败："
                                + legacy.getName() + " -> " + fileName
                                + "，" + exception.getMessage());
                    }
                } else {
                    plugin.saveResource("menus/" + fileName, false);
                }
            }
            upgradeBundledMenu(fileName, file);
            try {
                MenuDefinition definition = loadMenu(key, file);
                menus.put(definition.key(), definition);
                archiveLegacyMenu(directory, key, file);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("加载菜单失败 " + fileName + "：" + exception.getMessage());
            }
        }
        plugin.getLogger().info("已加载菜单：" + menus.size() + "/" + MENU_FILES.size());
    }

    private void upgradeBundledMenu(String fileName, File target) {
        if (!target.exists()) return;
        try (InputStream bundledStream = plugin.getResource("menus/" + fileName)) {
            if (bundledStream == null) return;
            // 定向修正旧比赛说明，不提升资源版本整页覆盖服主的布局和自定义内容。
            if (fileName.equals("团队比赛.yml") || fileName.equals("团队任务分类.yml")) {
                com.cloudxmc.cloudteam.config.ConfigDefaults.load(plugin, "menus/" + fileName);
            }
            YamlConfiguration bundled = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(bundledStream, StandardCharsets.UTF_8));
            int bundledVersion = bundled.getInt("resource-version", 1);
            YamlConfiguration existing = YamlConfiguration.loadConfiguration(target);
            int existingVersion = existing.getInt("resource-version", 0);
            if (existingVersion >= bundledVersion) return;

            File backup = new File(plugin.getDataFolder(),
                    "upgrade-backups/" + plugin.getDescription().getVersion()
                            + "/menus/" + BACKUP_TIME.format(LocalDateTime.now())
                            + "/" + fileName);
            if (backup.getParentFile() != null) Files.createDirectories(
                    backup.getParentFile().toPath());
            Files.copy(target.toPath(), backup.toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
            plugin.saveResource("menus/" + fileName, true);
            plugin.getLogger().info("已升级菜单资源：" + fileName
                    + "，旧文件备份到 " + backup.getPath());
        } catch (Exception exception) {
            plugin.getLogger().warning("菜单资源升级失败：" + fileName
                    + "，继续使用现有文件：" + exception.getMessage());
        }
    }

    private void archiveLegacyMenu(
            File directory,
            String key,
            File chineseFile
    ) {
        File legacy = new File(directory, key + ".yml");
        if (!legacy.exists() || legacy.equals(chineseFile)) return;
        try {
            File backup = new File(plugin.getDataFolder(),
                    "upgrade-backups/" + plugin.getDescription().getVersion()
                            + "/legacy-english/" + BACKUP_TIME.format(LocalDateTime.now())
                            + "/" + legacy.getName());
            if (backup.getParentFile() != null) {
                Files.createDirectories(backup.getParentFile().toPath());
            }
            Files.move(legacy.toPath(), backup.toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
            plugin.getLogger().info("已归档旧英文菜单：" + legacy.getName()
                    + " -> " + backup.getPath());
        } catch (Exception exception) {
            plugin.getLogger().warning("归档旧英文菜单失败：" + legacy.getName()
                    + "，" + exception.getMessage());
        }
    }

    public MenuDefinition menu(String key) {
        return menus.get(key);
    }

    public com.cloudxmc.cloudteam.config.MenuProgressSettings progressSettings() {
        return progressSettings;
    }

    public boolean exists(String key) {
        return menus.containsKey(key);
    }

    /** 分页容量由实际生效的动态槽位决定；重叠/越界槽位不会被重复计数。 */
    public int pageSize(String key) {
        MenuDefinition menu = menus.get(key);
        if (menu == null) return 10;
        long slots = menu.itemsBySlot().values().stream()
                .filter(item -> DynamicMenuItemRegistry.isTemplate(key, item.id())).count();
        return (int) Math.clamp(slots, 1, 54);
    }

    private MenuDefinition loadMenu(String key, File file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String title = yaml.getString("title", "<red>未命名菜单</red>");
        int size = yaml.getInt("size", 54);
        if (size <= 0 || size > 54 || size % 9 != 0) {
            throw new IllegalArgumentException("菜单格数不是 9 的倍数：" + size);
        }
        MenuSounds defaultSounds = MenuSounds.defaults();
        ConfigurationSection soundsSection = yaml.getConfigurationSection("sounds");
        MenuSound legacyClick = MenuSound.parse(yaml.getString("sound", ""));
        MenuSounds sounds = new MenuSounds(
                sound(soundsSection, "open", defaultSounds.open()),
                legacyClick == null
                        ? sound(soundsSection, "click", defaultSounds.click())
                        : legacyClick,
                sound(soundsSection, "success", defaultSounds.success()),
                sound(soundsSection, "error", defaultSounds.error()),
                sound(soundsSection, "page", defaultSounds.page()),
                sound(soundsSection, "close", defaultSounds.close()));

        ConfigurationSection fillerSection = yaml.getConfigurationSection("filler");
        MenuFiller filler = new MenuFiller(
                MenuFiller.Mode.NONE,
                Material.WHITE_STAINED_GLASS_PANE,
                "",
                List.of(),
                0);
        if (fillerSection != null) {
            MenuFiller.Mode mode;
            try {
                mode = MenuFiller.Mode.valueOf(
                        fillerSection.getString("mode", "NONE").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                mode = MenuFiller.Mode.NONE;
            }
            filler = new MenuFiller(
                    mode,
                    material(fillerSection.getString("material", "WHITE_STAINED_GLASS_PANE")),
                    fillerSection.getString("name", ""),
                    fillerSection.getStringList("lore"),
                    fillerSection.getInt("custom-model-data", 0));
        }

        Map<Integer, MenuItemDefinition> itemsBySlot = new java.util.HashMap<>();
        ConfigurationSection items = yaml.getConfigurationSection("items");
        if (items != null) {
            for (String itemId : items.getKeys(false)) {
                ConfigurationSection item = items.getConfigurationSection(itemId);
                if (item == null) continue;
                List<Integer> slots = new ArrayList<>();
                if (item.isList("slots")) {
                    slots.addAll(item.getIntegerList("slots"));
                } else if (item.isInt("slot")) {
                    slots.add(item.getInt("slot"));
                }
                Map<ClickType, String> clickActions = new EnumMap<>(ClickType.class);
                ConfigurationSection actions = item.getConfigurationSection("actions");
                if (actions != null) {
                    for (String clickName : actions.getKeys(false)) {
                        try {
                            clickActions.put(
                                    ClickType.valueOf(clickName.toUpperCase(Locale.ROOT)),
                                    actions.getString(clickName, "NONE"));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                String defaultAction = item.getString("action", "NONE");
                String profession = item.getString("profession", "");
                if (("OPEN_PROFESSION_DETAIL".equalsIgnoreCase(defaultAction)
                        || "SELECT_PROFESSION".equalsIgnoreCase(defaultAction))
                        && !profession.isBlank()) {
                    defaultAction = defaultAction + ":" + profession.trim();
                }
                MenuItemDefinition definition = new MenuItemDefinition(
                        itemId,
                        List.copyOf(slots),
                        material(item.getString("material", "PAPER")),
                        item.getString("head", ""),
                        item.getString("headBase", ""),
                        item.getString("name", ""),
                        item.getStringList("lore"),
                        item.getInt("custom-model-data", 0),
                        defaultAction,
                        Map.copyOf(clickActions));
                for (int slot : slots) {
                    if (slot >= 0 && slot < size) itemsBySlot.put(slot, definition);
                }
            }
        }
        return new MenuDefinition(
                key, title, size, filler, sounds, Map.copyOf(itemsBySlot));
    }

    private MenuSound sound(
            ConfigurationSection section,
            String key,
            MenuSound fallback
    ) {
        if (section == null) return fallback;
        MenuSound parsed = MenuSound.parse(section.getString(key, ""));
        return parsed == null ? fallback : parsed;
    }

    private Material material(String value) {
        Material material = Material.matchMaterial(value == null ? "PAPER" : value);
        return material == null ? Material.PAPER : material;
    }

    private static Map<String, String> menuFiles() {
        LinkedHashMap<String, String> files = new LinkedHashMap<>();
        files.put("main", "主菜单.yml");
        files.put("team-view", "团队浏览.yml");
        files.put("profession-select", "职业选择.yml");
        files.put("profession-confirm", "职业确认.yml");
        files.put("professions", "职业总览.yml");
        files.put("profession-detail", "职业详情.yml");
        files.put("create", "创建团队.yml");
        files.put("invitations", "团队邀请.yml");
        files.put("team-main", "我的团队.yml");
        files.put("team-details", "团队详情.yml");
        files.put("team-tier", "团队档位.yml");
        files.put("team-level", "团队等级.yml");
        files.put("team-checkin", "团队签到.yml");
        files.put("management", "团队管理.yml");
        files.put("members", "成员列表.yml");
        files.put("member-manage", "成员管理.yml");
        files.put("invite-player", "邀请成员.yml");
        files.put("applications", "入队申请.yml");
        files.put("notice", "团队公告.yml");
        files.put("logs", "团队日志.yml");
        files.put("settings", "基础设置.yml");
        files.put("logo", "队标设置.yml");
        files.put("confirm", "操作确认.yml");
        files.put("help", "玩法说明.yml");
        files.put("team-tasks", "团队任务.yml");
        files.put("team-task-hub", "团队任务分类.yml");
        files.put("team-competition", "团队比赛.yml");
        return Collections.unmodifiableMap(files);
    }
}
