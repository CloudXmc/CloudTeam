package com.cloudxmc.cloudteam.gui;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class MenuConfigService {

    private static final List<String> MENU_FILES = List.of(
            "main.yml", "team-view.yml", "profession-select.yml", "profession-confirm.yml",
            "professions.yml", "profession-detail.yml", "create.yml", "invitations.yml",
            "team-main.yml", "team-details.yml", "team-level.yml", "team-checkin.yml",
            "management.yml", "members.yml", "member-manage.yml", "invite-player.yml",
            "applications.yml", "notice.yml", "logs.yml", "settings.yml", "logo.yml",
            "confirm.yml", "help.yml", "team-tasks.yml");

    private final JavaPlugin plugin;
    private final Map<String, MenuDefinition> menus = new ConcurrentHashMap<>();

    public MenuConfigService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        menus.clear();
        File directory = new File(plugin.getDataFolder(), "menus");
        if (!directory.exists() && !directory.mkdirs()) {
            plugin.getLogger().severe("无法创建菜单目录");
            return;
        }
        for (String fileName : MENU_FILES) {
            File file = new File(directory, fileName);
            if (!file.exists()) plugin.saveResource("menus/" + fileName, false);
            try {
                MenuDefinition definition = loadMenu(fileName, file);
                menus.put(definition.key(), definition);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("加载菜单失败 " + fileName + "：" + exception.getMessage());
            }
        }
        plugin.getLogger().info("已加载菜单：" + menus.size() + "/" + MENU_FILES.size());
    }

    public MenuDefinition menu(String key) {
        return menus.get(key);
    }

    public boolean exists(String key) {
        return menus.containsKey(key);
    }

    private MenuDefinition loadMenu(String fileName, File file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String key = fileName.substring(0, fileName.length() - 4);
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
}
