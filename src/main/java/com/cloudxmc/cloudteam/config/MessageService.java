package com.cloudxmc.cloudteam.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class MessageService {

    private final JavaPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private volatile YamlConfiguration messages;
    private volatile String prefix = "";

    public MessageService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) plugin.saveResource("messages.yml", false);
        TaskSidebarStyleMigration.migrate(plugin, file);
        DefaultBroadcastMigration.migrate(plugin, file);
        messages = ConfigDefaults.load(plugin, "messages.yml");
        try (InputStream stream = plugin.getResource("messages.yml")) {
            if (stream != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
                messages.setDefaults(defaults);
            }
        } catch (Exception exception) {
            plugin.getLogger().warning("读取内嵌消息默认值失败：" + exception.getMessage());
        }
        prefix = messages.getString("prefix", "");
    }

    public void send(CommandSender sender, String key, Map<String, String> replacements) {
        sender.sendMessage(component(key, replacements));
    }

    public Component component(String key, Map<String, String> replacements) {
        return componentInternal(key, replacements, true);
    }

    public Component componentWithoutPrefix(
            String key,
            Map<String, String> replacements
    ) {
        return componentInternal(key, replacements, false);
    }

    /** 解析带组件占位符的消息，避免把已着色的名称再次 escape 成可见标签。 */
    public Component componentWithoutPrefix(String key, Map<String, String> replacements,
                                            Map<String, Component> components) {
        String raw = messages.getString(key);
        if (raw == null) raw = "<red>缺少消息配置：</red><white>" + key + "</white>";
        String resolved = raw;
        for (Map.Entry<String, String> entry : replacements.entrySet())
            resolved = resolved.replace("{" + entry.getKey() + "}", entry.getValue());
        var resolvers = new java.util.ArrayList<TagResolver>();
        for (Map.Entry<String, Component> entry : components.entrySet()) {
            String tag = "ct_" + entry.getKey().replaceAll("[^A-Za-z0-9_-]", "_");
            resolved = resolved.replace("{" + entry.getKey() + "}", "<" + tag + ">");
            resolvers.add(Placeholder.component(tag, entry.getValue()));
        }
        return miniMessage.deserialize(resolved, resolvers.toArray(TagResolver[]::new));
    }

    private Component componentInternal(
            String key,
            Map<String, String> replacements,
            boolean includePrefix
    ) {
        String raw = messages.getString(key);
        if (raw == null) {
            raw = "<red>缺少消息配置：</red><white>" + key + "</white>";
        }
        String resolved = includePrefix ? prefix + raw : raw;
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            resolved = resolved.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return miniMessage.deserialize(resolved);
    }

    public String plain(String key, Map<String, String> replacements) {
        // 先读取内嵌默认值，避免旧配置缺少新增消息时直接显示键名。
        String raw = messages.getString(key);
        if (raw == null) raw = key;
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            raw = raw.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return raw;
    }

    public MiniMessage miniMessage() {
        return miniMessage;
    }

    public java.util.List<String> list(String key) {
        return java.util.List.copyOf(messages.getStringList(key));
    }
}
