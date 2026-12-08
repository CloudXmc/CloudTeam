package com.cloudxmc.cloudteam.config;

import com.cloudxmc.cloudteam.model.TeamTier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CreationSettings {

    private final JavaPlugin plugin;
    private volatile Map<Integer, TeamTier> tiers = Map.of();
    private volatile int confirmationTimeoutSeconds;
    private volatile boolean refundOnCreateFailure;
    private volatile long membershipCooldownSeconds;
    private volatile boolean broadcastOnCreate;

    public CreationSettings(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        Map<Integer, TeamTier> loadedTiers = new LinkedHashMap<>();
        File file = new File(plugin.getDataFolder(), "config/team-creation.yml");
        if (!file.exists()) plugin.saveResource("config/team-creation.yml", false);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        confirmationTimeoutSeconds = Math.max(10,
                config.getInt("team-creation.confirmation-timeout-seconds", 60));
        refundOnCreateFailure = config.getBoolean(
                "team-creation.refund-on-create-failure", true);
        membershipCooldownSeconds = Math.max(0L,
                config.getLong("team-creation.membership-cooldown-seconds", 3600L));
        broadcastOnCreate = config.getBoolean(
                "team-creation.broadcast-on-create", true);
        ConfigurationSection section = config.getConfigurationSection("team-creation.tiers");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                try {
                    int capacity = Integer.parseInt(key);
                    int memberLimit = section.getInt(key + ".member-limit", capacity);
                    long cost = section.getLong(key + ".cost", 0L);
                    loadedTiers.put(capacity, new TeamTier(memberLimit, cost));
                } catch (NumberFormatException ignored) {
                    plugin.getLogger().warning("忽略无效的团队档位配置：" + key);
                }
            }
        }
        if (loadedTiers.isEmpty()) {
            loadedTiers.put(3, new TeamTier(3, 1000L));
            loadedTiers.put(4, new TeamTier(4, 5000L));
            loadedTiers.put(5, new TeamTier(5, 10000L));
        }
        tiers = Map.copyOf(loadedTiers);
    }

    public TeamTier tier(int capacity) {
        return tiers.get(capacity);
    }

    public Map<Integer, TeamTier> tiers() {
        return tiers;
    }

    public int confirmationTimeoutSeconds() {
        return confirmationTimeoutSeconds;
    }

    public boolean refundOnCreateFailure() {
        return refundOnCreateFailure;
    }

    public long membershipCooldownSeconds() {
        return membershipCooldownSeconds;
    }

    public long membershipCooldownMillis() {
        return membershipCooldownSeconds * 1000L;
    }

    public boolean broadcastOnCreate() {
        return broadcastOnCreate;
    }
}
