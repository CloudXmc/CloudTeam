package com.cloudxmc.cloudteam;

import com.cloudxmc.cloudteam.command.TeamCommand;
import com.cloudxmc.cloudteam.command.TeamTabCompleter;
import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.config.MessageService;
import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.config.TeamNameRules;
import com.cloudxmc.cloudteam.economy.TeamEconomy;
import com.cloudxmc.cloudteam.economy.VaultEconomy;
import com.cloudxmc.cloudteam.gui.MenuConfigService;
import com.cloudxmc.cloudteam.gui.MenuService;
import com.cloudxmc.cloudteam.listener.MenuChatListener;
import com.cloudxmc.cloudteam.listener.MenuListener;
import com.cloudxmc.cloudteam.listener.TeamHealthListener;
import com.cloudxmc.cloudteam.listener.ProfessionEventListener;
import com.cloudxmc.cloudteam.listener.TeamChatListener;
import com.cloudxmc.cloudteam.listener.TeamCombatListener;
import com.cloudxmc.cloudteam.listener.TeamTaskListener;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.service.LuckPermsService;
import com.cloudxmc.cloudteam.service.TeamNameValidator;
import com.cloudxmc.cloudteam.service.TeamHealthService;
import com.cloudxmc.cloudteam.service.TeamChatFormatter;
import com.cloudxmc.cloudteam.service.ProfessionProgressionService;
import com.cloudxmc.cloudteam.service.AntiFarmService;
import com.cloudxmc.cloudteam.service.TeamPresenceService;
import com.cloudxmc.cloudteam.service.TeamHologramService;
import com.cloudxmc.cloudteam.service.MemberProgressionService;
import com.cloudxmc.cloudteam.service.TeamSyncService;
import com.cloudxmc.cloudteam.service.TeamTaskService;
import com.cloudxmc.cloudteam.service.TeamBroadcastService;
import com.cloudxmc.cloudteam.service.TeamService;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamRepository;
import com.cloudxmc.cloudteam.storage.TeamSyncRepository;
import com.cloudxmc.cloudteam.storage.TeamTaskRepository;
import com.cloudxmc.cloudteam.integration.PlaceholderCacheService;
import com.cloudxmc.cloudteam.integration.CloudTeamPlaceholderExpansion;
import com.cloudxmc.cloudteam.integration.CookeryIntegration;
import com.cloudxmc.cloudteam.integration.SidebarDependencyService;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class CloudTeamPlugin extends JavaPlugin {

    private CloudTeamConfig settings;
    private CreationSettings creationSettings;
    private TeamNameRules nameRules;
    private MessageService messages;
    private MenuConfigService menuConfig;
    private DatabaseManager database;
    private TeamService teamService;
    private com.cloudxmc.cloudteam.service.ProfessionChangeService professionChangeService;
    public com.cloudxmc.cloudteam.service.ProfessionChangeService professionChangeService() { return professionChangeService; }
    private com.cloudxmc.cloudteam.service.TeamAdminService teamAdminService;
    private MenuService menuService;
    private TeamHealthService teamHealthService;
    private ProfessionProgressionService professionProgressionService;
    private AntiFarmService antiFarmService;
    private TeamPresenceService teamPresenceService;
    private PlaceholderCacheService placeholderCacheService;
    private CloudTeamPlaceholderExpansion placeholderExpansion;
    private TeamHologramService teamHologramService;
    private MemberProgressionService memberProgressionService;
    private TeamSyncService teamSyncService;
    private TeamTaskService teamTaskService;
    private com.cloudxmc.cloudteam.config.ProfessionTaskSettings professionTasks;
    private SidebarDependencyService sidebarDependencies;
    private volatile TeamBroadcastService teamBroadcastService;
    private TeamChatFormatter teamChatFormatter;
    private com.cloudxmc.cloudteam.service.TeamChatService teamChatService;
    private Listener cookeryListener;
    private TeamEconomy economy;
    private LuckPermsService luckPerms;
    private volatile boolean updatePrepared;
    private com.cloudxmc.cloudteam.service.CommandRateLimiter commandRateLimiter;
    private volatile com.cloudxmc.cloudteam.service.TeamLogCleanupService teamLogCleanupService;
    private com.cloudxmc.cloudteam.service.TeamUpdatePreparation updatePreparation;

    @Override
    public void onEnable() {
        SchedulerUtil.initialize(this);
        updatePreparation = new com.cloudxmc.cloudteam.service.TeamUpdatePreparation(this);
        // 在下载依赖和读取配置之前注册，先锁住旧类加载器遗留菜单。
        getServer().getPluginManager().registerEvents(new MenuListener(this), this);
        for (var player : getServer().getOnlinePlayers()) {
            SchedulerUtil.runAtEntity(player, () -> {
                if (player.isOnline() && com.cloudxmc.cloudteam.gui.TeamMenuIdentity.isTeamMenu(
                        player.getOpenInventory().getTopInventory())) player.closeInventory();
            });
        }
        sidebarDependencies = new SidebarDependencyService(this);
        sidebarDependencies.prepare();
        settings = new CloudTeamConfig(this);
        settings.load();
        warnCrossServerConfiguration();
        messages = new MessageService(this);
        messages.load();
        creationSettings = new CreationSettings(this);
        creationSettings.load();
        nameRules = new TeamNameRules(this);
        nameRules.load();
        teamChatFormatter = new TeamChatFormatter(
                messages,
                new TeamNameValidator(nameRules));
        economy = settings.economyEnabled() ? VaultEconomy.hook()
                : new VaultEconomy.UnavailableEconomy();
        luckPerms = new LuckPermsService(settings.checkin());
        menuConfig = new MenuConfigService(this);
        menuConfig.load();

        commandRateLimiter = new com.cloudxmc.cloudteam.service.CommandRateLimiter(
                com.cloudxmc.cloudteam.config.CommandLimitSettings.load(this));
        registerCommand();
        getServer().getPluginManager().registerEvents(new com.cloudxmc.cloudteam.listener.CommandLimitListener(this), this);
        getServer().getPluginManager().registerEvents(new MenuChatListener(this), this);
        getServer().getPluginManager().registerEvents(new TeamHealthListener(this), this);
        getServer().getPluginManager().registerEvents(new ProfessionEventListener(this), this);
        getServer().getPluginManager().registerEvents(new TeamChatListener(this), this);
        getServer().getPluginManager().registerEvents(new TeamCombatListener(this), this);
        getServer().getPluginManager().registerEvents(new TeamTaskListener(this), this);
        cookeryListener = CookeryIntegration.registerIfAvailable(this);
        initializeStorage();

        getLogger().info("CloudTeam 已启用，Folia=" + SchedulerUtil.isFolia()
                + "，经济=" + economy.providerName());
    }

    @Override
    public void onDisable() {
        if (professionChangeService != null) professionChangeService.stop();
        if (commandRateLimiter != null) commandRateLimiter.close();
        if (teamLogCleanupService != null) teamLogCleanupService.close();
        if (teamHealthService != null) teamHealthService.stop();
        if (professionProgressionService != null) professionProgressionService.stop();
        if (placeholderCacheService != null) placeholderCacheService.stop();
        if (teamPresenceService != null) teamPresenceService.stop();
        if (antiFarmService != null) antiFarmService.clear();
        if (teamChatService != null) teamChatService.close();
        if (menuService != null) menuService.stop();
        if (teamHologramService != null) teamHologramService.stop();
        if (memberProgressionService != null) memberProgressionService.stop();
        if (teamSyncService != null) teamSyncService.stop();
        if (teamTaskService != null) teamTaskService.stop();
        if (sidebarDependencies != null) sidebarDependencies.close();
        if (database != null) database.close();
    }

    public void reloadAll() {
        if (updatePrepared) return;
        if (commandRateLimiter != null) commandRateLimiter.configure(
                com.cloudxmc.cloudteam.config.CommandLimitSettings.load(this));
        settings.load();
        warnCrossServerConfiguration();
        messages.load();
        creationSettings.load();
        nameRules.load();
        teamChatFormatter = new TeamChatFormatter(
                messages,
                new TeamNameValidator(nameRules));
        menuConfig.load();
        economy = settings.economyEnabled() ? VaultEconomy.hook()
                : new VaultEconomy.UnavailableEconomy();
        luckPerms = new LuckPermsService(settings.checkin());
        if (database != null && database.ready()) {
            rebuildServices();
        }
        // 存储类型、MySQL 连接与数据库表结构变更需要重启服务器生效。
    }

    private void warnCrossServerConfiguration() {
        if (!settings.sync().enabled()) return;
        if (settings.storage().type() == StorageSettings.Type.SQLITE) {
            getLogger().warning("跨服同步已开启，但当前使用 SQLite；"
                    + "群组服必须切换为所有子服共享的 MySQL，否则无法互相读取事件。");
        }
        String serverId = settings.serverId();
        if ("server".equalsIgnoreCase(serverId)
                || !serverId.matches("[A-Za-z0-9_-]{1,64}")) {
            getLogger().warning("跨服同步的 server-id 仍为默认值或格式不安全："
                    + serverId + "；每个子服必须配置不同且唯一的 ID。");
        }
    }

    public TeamService teamService() {
        return teamService;
    }

    public com.cloudxmc.cloudteam.service.TeamAdminService teamAdminService() { return teamAdminService; }
    public boolean updatePrepared() { return updatePrepared; }
    public void prepareUpdate() { updatePrepared = true; }
    public com.cloudxmc.cloudteam.service.TeamUpdatePreparation updatePreparation() { return updatePreparation; }

    public MenuService menuService() {
        return menuService;
    }

    public MenuConfigService menuConfig() {
        return menuConfig;
    }

    public MessageService messages() {
        return messages;
    }

    public TeamHealthService teamHealthService() {
        return teamHealthService;
    }

    public ProfessionProgressionService professionProgressionService() {
        return professionProgressionService;
    }

    public AntiFarmService antiFarmService() {
        return antiFarmService;
    }

    public TeamPresenceService teamPresenceService() {
        return teamPresenceService;
    }

    public PlaceholderCacheService placeholderCacheService() {
        return placeholderCacheService;
    }

    public CloudTeamConfig config() {
        return settings;
    }

    public TeamHologramService teamHologramService() {
        return teamHologramService;
    }

    public MemberProgressionService memberProgressionService() {
        return memberProgressionService;
    }

    public TeamSyncService teamSyncService() {
        return teamSyncService;
    }

    public TeamTaskService teamTaskService() {
        return teamTaskService;
    }

    public TeamBroadcastService teamBroadcastService() {
        return teamBroadcastService;
    }

    public TeamChatFormatter teamChatFormatter() {
        return teamChatFormatter;
    }

    private void registerCommand() {
        PluginCommand command = getCommand("cloudteam");
        if (command == null) {
            getLogger().severe("无法注册 /cloudteam 命令");
            return;
        }
        command.setExecutor(new TeamCommand(this));
        command.setTabCompleter(new TeamTabCompleter(this));
    }

    private void initializeStorage() {
        database = new DatabaseManager(this, settings);
        SchedulerUtil.runAsync(() -> {
            try {
                database.initialize();
                rebuildServices();
                getLogger().info("CloudTeam 数据服务已就绪");
            } catch (Throwable throwable) {
                getLogger().severe("数据库初始化失败：" + throwable.getMessage());
                throwable.printStackTrace();
            }
        });
    }

    private void rebuildServices() {
        if (professionChangeService != null) professionChangeService.stop();
        if (teamLogCleanupService != null) teamLogCleanupService.close();
        java.util.concurrent.CompletableFuture<Void> previousTasks = teamTaskService == null
                ? java.util.concurrent.CompletableFuture.completedFuture(null) : teamTaskService.stop();
        if (teamHealthService != null) teamHealthService.stop();
        if (professionProgressionService != null) professionProgressionService.stop();
        if (placeholderCacheService != null) placeholderCacheService.stop();
        if (teamPresenceService != null) teamPresenceService.stop();
        if (teamChatService != null) teamChatService.close();
        if (menuService != null) menuService.stop();
        if (teamHologramService != null) teamHologramService.stop();
        if (memberProgressionService != null) memberProgressionService.stop();
        if (teamSyncService != null) teamSyncService.stop();
        if (teamTaskService != null) teamTaskService.stop();
        professionTasks = com.cloudxmc.cloudteam.config.ProfessionTaskSettings.load(this);
        TeamRepository repository = new TeamRepository(database, settings.team());
        teamLogCleanupService = new com.cloudxmc.cloudteam.service.TeamLogCleanupService(this,
                new com.cloudxmc.cloudteam.storage.TeamLogCleanupRepository(database),
                com.cloudxmc.cloudteam.config.TeamLogSettings.load(this), settings.maintenanceServer());
        TeamNameValidator validator = new TeamNameValidator(nameRules);
        teamAdminService = new com.cloudxmc.cloudteam.service.TeamAdminService(repository,
                new com.cloudxmc.cloudteam.storage.TeamAdminRepository(database, repository, settings), validator);
        teamBroadcastService = new TeamBroadcastService(this, creationSettings);
        teamService = new TeamService(
                settings,
                creationSettings,
                validator,
                repository,
                economy,
                luckPerms,
                teamBroadcastService::announceLevelUp);
        professionChangeService = new com.cloudxmc.cloudteam.service.ProfessionChangeService(this,
                new com.cloudxmc.cloudteam.storage.ProfessionChangeRepository(database), economy,
                com.cloudxmc.cloudteam.config.ProfessionChangeSettings.load(this));
        teamHealthService = new TeamHealthService(this, teamService);
        teamPresenceService = new TeamPresenceService(teamService);
        teamChatService = new com.cloudxmc.cloudteam.service.TeamChatService(this,
                com.cloudxmc.cloudteam.config.TeamChatSettings.load(this));
        teamTaskService = new TeamTaskService(
                this,
                teamService,
                new TeamTaskRepository(database),
                sidebarDependencies.createSidebar());
        placeholderCacheService = new PlaceholderCacheService(
                settings, teamService, luckPerms);
        teamHologramService = new TeamHologramService(this, teamService);
        memberProgressionService = new MemberProgressionService(this, teamService);
        teamSyncService = new TeamSyncService(
                this,
                new TeamSyncRepository(database),
                teamPresenceService,
                teamHealthService,
                placeholderCacheService::refresh,
                teamChatFormatter);
        professionProgressionService = new ProfessionProgressionService(
                this, teamService, memberProgressionService);
        // 热重载保留本次运行的放置防刷记录，避免用 reload 绕过矿石/瓜果检查。
        if (antiFarmService == null) antiFarmService = new AntiFarmService();
        menuService = new MenuService(
                this,
                menuConfig,
                messages,
                teamService,
                economy,
                luckPerms,
                creationSettings,
                settings.checkin(),
                teamHealthService,
                teamPresenceService,
                placeholderCacheService,
                com.cloudxmc.cloudteam.config.MenuInteractionSettings.load(this));
        registerPlaceholderExpansion();
        teamHologramService.start();
        memberProgressionService.start();
        teamSyncService.start();
        teamLogCleanupService.start();
        var nextTasks = teamTaskService;
        previousTasks.whenComplete((ignored, error) -> {
            if (error != null) getLogger().warning("旧团队任务清理失败：" + error.getMessage());
            if (isEnabled() && !updatePrepared && teamTaskService == nextTasks) nextTasks.start();
        });
        // 重载时现有在线玩家不会重新触发 JoinEvent，需要补齐新服务的成员缓存。
        for (var player : getServer().getOnlinePlayers()) {
            SchedulerUtil.runAtEntity(player, () -> {
                if (!player.isOnline()) return;
                teamPresenceService.refresh(player.getUniqueId(), player.getName());
                teamHealthService.refresh(player.getUniqueId());
                professionProgressionService.refresh(player.getUniqueId(), player.getName());
                placeholderCacheService.refresh(player.getUniqueId(), player.getName());
            });
        }
    }

    private void registerPlaceholderExpansion() {
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) return;
        try {
            if (placeholderExpansion != null) placeholderExpansion.unregister();
            placeholderExpansion = new CloudTeamPlaceholderExpansion(this);
            placeholderExpansion.register();
        } catch (LinkageError | RuntimeException exception) {
            getLogger().warning("PlaceholderAPI 变量注册失败：" + exception.getMessage());
        }
    }

    public com.cloudxmc.cloudteam.config.ProfessionTaskSettings professionTasks() {
        return professionTasks;
    }

    public com.cloudxmc.cloudteam.service.TeamChatService teamChatService() { return teamChatService; }
    public com.cloudxmc.cloudteam.service.CommandRateLimiter commandRateLimiter() { return commandRateLimiter; }
    public com.cloudxmc.cloudteam.service.TeamLogCleanupService teamLogCleanupService() { return teamLogCleanupService; }
}
