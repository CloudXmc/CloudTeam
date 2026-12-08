package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;

public final class CloudTeamConfig {

    private final JavaPlugin plugin;
    private volatile StorageSettings storage;
    private volatile TeamSettings team;
    private volatile CheckinSettings checkin;
    private volatile String serverId;
    private volatile boolean maintenanceServer;
    private volatile boolean professionsProgressionEnabled;
    private volatile long teamProfessionExperienceRatioPercent;
    private volatile ProfessionSettings professionSettings;
    private volatile MemberSettings memberSettings;
    private volatile SyncSettings syncSettings;
    private volatile boolean economyEnabled;
    private volatile boolean requireVault;
    private volatile String placeholderPrefix;
    private volatile String placeholderSuffix;
    private volatile String placeholderDefault;
    private volatile HologramSettings hologram;
    private java.util.concurrent.CompletableFuture<Void> configWrites = java.util.concurrent.CompletableFuture.completedFuture(null);

    public CloudTeamConfig(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public synchronized void load() {
        ConfigDefaults.load(plugin, "config.yml");
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();
        hologram = HologramSettings.from(config);
        String configuredServerId = config.getString("server-id", "server");
        serverId = configuredServerId == null || configuredServerId.isBlank()
                ? "server"
                : configuredServerId.trim();
        maintenanceServer = config.getBoolean("maintenance-server", true);
        professionsProgressionEnabled = config.getBoolean("professions.progression-enabled", true);
        teamProfessionExperienceRatioPercent = Math.clamp(
                config.getLong("team.profession-experience-ratio-percent", 10L),
                0L, 100L);
        List<Long> professionRequirements = new ArrayList<>();
        for (Integer value : config.getIntegerList(
                "professions.level-required-experience")) {
            professionRequirements.add(Math.max(0L, value.longValue()));
        }
        int professionMaxLevel = Math.clamp(
                config.getInt("professions.max-level", 10), 1, 10);
        while (professionRequirements.size() < professionMaxLevel) {
            professionRequirements.add(0L);
        }
        Map<String, Long> actionExperience = new LinkedHashMap<>();
        var actionSection = config.getConfigurationSection(
                "professions.action-experience");
        if (actionSection != null) {
            for (String key : actionSection.getKeys(false)) {
                actionExperience.put(key, Math.max(0L, actionSection.getLong(key)));
            }
        }
        Map<String, Map<Integer, List<String>>> professionRewards = new LinkedHashMap<>();
        var rewardsSection = config.getConfigurationSection("professions.rewards");
        if (rewardsSection != null) {
            for (String professionId : rewardsSection.getKeys(false)) {
                var levels = rewardsSection.getConfigurationSection(professionId);
                if (levels == null) continue;
                Map<Integer, List<String>> levelRewards = new LinkedHashMap<>();
                for (String levelKey : levels.getKeys(false)) {
                    try {
                        levelRewards.put(
                                Integer.parseInt(levelKey),
                                List.copyOf(levels.getStringList(levelKey)));
                    } catch (NumberFormatException ignored) {
                    }
                }
                professionRewards.put(professionId, Map.copyOf(levelRewards));
            }
        }
        professionSettings = new ProfessionSettings(
                professionsProgressionEnabled,
                professionMaxLevel,
                Math.max(1L, config.getLong("professions.daily-experience-cap", 2000L)),
                List.copyOf(professionRequirements),
                Map.copyOf(actionExperience),
                Map.copyOf(professionRewards));
        memberSettings = new MemberSettings(
                Math.clamp(config.getInt("members.max-level", 100), 1, 100),
                Math.max(1, config.getInt("members.levels-per-team-level", 10)),
                Math.max(0L, config.getLong("members.online-experience-per-minute", 5L)),
                Math.max(1L, config.getLong("members.daily-experience-cap", 600L)),
                Math.clamp(config.getLong(
                        "members.profession-experience-ratio-percent", 25L), 0L, 100L),
                Math.max(1L, config.getLong("members.level-experience-base", 100L)),
                Math.max(0L, config.getLong("members.level-experience-step", 25L)));
        syncSettings = new SyncSettings(
                config.getBoolean("cross-server-sync.enabled", false),
                Math.max(1, config.getInt("cross-server-sync.poll-interval-seconds", 2)),
                Math.max(1, config.getInt("cross-server-sync.retention-hours", 24)));
        economyEnabled = config.getBoolean("economy.enabled", true);
        requireVault = config.getBoolean("economy.require-vault", true);
        placeholderDefault = config.getString("placeholders.default", "");
        placeholderPrefix = config.getString(
                "placeholders.prefixBrackets",
                config.getString("placeholders.team-name-prefix", "&7[&f"));
        placeholderSuffix = config.getString(
                "placeholders.suffixBrackets",
                config.getString("placeholders.team-name-suffix", "&7]"));

        StorageSettings.Type storageType;
        try {
            storageType = StorageSettings.Type.valueOf(
                    config.getString("storage.type", "sqlite").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            storageType = StorageSettings.Type.SQLITE;
        }
        StorageSettings.MysqlSettings mysql = new StorageSettings.MysqlSettings(
                config.getString("storage.mysql.host", "127.0.0.1"),
                Math.max(1, config.getInt("storage.mysql.port", 3306)),
                config.getString("storage.mysql.database", "cloudteam"),
                config.getString("storage.mysql.username", "root"),
                config.getString("storage.mysql.password", ""),
                config.getBoolean("storage.mysql.use-ssl", false),
                Math.max(1000, config.getInt("storage.mysql.connection-timeout-ms", 5000)),
                config.getString("storage.mysql.driver-jar",
                        "lib/mariadb-java-client-3.4.1.jar"),
                config.getString("storage.mysql.driver-download-url",
                        "https://repo1.maven.org/maven2/org/mariadb/jdbc/"
                                + "mariadb-java-client/3.4.1/mariadb-java-client-3.4.1.jar"));
        storage = new StorageSettings(
                storageType,
                config.getString("storage.sqlite-file", "cloudteam.db"),
                mysql,
                Math.max(0, config.getInt("database.write-retries", 3)),
                Math.max(1000L, config.getLong("database.operation-timeout-ms", 8000L)));

        int maxLevel = Math.clamp(config.getInt("team.max-level", 10), 1, 10);
        List<Long> requirements = new ArrayList<>();
        for (Integer value : config.getIntegerList("team.level-required-experience")) {
            requirements.add(Math.max(0L, value.longValue()));
        }
        while (requirements.size() < maxLevel) requirements.add(0L);
        team = new TeamSettings(
                maxLevel,
                Math.max(0, config.getInt("team.health-per-level", 2)),
                List.copyOf(requirements),
                true);
        checkin = new CheckinSettings(
                Math.max(0L, config.getLong("checkin.default-progress", 50L)),
                Math.max(0.0D, config.getDouble("checkin.vip-multiplier", 1.25D)),
                Math.max(0.0D, config.getDouble("checkin.svip-multiplier", 1.50D)),
                config.getString("checkin.default-group", "default"),
                config.getString("checkin.vip-group", "vip"),
                config.getString("checkin.svip-group", "svip"));
    }

    public StorageSettings storage() {
        return storage;
    }

    public TeamSettings team() {
        return team;
    }

    public CheckinSettings checkin() {
        return checkin;
    }

    public String serverId() {
        return serverId;
    }

    public boolean maintenanceServer() {
        return maintenanceServer;
    }

    public boolean professionsProgressionEnabled() {
        return professionsProgressionEnabled;
    }

    public long teamProfessionExperienceRatioPercent() {
        return teamProfessionExperienceRatioPercent;
    }

    public ProfessionSettings professions() {
        return professionSettings;
    }

    public MemberSettings members() {
        return memberSettings;
    }

    public SyncSettings sync() {
        return syncSettings;
    }

    public boolean economyEnabled() {
        return economyEnabled;
    }

    public boolean requireVault() {
        return requireVault;
    }

    public String placeholderPrefix() {
        return placeholderPrefix;
    }

    public String placeholderSuffix() {
        return placeholderSuffix;
    }

    public String placeholderDefault() {
        return placeholderDefault;
    }

    public HologramSettings hologram() { return hologram; }

    /** 在调用者上下文生成文本快照，文件写入串行异步执行，避免 Region 内等待磁盘。 */
    public synchronized void updateHologram(Map<String, Object> changes) {
        FileConfiguration config = plugin.getConfig();
        changes.forEach((key, value) -> config.set("hologram." + key, value));
        hologram = HologramSettings.from(config);
        String snapshot = config.saveToString();
        configWrites = configWrites.handle((v, error) -> null).thenCompose(ignored ->
                com.cloudxmc.cloudteam.scheduler.SchedulerUtil.supplyAsync(() -> {
                    var target = plugin.getDataFolder().toPath().resolve("config.yml");
                    java.nio.file.Path pending = null;
                    try {
                        pending = java.nio.file.Files.createTempFile(target.getParent(), "hologram-config-", ".tmp");
                        java.nio.file.Files.writeString(pending, snapshot, java.nio.charset.StandardCharsets.UTF_8);
                        java.nio.file.Files.move(pending, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    } catch (java.io.IOException error) {
                        plugin.getLogger().warning("保存全息榜配置失败：" + error.getMessage());
                    } finally {
                        if (pending != null) try { java.nio.file.Files.deleteIfExists(pending); }
                        catch (java.io.IOException ignoredError) { }
                    }
                    return null;
                }));
    }
}
