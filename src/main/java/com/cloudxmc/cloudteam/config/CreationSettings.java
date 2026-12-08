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
    private volatile boolean broadcastOnLevelUp;
    private volatile long invitationValiditySeconds;
    private volatile long applicationValiditySeconds;
    private volatile Map<Integer, Long> upgradeCosts = Map.of();

    public CreationSettings(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        Map<Integer, TeamTier> loadedTiers = new LinkedHashMap<>();
        YamlConfiguration config = ConfigDefaults.load(plugin, "config/team-creation.yml");
        confirmationTimeoutSeconds = Math.max(10,
                config.getInt("team-creation.confirmation-timeout-seconds", 60));
        refundOnCreateFailure = config.getBoolean(
                "team-creation.refund-on-create-failure", true);
        membershipCooldownSeconds = Math.clamp(
                config.getLong("team-creation.membership-cooldown-seconds", 3600L), 0L, 315360000L);
        invitationValiditySeconds = Math.clamp(
                config.getLong("team-creation.invitation-validity-seconds", 259200L), 10L, 604800L);
        applicationValiditySeconds = Math.clamp(
                config.getLong("team-creation.application-validity-seconds", 86400L), 60L, 2592000L);
        broadcastOnCreate = config.getBoolean(
                "team-creation.broadcast-on-create", true);
        broadcastOnLevelUp = config.getBoolean(
                "team-creation.broadcast-on-level-up", true);
        upgradeCosts = Map.of(4, Math.clamp(config.getLong("team-creation.upgrade-costs.4", 50000L), 0L, 1000000000000L),
                5, Math.clamp(config.getLong("team-creation.upgrade-costs.5", 100000L), 0L, 1000000000000L));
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

    public boolean broadcastOnLevelUp() { return broadcastOnLevelUp; }

    public long invitationValiditySeconds() { return invitationValiditySeconds; }
    public long applicationValiditySeconds() { return applicationValiditySeconds; }

    /** 跨级升级累加每个中间档位费用，3→5 不会绕过 3→4 的费用。 */
    public long upgradeCost(int currentCapacity, int targetCapacity) {
        long cost = 0;
        Map<Integer, Long> snapshot = upgradeCosts;
        for (int capacity = currentCapacity + 1; capacity <= targetCapacity; capacity++) {
            cost += snapshot.getOrDefault(capacity, 0L);
        }
        return cost;
    }
}
