package com.cloudxmc.cloudteam;

import com.cloudxmc.cloudteam.command.TeamCommand;
import com.cloudxmc.cloudteam.command.TeamTabCompleter;
import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.config.MessageService;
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
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.service.LuckPermsService;
import com.cloudxmc.cloudteam.service.TeamNameValidator;
import com.cloudxmc.cloudteam.service.TeamHealthService;
import com.cloudxmc.cloudteam.service.ProfessionProgressionService;
import com.cloudxmc.cloudteam.service.AntiFarmService;
import com.cloudxmc.cloudteam.service.TeamPresenceService;
import com.cloudxmc.cloudteam.service.TeamHologramService;
import com.cloudxmc.cloudteam.service.MemberProgressionService;
import com.cloudxmc.cloudteam.service.TeamService;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamRepository;
import com.cloudxmc.cloudteam.integration.PlaceholderCacheService;
import com.cloudxmc.cloudteam.integration.CloudTeamPlaceholderExpansion;
import com.cloudxmc.cloudteam.integration.CookeryIntegration;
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
    private MenuService menuService;
    private TeamHealthService teamHealthService;
    private ProfessionProgressionService professionProgressionService;
    private AntiFarmService antiFarmService;
    private TeamPresenceService teamPresenceService;
    private PlaceholderCacheService placeholderCacheService;
    private CloudTeamPlaceholderExpansion placeholderExpansion;
    private TeamHologramService teamHologramService;
    private MemberProgressionService memberProgressionService;
    private Listener cookeryListener;
    private TeamEconomy economy;
    private LuckPermsService luckPerms;

    @Override
    public void onEnable() {
        SchedulerUtil.initialize(this);
        settings = new CloudTeamConfig(this);
        settings.load();
        messages = new MessageService(this);
        messages.load();
        creationSettings = new CreationSettings(this);
        creationSettings.load();
        nameRules = new TeamNameRules(this);
        nameRules.load();
        economy = settings.economyEnabled() ? VaultEconomy.hook()
                : new VaultEconomy.UnavailableEconomy();
        luckPerms = new LuckPermsService(settings.checkin());
        menuConfig = new MenuConfigService(this);
        menuConfig.load();

        registerCommand();
        getServer().getPluginManager().registerEvents(new MenuListener(this), this);
        getServer().getPluginManager().registerEvents(new MenuChatListener(this), this);
        getServer().getPluginManager().registerEvents(new TeamHealthListener(this), this);
        getServer().getPluginManager().registerEvents(new ProfessionEventListener(this), this);
        getServer().getPluginManager().registerEvents(new TeamChatListener(this), this);
        getServer().getPluginManager().registerEvents(new TeamCombatListener(this), this);
        cookeryListener = CookeryIntegration.registerIfAvailable(this);
        initializeStorage();

        getLogger().info("CloudTeam 已启用，Folia=" + SchedulerUtil.isFolia()
                + "，经济=" + economy.providerName());
    }

    @Override
    public void onDisable() {
        if (teamHologramService != null) teamHologramService.stop();
        if (memberProgressionService != null) memberProgressionService.stop();
        if (database != null) database.close();
    }

    public void reloadAll() {
        settings.load();
        messages.load();
        creationSettings.load();
        nameRules.load();
        menuConfig.load();
        economy = settings.economyEnabled() ? VaultEconomy.hook()
                : new VaultEconomy.UnavailableEconomy();
        luckPerms = new LuckPermsService(settings.checkin());
        if (database != null && database.ready()) {
            rebuildServices();
        }
        // 存储类型、MySQL 连接与数据库表结构变更需要重启服务器生效。
    }

    public TeamService teamService() {
        return teamService;
    }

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

    private void registerCommand() {
        PluginCommand command = getCommand("cloudteam");
        if (command == null) {
            getLogger().severe("无法注册 /cloudteam 命令");
            return;
        }
        command.setExecutor(new TeamCommand(this));
        command.setTabCompleter(new TeamTabCompleter());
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
        if (teamHologramService != null) teamHologramService.stop();
        if (memberProgressionService != null) memberProgressionService.stop();
        TeamRepository repository = new TeamRepository(database, settings.team());
        TeamNameValidator validator = new TeamNameValidator(nameRules);
        teamService = new TeamService(
                settings,
                creationSettings,
                validator,
                repository,
                economy,
                luckPerms);
        teamHealthService = new TeamHealthService(this, teamService);
        teamPresenceService = new TeamPresenceService(teamService);
        placeholderCacheService = new PlaceholderCacheService(
                settings, teamService, luckPerms);
        teamHologramService = new TeamHologramService(this, teamService);
        memberProgressionService = new MemberProgressionService(this, teamService);
        professionProgressionService = new ProfessionProgressionService(
                this, teamService, memberProgressionService);
        antiFarmService = new AntiFarmService();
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
                placeholderCacheService);
        registerPlaceholderExpansion();
        teamHologramService.start();
        memberProgressionService.start();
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
}
