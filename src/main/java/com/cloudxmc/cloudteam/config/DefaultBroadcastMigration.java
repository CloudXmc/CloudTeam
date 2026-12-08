package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** 旧内置创建广播升级；自定义广播逐字保留，修改前备份完整消息文件。 */
public final class DefaultBroadcastMigration {
    private static final String LEGACY = "<dark_gray>[</dark_gray><gradient:#FFD36E:#FF8A65>团队系统</gradient><dark_gray>]</dark_gray> <white>{player}</white> <gray>创建了</gray><yellow>{capacity_name}团队</yellow> <white>{team}</white>";
    private DefaultBroadcastMigration() { }

    public static void migrate(JavaPlugin plugin, File file) {
        var existing = YamlConfiguration.loadConfiguration(file);
        if (!LEGACY.equals(existing.getString("create.broadcast"))) return;
        try (var stream = plugin.getResource("messages.yml")) {
            if (stream == null) return;
            var defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            String target = defaults.getString("create.broadcast");
            if (target == null || target.equals(LEGACY)) return;
            var backups = plugin.getDataFolder().toPath().resolve("upgrade-backups/" + plugin.getDescription().getVersion());
            Files.createDirectories(backups);
            var backup = Files.createTempFile(backups,"messages-before-broadcast-",".yml");
            Files.copy(file.toPath(),backup,StandardCopyOption.REPLACE_EXISTING);
            existing.set("create.broadcast",target);
            var temporary = Files.createTempFile(file.toPath().getParent(),"messages-broadcast-",".tmp");
            try {
                existing.save(temporary.toFile());
                Files.move(temporary,file.toPath(),StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporary); }
            plugin.getLogger().info("已升级团队创建广播，原消息文件备份到 " + backup);
        } catch (Exception error) {
            plugin.getLogger().warning("创建广播升级失败，保留现有消息文件：" + error.getMessage());
        }
    }
}
