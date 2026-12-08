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
    private volatile boolean largeTeams;
    private volatile int descriptionMaxLength;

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
        descriptionMaxLength = Math.clamp(
                config.getInt("team-creation.description-max-length", 48), 1, 512);
        largeTeams = config.getBoolean("team-creation.large-teams.enabled", false);
        String tierPath = largeTeams ? "team-creation.large-teams.tiers" : "team-creation.tiers";
        String upgradePath = largeTeams ? "team-creation.large-teams.upgrade-costs" : "team-creation.upgrade-costs";
        ConfigurationSection upgradeSection = config.getConfigurationSection(upgradePath);
        Map<Integer, Long> loadedUpgradeCosts = new LinkedHashMap<>();
        if (upgradeSection != null) {
            for (String key : upgradeSection.getKeys(false)) {
                try { loadedUpgradeCosts.put(Integer.parseInt(key), Math.clamp(upgradeSection.getLong(key), 0L, 1000000000000L)); }
                catch (NumberFormatException ignored) { }
            }
        }
        upgradeCosts = Map.copyOf(loadedUpgradeCosts);
        ConfigurationSection section = config.getConfigurationSection(tierPath);
        if (section != null) {
            for (String key : section.getKeys(false)) {
                try {
                    int capacity = Integer.parseInt(key);
                    int memberLimit = section.getInt(key + ".member-limit", capacity);
                    boolean supported = largeTeams
                            ? capacity == 5 || capacity == 7 || capacity == 10
                            : capacity == 3 || capacity == 4 || capacity == 5;
                    if (!supported || memberLimit != capacity) {
                        plugin.getLogger().warning("忽略不匹配的团队人数档位：" + key);
                        continue;
                    }
                    long cost = Math.max(0L, section.getLong(key + ".cost", 0L));
                    loadedTiers.put(capacity, new TeamTier(memberLimit, cost));
                } catch (NumberFormatException ignored) {
                    plugin.getLogger().warning("忽略无效的团队档位配置：" + key);
                }
            }
        }
        if (loadedTiers.isEmpty() && !largeTeams) {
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

    public boolean largeTeams() { return largeTeams; }

    public int descriptionMaxLength() { return descriptionMaxLength; }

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
