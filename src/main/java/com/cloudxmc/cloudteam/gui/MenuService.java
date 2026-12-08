package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CheckinSettings;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.config.MessageService;
import com.cloudxmc.cloudteam.economy.TeamEconomy;
import com.cloudxmc.cloudteam.model.CheckinResult;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamApplication;
import com.cloudxmc.cloudteam.model.TeamInvitation;
import com.cloudxmc.cloudteam.model.TeamLogEntry;
import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamOperationResult;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamBrowseFilter;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import com.cloudxmc.cloudteam.util.DurationText;
import com.cloudxmc.cloudteam.service.LuckPermsService;
import com.cloudxmc.cloudteam.service.PlayerSnapshot;
import com.cloudxmc.cloudteam.service.TeamService;
import com.cloudxmc.cloudteam.service.TeamNameValidator;
import com.cloudxmc.cloudteam.service.TeamHealthService;
import com.cloudxmc.cloudteam.service.TeamPresenceService;
import com.cloudxmc.cloudteam.integration.PlaceholderCacheService;
import com.cloudxmc.cloudteam.service.TeamViewData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;
import org.bukkit.event.inventory.ClickType;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MenuService {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final DateTimeFormatter TIME_ONLY =
            DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern TEXTURE_URL = Pattern.compile(
            "\"url\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern TEXTURE_HASH = Pattern.compile("[0-9a-fA-F]{64}");
    private static final String FALLBACK_HEAD_BASE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5l"
                    + "Y3JhZnQubmV0L3RleHR1cmUvNjllYTFkODYyNDdmNGFmMzUxZWQxODY2YmNhNmEz"
                    + "MDQwYTA2YzY4MTc3Yzc4ZTQyMzE2YTEwOThlNjBmYjdkMyJ9fX0=";
    private static final Set<String> LEADER_ONLY_PAGES = Set.of(
            "management", "applications", "notice", "logs", "settings",
            "logo", "member-manage", "invite-player", "team-tier");
    private static final Set<String> TEAM_REQUIRED_PAGES = Set.of(
            "team-main", "team-details", "team-level", "team-checkin", "team-tasks", "members",
            "team-task-hub", "team-competition",
            "management", "applications", "notice", "logs", "settings", "logo",
            "member-manage", "invite-player", "team-tier");
    private static final Set<String> LEADER_ONLY_ACTIONS = Set.of(
            "OPEN_TEAM_MANAGEMENT", "OPEN_MEMBER_MANAGE", "OPEN_INVITE_PLAYER",
            "OPEN_APPLICATIONS", "OPEN_NOTICE", "OPEN_TEAM_LOGS",
            "OPEN_SETTINGS", "OPEN_LOGO",
            "INPUT_TEAM_NOTICE", "INPUT_TEAM_DESCRIPTION", "INVITE_PLAYER",
            "ACCEPT_APPLICATION", "DECLINE_APPLICATION", "REQUEST_TRANSFER",
            "REQUEST_KICK", "REQUEST_DISBAND",
            "TOGGLE_FRIENDLY_FIRE", "TOGGLE_JOIN_MODE", "TOGGLE_TEAM_CHAT",
            "TOGGLE_RECRUITING", "UPGRADE_TEAM_TIER",
            "PREVIEW_HELD_LOGO", "CONFIRM_LOGO");

    private final CloudTeamPlugin plugin;
    private final MenuConfigService menuConfig;
    private final MenuPlaceholderService placeholders;
    private final MessageService messages;
    private final TeamLogFormatter logFormatter;
    private final TeamService teamService;
    private final TeamEconomy economy;
    private final LuckPermsService luckPerms;
    private final CreationSettings creationSettings;
    private final CheckinSettings checkinSettings;
    private final TeamHealthService teamHealthService;
    private final TeamPresenceService teamPresenceService;
    private final PlaceholderCacheService placeholderCacheService;
    private final com.cloudxmc.cloudteam.config.MenuInteractionSettings interactionSettings;
    private final ConcurrentHashMap<UUID, PlayerMenuState> states = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong teamDataRevision = new java.util.concurrent.atomic.AtomicLong();
    private volatile boolean stopped;

    /** SQL 提交后通知；不从通知线程读背包，且不保存已删除团队的无界集合。 */
    public void teamRemoved(UUID teamId) {
        if (stopped || !plugin.isEnabled()) return;
        teamDataRevision.incrementAndGet();
        for (Player online : Bukkit.getOnlinePlayers()) {
            SchedulerUtil.runAtEntity(online, () -> {
                if (stopped || !online.isOnline()) return;
                if (!(online.getOpenInventory().getTopInventory().getHolder() instanceof CloudTeamMenuHolder holder)
                        || !currentMenu(online.getUniqueId(), holder)) return;
                PlayerMenuState state = states.get(online.getUniqueId());
                if ("main".equals(holder.pageKey()) || "invitations".equals(holder.pageKey())) {
                    open(online, holder.pageKey(), holder.parentPage(), Map.of());
                } else if ((holder.context().team() != null && holder.context().team().id().equals(teamId))
                        || teamId.equals(state.pendingJoinTeamId())) {
                    state.clearCreation();
                    open(online, "main", null, Map.of());
                }
            });
        }
    }

    public void stop() {
        stopped = true;
        TeamLogoRenderer.clearCache();
        if (plugin.isEnabled()) states.forEach((uuid, state) -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) SchedulerUtil.runAtEntity(player, () -> {
                if (player.getOpenInventory().getTopInventory().getHolder() instanceof CloudTeamMenuHolder holder
                        && holder.ownerState() == state) player.closeInventory();
            });
        });
        states.keySet().forEach(this::clearState);
    }

    public PlayerMenuState inputState(UUID uuid) { return states.get(uuid); }

    public boolean currentInput(UUID uuid, PlayerMenuState state, long sequence) {
        return !stopped && states.get(uuid) == state && state.inputSequence() == sequence;
    }

    public boolean currentMenu(UUID uuid, CloudTeamMenuHolder holder) {
        PlayerMenuState state = states.get(uuid);
        return !stopped && state != null && holder.ownerState() == state
                && state.requests().accepts(holder.requestTicket());
    }

    public void menuClosed(UUID uuid, CloudTeamMenuHolder holder) {
        PlayerMenuState state = states.get(uuid);
        if (state == null || holder.ownerState() != state) return;
        state.requests().closed();
        // ESC/关闭按钮会触发 InventoryCloseEvent；延迟检查当前界面，避免在菜单切页时误清理筛选。
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            SchedulerUtil.runAtEntity(player, () -> {
                if (player.isOnline() && !TeamMenuIdentity.isTeamMenu(
                        player.getOpenInventory().getTopInventory())) {
                    resetTeamBrowseFilter(uuid);
                }
            });
        }
    }

    public MenuService(
            CloudTeamPlugin plugin, MenuConfigService menuConfig, MessageService messages,
            TeamService teamService, TeamEconomy economy, LuckPermsService luckPerms,
            CreationSettings creationSettings, CheckinSettings checkinSettings,
            TeamHealthService teamHealthService, TeamPresenceService teamPresenceService,
            PlaceholderCacheService placeholderCacheService
    ) {
        this(plugin, menuConfig, messages, teamService, economy, luckPerms, creationSettings,
                checkinSettings, teamHealthService, teamPresenceService, placeholderCacheService,
                new com.cloudxmc.cloudteam.config.MenuInteractionSettings(60, Set.of("t", "取消", "cancel")));
    }

    public MenuService(
            CloudTeamPlugin plugin,
            MenuConfigService menuConfig,
            MessageService messages,
            TeamService teamService,
            TeamEconomy economy,
            LuckPermsService luckPerms,
            CreationSettings creationSettings,
            CheckinSettings checkinSettings,
            TeamHealthService teamHealthService,
            TeamPresenceService teamPresenceService,
            PlaceholderCacheService placeholderCacheService,
            com.cloudxmc.cloudteam.config.MenuInteractionSettings interactionSettings
    ) {
        this.plugin = plugin;
        this.menuConfig = menuConfig;
        this.messages = messages;
        this.logFormatter = new TeamLogFormatter(messages::plain);
        this.teamService = teamService;
        this.economy = economy;
        this.luckPerms = luckPerms;
        this.creationSettings = creationSettings;
        this.checkinSettings = checkinSettings;
        this.teamHealthService = teamHealthService;
        this.teamPresenceService = teamPresenceService;
        this.placeholderCacheService = placeholderCacheService;
        this.interactionSettings = interactionSettings;
        this.placeholders = new MenuPlaceholderService(
                creationSettings,
                checkinSettings,
                teamService,
                plugin.config().professions(),
                menuConfig.progressSettings());
    }

    public PlayerMenuState state(UUID playerUuid) {
        if (stopped) return new PlayerMenuState();
        return states.computeIfAbsent(playerUuid, ignored -> new PlayerMenuState());
    }

    /** Reset the team browser filter after a player leaves or loses a team. */
    public void resetTeamBrowseFilter(UUID playerUuid) {
        if (playerUuid != null && !stopped) state(playerUuid).resetTeamBrowseFilter();
    }

    public void clearState(UUID playerUuid) {
        PlayerMenuState removed = states.remove(playerUuid);
        if (removed != null) {
            removed.requests().invalidate();
            removed.clearInput();
        }
    }

    public boolean isCapturingInput(UUID playerUuid) {
        PlayerMenuState existing = states.get(playerUuid);
        return existing != null
                && existing.inputMode() != PlayerMenuState.InputMode.NONE;
    }

    public void open(Player player, String pageKey) {
        open(player, pageKey, null, Map.of());
    }

    public void open(Player player, String pageKey, String parentPage, Map<String, String> extra) {
        if (stopped || !player.isOnline()) return;
        if (plugin.competitionService() != null && plugin.competitionService().restricted(player.getUniqueId())) return;
        if (plugin.updatePrepared()) {
            messages.send(player, "admin.update-prepared", Map.of());
            return;
        }
        if (!PermissionUtil.canUse(player)) {
            messages.send(player, "general.no-permission", Map.of());
            return;
        }
        UUID playerUuid = player.getUniqueId();
        String playerName = player.getName();
        PlayerMenuState menuState = state(playerUuid);
        if ("main".equals(pageKey)) {
            menuState.normalizeTeamBrowseFilter(creationSettings.tiers().keySet());
        }
        menuState.clearInput();
        long requestTicket = menuState.requests().begin();
        long dataRevision = teamDataRevision.get();
        Map<String, String> effectiveExtra = new HashMap<>(extra);
        effectiveExtra.putIfAbsent("page", String.valueOf(menuState.page(pageKey)));
        effectiveExtra.putIfAbsent(
                "team_filter", menuState.teamBrowseFilter().id());
        menuState.navigation().remember(pageKey, parentPage, effectiveExtra);
        var viewLoad = teamService.loadViewData(playerUuid, playerName, pageKey, effectiveExtra,
                menuConfig.pageSize(pageKey));
        // 主页签到入口与签到页都查当天真实记录，不能沿用导航里过时的状态。
        if ("team-checkin".equals(pageKey) || "team-main".equals(pageKey)) {
            viewLoad = viewLoad.thenCompose(view -> teamService.checkedInToday(playerUuid)
                    .thenApply(checked -> {
                        effectiveExtra.put("checkin_status", messages.plain(checked
                                ? "menu.checkin-status-done" : "menu.checkin-status-ready", Map.of()));
                        return view;
                    }));
        }
        if ("team-tasks".equals(pageKey) && plugin.teamTaskService() != null) {
            viewLoad = viewLoad.thenCompose(view -> plugin.teamTaskService().dailyStatus(playerUuid)
                    .thenApply(daily -> {
                        for (int tier = 1; tier <= 3; tier++) effectiveExtra.put(
                                "task_daily_" + tier, String.valueOf(daily.completedTiers().contains(tier)));
                        effectiveExtra.put("task_next_reset", DATE_TIME.format(
                                Instant.ofEpochMilli(daily.nextReset()).atZone(DISPLAY_ZONE)));
                        return view;
                    }));
        }
        var onlinePlayers = "invite-player".equals(pageKey) ? OnlineMenuPlayer.capture()
                : CompletableFuture.completedFuture(List.<OnlineMenuPlayer>of());
        viewLoad.thenCombine(onlinePlayers, LoadedMenu::new).whenComplete((loaded, throwable) -> {
            if (!validRequest(playerUuid, menuState, requestTicket)) return;
            if (throwable != null) {
                SchedulerUtil.runAtEntity(player,
                        () -> {
                            if (validRequest(playerUuid, menuState, requestTicket)
                                    && player.isOnline()) {
                                messages.send(player, "general.database-error", Map.of());
                            }
                        });
                return;
            }
            TeamViewData viewData = loaded.view();
            if (!validRequest(playerUuid, menuState, requestTicket)) return;
            if ("team-view".equals(pageKey) && viewData.snapshot().team() == null) {
                SchedulerUtil.runAtEntity(player, () -> {
                    if (!player.isOnline() || !validRequest(playerUuid, menuState, requestTicket)) return;
                    messages.send(player, "team.not-found", Map.of());
                    open(player, "main", null, Map.of());
                });
                return;
            }
            if (TEAM_REQUIRED_PAGES.contains(pageKey) && viewData.snapshot().team() == null) {
                SchedulerUtil.runAtEntity(player, () -> {
                    if (!player.isOnline() || !validRequest(playerUuid, menuState, requestTicket)) return;
                    messages.send(player, "general.not-team-member", Map.of());
                    open(player, "main", null, Map.of());
                });
                return;
            }
            if (requiresLeader(pageKey, effectiveExtra)
                    && !isLeader(viewData, playerUuid)) {
                SchedulerUtil.runAtEntity(player, () -> {
                    Player online = Bukkit.getPlayer(playerUuid);
                    if (online != player || !player.isOnline()
                            || !validRequest(playerUuid, menuState, requestTicket)) return;
                    messages.send(online, "team.leader-only", Map.of());
                    playOutcomeSound(online, false);
                    open(online, "team-main", "main", Map.of());
                });
                return;
            }
            String group = luckPerms.primaryGroup(playerUuid);
            SchedulerUtil.runAtEntity(player, () -> {
                if (!player.isOnline() || !validRequest(playerUuid, menuState, requestTicket)) return;
                // 解散通知到达后，绝不把之前已读出的团队快照重新放回界面。
                if (teamDataRevision.get() != dataRevision) {
                    open(player, pageKey, parentPage, effectiveExtra);
                    return;
                }
                menuState.page(pageKey, viewData.page());
                if (!"team-view".equals(pageKey)) {
                int currentMemberLevel = viewData.members().stream()
                        .filter(member -> member.playerUuid().equals(playerUuid))
                        .findFirst()
                        .map(TeamMember::memberLevel)
                        .orElse(-1);
                placeholderCacheService.update(
                        playerUuid, playerName, viewData.snapshot(), group,
                        currentMemberLevel);
                }
                Player online = Bukkit.getPlayer(playerUuid);
                if (online != player || !player.isOnline()
                        || !validRequest(playerUuid, menuState, requestTicket)) return;
                double balance = economy.available()
                        ? economy.balance(Bukkit.getOfflinePlayer(playerUuid))
                        : 0.0D;
                render(online, pageKey, parentPage, viewData,
                        Math.max(0.0D, balance), group, effectiveExtra, loaded.onlinePlayers());
            });
        });
    }

    private boolean validRequest(UUID uuid, PlayerMenuState state, long ticket) {
        return !stopped && states.get(uuid) == state && state.requests().accepts(ticket);
    }

    private record LoadedMenu(TeamViewData view, List<OnlineMenuPlayer> onlinePlayers) { }

    /** SQL 完成后回玩家 Entity；旧服务、退出或重连后的旧会话不得再执行回调。 */
    private void completeOperation(Player player, MenuOperationGuard operation, Runnable completion) {
        if (stopped || !plugin.isEnabled()) return;
        SchedulerUtil.runAtEntity(player, () -> {
            if (stopped || !plugin.isEnabled() || !player.isOnline()
                    || !operation.sameSession(states.get(player.getUniqueId()))) return;
            completion.run();
        });
    }

    private void reopen(Player player, MenuOperationGuard operation, String page, String parent,
                        Map<String, String> extra) {
        if (operation.currentPage()) open(player, page, parent, extra);
    }

    public void openConfirm(Player player, String parentPage, String title, String description,
                            String warning) {
        open(player, "confirm", parentPage, Map.of(
                "confirm_title", title,
                "confirm_description", description,
                "confirm_warning", warning));
    }

    public void handleAction(Player player, CloudTeamMenuHolder holder, String action) {
        if (!currentMenu(player.getUniqueId(), holder)) return;
        if (action == null || action.isBlank() || "NONE".equalsIgnoreCase(action)) return;
        if (!PermissionUtil.canUse(player)) {
            clearState(player.getUniqueId());
            player.closeInventory();
            messages.send(player, "general.no-permission", Map.of());
            return;
        }
        String actionName = action;
        String argument = "";
        int separator = action.indexOf(':');
        if (separator >= 0) {
            actionName = action.substring(0, separator);
            argument = action.substring(separator + 1);
        }
        if (leaderOnlyAction(actionName, holder.pageKey())
                && !isLeader(holder.context())) {
            messages.send(player, "team.leader-only", Map.of());
            playOutcomeSound(player, false);
            return;
        }
        switch (actionName) {
            case "CLOSE" -> player.closeInventory();
            case "PLAYER_COMMAND" -> {
                String configuredCommand = argument.strip();
                if (configuredCommand.startsWith("/")) configuredCommand = configuredCommand.substring(1);
                if (configuredCommand.isBlank()) return;
                // 点击事件已由 MenuListener 延至玩家 Entity；直接执行，由外部插件决定菜单切换。
                if (!player.performCommand(configuredCommand)) {
                    messages.send(player, "menu.external-command-unavailable", Map.of());
                }
            }
            case "BACK" -> {
                if ("profession-select".equals(holder.pageKey())) {
                    state(player.getUniqueId()).clearPendingJoin();
                    state(player.getUniqueId()).changingProfession(false);
                }
                if ("logo".equals(holder.pageKey())) {
                    state(player.getUniqueId()).clearLogoPreview();
                }
                if ("confirm".equals(holder.pageKey())) {
                    state(player.getUniqueId()).clearCreation();
                }
                MenuNavigation.View previous = state(player.getUniqueId())
                        .navigation().back(holder.pageKey(), holder.parentPage());
                if (previous == null) player.closeInventory();
                else open(player, previous.page(), previous.parent(), previous.extra());
            }
            case "PREVIOUS_PAGE" -> changePage(player, holder, -1);
            case "NEXT_PAGE" -> changePage(player, holder, 1);
            case "CYCLE_TEAM_FILTER" -> {
                state(player.getUniqueId()).cycleTeamBrowseFilter(creationSettings.tiers().keySet());
                open(player, "main", null, Map.of());
            }
            case "CANCEL_PENDING_ACTION" -> {
                state(player.getUniqueId()).clearCreation();
                open(player, "main", null, Map.of());
            }
            case "OPEN_MY_TEAM_OR_CREATE" -> {
                if (holder.context().team() != null) {
                    open(player, "team-main", "main", Map.of());
                } else {
                    beginTeamCreationInput(player);
                }
            }
            case "OPEN_CREATE" -> open(player, "create", holder.pageKey(), Map.of());
            case "OPEN_TEAM_VIEW" -> open(player, "team-view", holder.pageKey(),
                    uuidExtra("team_id", argument));
            case "OPEN_INVITATIONS" -> open(player, "invitations", holder.pageKey(), Map.of());
            case "OPEN_PROFESSIONS" -> open(player, "professions", holder.pageKey(), Map.of());
            case "OPEN_PROFESSION_DETAIL" -> open(
                    player,
                    "profession-detail",
                    holder.pageKey(),
                    Map.of("profession", argument));
            case "OPEN_MEMBERS" -> open(player, "members", holder.pageKey(), Map.of());
            case "OPEN_MEMBER_MANAGE" -> open(player, "member-manage", holder.pageKey(),
                    uuidExtra("target_uuid", argument));
            case "OPEN_INVITE_PLAYER" -> open(player, "invite-player", holder.pageKey(), Map.of());
            case "INVITE_PLAYER" -> invitePlayer(player, holder, argument);
            case "OPEN_APPLICATIONS" -> open(player, "applications", holder.pageKey(), Map.of());
            case "OPEN_NOTICE" -> open(player, "notice", holder.pageKey(), Map.of());
            case "OPEN_TEAM_LOGS" -> open(player, "logs", holder.pageKey(), Map.of());
            case "OPEN_TEAM_LEVEL" -> open(player, "team-level", holder.pageKey(), Map.of());
            case "OPEN_TEAM_TIER" -> open(player, "team-tier", holder.pageKey(), Map.of());
            case "OPEN_TEAM_DETAILS" -> open(player, "team-details", holder.pageKey(), Map.of());
            case "OPEN_TEAM_MANAGEMENT" -> open(player, "management", holder.pageKey(), Map.of());
            case "OPEN_TEAM_CHECKIN" -> open(player, "team-checkin", holder.pageKey(), Map.of());
            case "OPEN_TEAM_TASKS" -> open(player, "team-task-hub", holder.pageKey(), Map.of());
            case "OPEN_DAILY_TASKS" -> open(player, "team-tasks", "team-task-hub", Map.of());
            case "OPEN_TEAM_COMPETITION" -> open(player, "team-competition", "team-task-hub", Map.of());
            case "JOIN_TEAM_COMPETITION" -> {
                if (plugin.competitionService() != null) {
                    player.closeInventory();
                    plugin.competitionService().join(player);
                } else messages.send(player, "competition.unavailable", Map.of());
            }
            case "OPEN_SETTINGS" -> open(player, "settings", holder.pageKey(), Map.of());
            case "OPEN_LOGO" -> open(player, "logo", holder.pageKey(), Map.of());
            case "OPEN_HELP" -> open(player, "help", holder.pageKey(), Map.of());
            case "SELECT_PROFESSION" -> selectProfession(player, argument, holder.pageKey());
            case "OPEN_PROFESSION_CHANGE" -> {
                if (holder.context().team() == null) {
                    messages.send(player, "general.not-team-member", Map.of());
                    return;
                }
                var state = state(player.getUniqueId());
                state.clearCreation();
                state.pendingProfession(null);
                state.changingProfession(true);
                open(player, "profession-select", holder.pageKey(), Map.of());
            }
            case "CONFIRM_PROFESSION" -> confirmProfession(player, holder);
            case "SELECT_TEAM_CAPACITY" -> selectCapacity(player, argument, holder.pageKey());
            case "REQUEST_JOIN_TEAM" -> requestJoin(player, holder);
            case "INPUT_TEAM_NAME" -> beginTeamNameInput(player, holder);
            case "INPUT_TEAM_NOTICE" -> beginTextInput(
                    player, holder, PlayerMenuState.InputMode.TEAM_NOTICE);
            case "INPUT_TEAM_DESCRIPTION" -> beginTextInput(
                    player, holder, PlayerMenuState.InputMode.TEAM_DESCRIPTION);
            case "CONFIRM_PENDING_ACTION" -> confirmPendingAction(player, holder);
            case "TEAM_CHECKIN" -> checkIn(player, holder);
            case "ACCEPT_TEAM_TASK" -> acceptTeamTask(player, argument);
            case "REQUEST_ABANDON_TASK" -> requestTaskAbandon(player);
            case "ACCEPT_INVITATION" -> handleInvitationClick(
                    player, holder, argument, true);
            case "DECLINE_INVITATION" -> handleInvitationClick(
                    player, holder, argument, false);
            case "ACCEPT_APPLICATION" -> resolveApplication(player, argument, true);
            case "DECLINE_APPLICATION" -> resolveApplication(player, argument, false);
            case "REQUEST_TRANSFER" -> requestTargetAction(
                    player, holder, PlayerMenuState.PendingAction.TRANSFER);
            case "REQUEST_KICK" -> requestTargetAction(
                    player, holder, PlayerMenuState.PendingAction.KICK);
            case "REQUEST_LEAVE" -> requestTeamAction(
                    player, holder, PlayerMenuState.PendingAction.LEAVE);
            case "REQUEST_DISBAND" -> requestTeamAction(
                    player, holder, PlayerMenuState.PendingAction.DISBAND);
            case "TOGGLE_FRIENDLY_FIRE" -> toggleSetting(
                    player, holder, SettingToggle.FRIENDLY_FIRE);
            case "TOGGLE_JOIN_MODE" -> toggleSetting(
                    player, holder, SettingToggle.JOIN_MODE);
            case "TOGGLE_TEAM_CHAT" -> toggleSetting(
                    player, holder, SettingToggle.TEAM_CHAT);
            case "TOGGLE_RECRUITING" -> toggleRecruiting(player, holder);
            case "UPGRADE_TEAM_TIER" -> upgradeTeamTier(player, holder, argument);
            case "PREVIEW_HELD_LOGO" -> previewHeldLogo(player, holder);
            case "CONFIRM_LOGO" -> confirmLogo(player, holder);
            default -> messages.send(player, "menu.unsupported-action", Map.of(
                    "action", escape(action)));
        }
    }

    public void submitChatInput(Player player, String input) {
        if (!PermissionUtil.canUse(player)) {
            clearState(player.getUniqueId());
            messages.send(player, "general.no-permission", Map.of());
            return;
        }
        PlayerMenuState state = state(player.getUniqueId());
        switch (state.inputMode()) {
            case TEAM_NAME -> submitTeamCreationName(player, input, state);
            case TEAM_NOTICE -> submitTextUpdate(
                    player, input, state, TextInputType.NOTICE);
            case TEAM_DESCRIPTION -> submitTextUpdate(
                    player, input, state, TextInputType.DESCRIPTION);
            case TEAM_RENAME -> submitTextUpdate(
                    player, input, state, TextInputType.RENAME);
            case NONE -> {
            }
        }
    }

    public void inputTimedOut(Player player, PlayerMenuState expected, long sequence) {
        if (!player.isOnline() || !currentInput(player.getUniqueId(), expected, sequence)
                || expected.inputMode() == PlayerMenuState.InputMode.NONE
                ) return;
        PlayerMenuState.InputMode mode = expected.inputMode();
        String page = expected.inputReturnPage();
        String parent = expected.inputReturnParent();
        Map<String, String> extra = expected.inputReturnExtra();
        expected.clearInput();
        if (mode == PlayerMenuState.InputMode.TEAM_NAME) expected.clearCreation();
        messages.send(player, "menu.input-timeout", Map.of());
        open(player, page == null ? "main" : page, parent, extra);
    }

    private void submitTeamCreationName(
            Player player,
            String input,
            PlayerMenuState state
    ) {
        state.clearInput();
        if (interactionSettings.cancels(input)) {
            messages.send(player, "create.name-cancelled", Map.of());
            state.clearCreation();
            open(player, "main", null, Map.of());
            return;
        }
        var validation = teamService.validateName(input);
        if (!validation.valid()) {
            sendNameFailure(player, validation);
            beginTeamCreationInput(player);
            return;
        }
        state.pendingTeamName(validation.displayName());
        state.pendingCapacity(0);
        state.pendingProfession(null);
        state.pendingAction(PlayerMenuState.PendingAction.NONE);
        open(player, "profession-select", "main", Map.of());
    }

    private void submitTextUpdate(
            Player player,
            String input,
            PlayerMenuState state,
            TextInputType type
    ) {
        state.clearInput();
        if (interactionSettings.cancels(input)) {
            messages.send(player, "menu.input-cancelled", Map.of());
            open(player, type == TextInputType.NOTICE ? "notice" : "settings",
                    "management", Map.of());
            return;
        }
        String trimmed = input == null ? "" : input.trim();
        int max = type == TextInputType.NOTICE ? 64
                : type == TextInputType.DESCRIPTION
                        ? creationSettings.descriptionMaxLength() : Integer.MAX_VALUE;
        if (trimmed.codePointCount(0, trimmed.length()) > max) {
            messages.send(player, type == TextInputType.NOTICE
                    ? "team.notice-too-long" : "team.description-too-long",
                    type == TextInputType.NOTICE ? Map.of()
                            : Map.of("max", String.valueOf(max)));
            open(player, type == TextInputType.NOTICE ? "notice" : "settings",
                    "management", Map.of());
            return;
        }
        String escaped = escape(trimmed);
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.findTeam(player.getUniqueId())
                .thenCompose(optional -> {
                    if (optional.isEmpty()) {
                        return CompletableFuture.completedFuture(
                                com.cloudxmc.cloudteam.model.TeamActionResult.failure(
                                        com.cloudxmc.cloudteam.model.TeamActionResult.Status.NOT_IN_TEAM));
                    }
                    TeamRecord team = optional.get();
                    return switch (type) {
                        case NOTICE -> teamService.updateNotice(
                                team.id(), player.getUniqueId(), escaped);
                        case DESCRIPTION -> teamService.updateDescription(
                                team.id(), player.getUniqueId(), escaped);
                        case RENAME -> teamService.updateName(
                                team.id(), player.getUniqueId(), trimmed);
                    };
                })
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                    } else if (result.success()) {
                        messages.send(player, switch (type) {
                            case NOTICE -> "team.notice-updated";
                            case DESCRIPTION -> "team.description-updated";
                            case RENAME -> "team.name-updated";
                        }, Map.of("team", escaped));
                        if (result.teamId() != null) {
                            publishTeamSync(result.teamId(), "TEAM_UPDATE");
                        }
                    } else {
                        sendTeamActionFailure(player, result);
                    }
                    reopen(player, operation, type == TextInputType.NOTICE ? "notice" : "settings",
                            "management", Map.of());
                }));
    }

    private void render(Player player, String pageKey, String parentPage, TeamViewData viewData,
                        double balance, String group, Map<String, String> extra, List<OnlineMenuPlayer> onlinePlayers) {
        MenuDefinition definition = menuConfig.menu(pageKey);
        if (definition == null) {
            messages.send(player, "menu.unavailable", Map.of("menu", escape(pageKey)));
            return;
        }
        PlayerMenuState state = state(player.getUniqueId());
        Map<String, String> contextExtra = new HashMap<>(extra);
        // 仅转换菜单显示名称，真实 LP 主组仍用于签到倍率与数据记录。
        String identity = checkinSettings.svipGroup().equalsIgnoreCase(group) ? "svip"
                : checkinSettings.vipGroup().equalsIgnoreCase(group) ? "vip" : "default";
        contextExtra.put("lp_group_display", messages.plain("menu.group-display." + identity, Map.of()));
        contextExtra.put("application_count", String.valueOf(viewData.applications().size()));
        var change = plugin.professionChangeService();
        long changeCost = change == null ? 10000L : change.settings().cost();
        boolean changing = state.changingProfession() || viewData.snapshot().team() != null;
        contextExtra.put("profession_change_cost", String.valueOf(changeCost));
        contextExtra.put("profession_confirm_cost", messages.plain(changing
                ? "profession-change.cost-line" : "profession-change.initial-cost", Map.of("cost", String.valueOf(changeCost))));
        contextExtra.put("profession_confirm_rule", messages.plain(changing
                ? "profession-change.reset-line" : "profession-change.initial-rule", Map.of()));
        contextExtra.put("profession_confirm_task", messages.plain(changing
                ? "profession-change.task-line" : "profession-change.initial-next", Map.of()));
        contextExtra.put("invitation_count", String.valueOf(viewData.invitations().size()));
        if ("notice".equals(pageKey)) {
            var notice = viewData.noticeMetadata();
            contextExtra.put("notice_author", notice.author().isBlank() ? "-" : escape(notice.author()));
            contextExtra.put("notice_updated_at", notice.updatedAt() <= 0 ? "-" : time(notice.updatedAt()));
        }
        contextExtra.put("page", String.valueOf(viewData.page() + 1));
        contextExtra.put("pages", String.valueOf(viewData.pages()));
        contextExtra.put("previous_page_hint", viewData.page() <= 0
                ? "<gray>已经位于第一页</gray>"
                : "<aqua>➥ 点击返回上一页</aqua>");
        contextExtra.put("next_page_hint", viewData.page() + 1 >= viewData.pages()
                ? "<gray>已经位于最后一页</gray>"
                : "<aqua>➥ 点击前往下一页</aqua>");
        contextExtra.put(
                "team_filter",
                state.teamBrowseFilter().displayName());
        contextExtra.put(
                "next_filter",
                state.teamBrowseFilter().next(creationSettings.tiers().keySet()).displayName());
        if ("invite-player".equals(pageKey)) {
            Set<UUID> members = viewData.members().stream()
                    .map(TeamMember::playerUuid)
                    .collect(java.util.stream.Collectors.toSet());
            int candidates = (int) onlinePlayers.stream()
                    .filter(candidate -> !candidate.uuid().equals(player.getUniqueId()))
                    .filter(candidate -> !members.contains(candidate.uuid()))
                    .count();
            int capacity = menuConfig.pageSize(pageKey);
            int pages = Math.max(1, (candidates + capacity - 1) / capacity);
            int page = Math.clamp(state.page(pageKey), 0, pages - 1);
            state.page(pageKey, page);
            contextExtra.put("page", String.valueOf(page + 1));
            contextExtra.put("pages", String.valueOf(pages));
            contextExtra.put("previous_page_hint", page <= 0
                    ? "<gray>已经位于第一页</gray>"
                    : "<aqua>➥ 点击返回上一页</aqua>");
            contextExtra.put("next_page_hint", page + 1 >= pages
                    ? "<gray>已经位于最后一页</gray>"
                    : "<aqua>➥ 点击前往下一页</aqua>");
        }
        if (!viewData.members().isEmpty()) {
            contextExtra.put("member_count", String.valueOf(viewData.members().size()));
            contextExtra.put("online_member_count", String.valueOf(viewData.members().stream()
                    .filter(member -> Bukkit.getPlayer(member.playerUuid()) != null)
                    .count()));
        }
        if ("team-view".equals(pageKey) && viewData.snapshot().team() != null) {
            TeamRecord selectedTeam = viewData.snapshot().team();
            int availableSlots = Math.max(
                    0, selectedTeam.memberLimit() - selectedTeam.memberCount());
            contextExtra.put("available_slots", String.valueOf(availableSlots));
            contextExtra.put("join_button_status", !selectedTeam.recruiting()
                    ? "该团队已停止招募"
                    : availableSlots <= 0
                    ? "团队已满员"
                    : "点击后校验职业并提交申请");
        }
        if ("team-tasks".equals(pageKey)) {
            TeamTaskRecord task = plugin.teamTaskService() == null
                    ? null : plugin.teamTaskService().activeTask(player.getUniqueId());
            contextExtra.put("task_active_name",
                    task == null ? "<gray>暂无任务</gray>"
                            : plugin.professionTasks().definition(task.type()).name());
            contextExtra.put("task_active_status",
                    task == null ? "<gray>未接受</gray>" : "<green>进行中</green>");
            contextExtra.put("task_active_progress",
                    task == null ? "-" : task.progress() + "/" + task.target()
                            + " (" + task.progressPercent() + "%)");
            contextExtra.put("task_active_remaining",
                    task == null ? "-" : formatRemaining(task.deadlineAt()
                            - System.currentTimeMillis()));
            contextExtra.put("task_active_deadline",
                    task == null ? "-" : TIME_ONLY.format(Instant.ofEpochMilli(
                            task.deadlineAt()).atZone(DISPLAY_ZONE)));
        }
        if ("member-manage".equals(pageKey)) {
            UUID targetUuid = parseUuid(extra.get("target_uuid"));
            TeamMember target = viewData.members().stream()
                    .filter(member -> member.playerUuid().equals(targetUuid))
                    .findFirst()
                    .orElse(null);
            if (target != null) {
                contextExtra.put("target_uuid", target.playerUuid().toString());
                contextExtra.put("target_role", target.role().name());
                contextExtra.put("head_uuid", target.playerUuid().toString());
                contextExtra.put("head_name", target.playerName());
                contextExtra.put("member_name", escape(target.playerName()));
                contextExtra.put("member_role", roleName(target.role()));
                contextExtra.put("member_level", String.valueOf(target.memberLevel()));
                contextExtra.put("profession_name", professionName(target.profession()));
                contextExtra.put("profession_level", String.valueOf(target.professionLevel()));
                contextExtra.put("online_status",
                        Bukkit.getPlayer(target.playerUuid()) != null
                                ? "<green>在线</green>" : "<red>离线</red>");
            }
        }
        PlayerSnapshot snapshot = viewData.snapshot();
        if ("logo".equals(pageKey)) {
            String currentSource = snapshot.team() == null
                    || snapshot.team().logoData() == null
                    ? "<gray>默认队标</gray>"
                    : "<green>自定义队标</green>";
            String previewName = state.logoPreviewSet()
                    ? escape(state.pendingLogoName())
                    : currentSource;
            contextExtra.put("logo_current_source", currentSource);
            contextExtra.put("logo_preview_name", previewName);
            contextExtra.put("logo_selection_status", state.logoPreviewSet()
                    ? "<yellow>待确认</yellow>"
                    : "<green>当前使用中</green>");
            contextExtra.put("logo_pending_hint", state.logoPreviewSet()
                    ? "点击确认保存，返回则放弃本次预览"
                    : messages.plain("team.logo-default-hint", Map.of()));
        }
        MenuContext context = new MenuContext(
                player.getUniqueId(),
                player.getName(),
                snapshot.profile(),
                snapshot.team(),
                state.pendingCapacity(),
                state.pendingTeamName(),
                balance,
                group,
                extra.getOrDefault("confirm_title", ""),
                extra.getOrDefault("confirm_description", ""),
                extra.getOrDefault("confirm_warning", ""),
                viewData.selectedProfession(),
                Map.copyOf(contextExtra));
        CloudTeamMenuHolder holder = new CloudTeamMenuHolder(pageKey, parentPage, context);
        Component title = decoration(MINI_MESSAGE.deserialize(
                placeholders.resolve(definition.title(), context)));
        Inventory inventory = Bukkit.createInventory(holder, definition.size(), title);
        holder.inventory(inventory);
        fill(inventory, definition, context);
        Set<Integer> dynamicSlots = new HashSet<>(fillDynamic(
                player, inventory, definition, holder, context, viewData, onlinePlayers));
        renderConfiguredTierButtons(inventory, definition, holder, context, dynamicSlots);
        for (Map.Entry<Integer, MenuItemDefinition> entry : definition.itemsBySlot().entrySet()) {
            if (!DynamicMenuItemRegistry.shouldRenderStatic(
                    pageKey,
                    entry.getValue().id(),
                    entry.getKey(),
                    dynamicSlots)) continue;
            inventory.setItem(entry.getKey(), item(entry.getValue(), context, Map.of()));
        }
        if ("logo".equals(pageKey)) {
            renderLogoPreview(player, inventory, context, state);
        }
        PlayerMenuState ownerState = state(player.getUniqueId());
        holder.request(ownerState, ownerState.requests().current());
        ownerState.requests().replacing(true);
        try { player.openInventory(inventory); }
        finally { ownerState.requests().replacing(false); }
        definition.sounds().open().play(player);
    }

    private void renderConfiguredTierButtons(Inventory inventory, MenuDefinition definition,
                                            CloudTeamMenuHolder holder, MenuContext context,
                                            Set<Integer> dynamicSlots) {
        boolean creating = "create".equals(definition.key());
        boolean upgrading = "team-tier".equals(definition.key());
        if (!creating && !upgrading) return;
        List<Map.Entry<Integer, MenuItemDefinition>> templates = definition.itemsBySlot().entrySet().stream()
                .filter(entry -> creating ? entry.getValue().id().startsWith("capacity-")
                        : entry.getValue().id().startsWith("upgrade-"))
                .sorted(Map.Entry.comparingByKey()).toList();
        List<TeamTier> tiers = creationSettings.tiers().values().stream()
                .filter(tier -> !upgrading || context.team() != null
                        && tier.memberLimit() > context.team().memberLimit())
                .sorted(java.util.Comparator.comparingInt(TeamTier::memberLimit)).toList();
        for (int index = 0; index < templates.size(); index++) {
            var templateEntry = templates.get(index);
            int slot = templateEntry.getKey();
            dynamicSlots.add(slot);
            if (index >= tiers.size()) {
                inventory.setItem(slot, null);
                continue;
            }
            TeamTier tier = tiers.get(index);
            MenuItemDefinition template = templateEntry.getValue();
            String action = creating ? "SELECT_TEAM_CAPACITY:" + tier.memberLimit()
                    : "UPGRADE_TEAM_TIER:" + tier.memberLimit();
            String accent = index % 3 == 0 ? "<gradient:#FFD180:#FF8A65>"
                    : index % 3 == 1 ? "<gradient:#69F0AE:#40C4FF>"
                    : "<gradient:#80DEEA:#B388FF>";
            String kind = creating ? "创建" : "升级至";
            List<String> lore = creating
                    ? List.of("<dark_gray>◆ 团队人数档位</dark_gray>",
                    "<gray>成员上限：</gray><white>" + tier.memberLimit() + " 人</white>",
                    "<gray>费用：</gray><gold>" + String.format(java.util.Locale.US, "%,d", tier.cost()) + " 金币</gold>",
                    "<gray>余额：</gray><white><player_balance> 金币</white>", "",
                    accent + "➥ 点击" + kind + "团队</gradient>")
                    : List.of("<dark_gray>◆ 扩充团队人数</dark_gray>",
                    "<gray>成员上限：</gray><white>" + tier.memberLimit() + " 人</white>",
                    "<gray>升级费用：</gray><gold>" + String.format(java.util.Locale.US, "%,d", creationSettings.upgradeCost(
                            context.team().memberLimit(), tier.memberLimit())) + " 金币</gold>", "",
                    accent + "➥ 点击确认升级</gradient>");
            MenuItemDefinition generated = new MenuItemDefinition(template.id(), List.of(slot),
                    template.material(), template.head(), template.headBase(),
                    accent + "<bold>" + (creating ? tier.memberLimit() + " 人团队"
                            : kind + " " + tier.memberLimit() + " 人团队") + "</bold></gradient>",
                    lore, template.customModelData(), action, template.clickActions());
            inventory.setItem(slot, item(generated, context, Map.of()));
            holder.bindAction(slot, ClickType.LEFT, action);
            holder.bindAction(slot, ClickType.RIGHT, action);
        }
    }

    private void fill(Inventory inventory, MenuDefinition definition, MenuContext context) {
        if (definition.filler().mode() != MenuFiller.Mode.BORDER) return;
        ItemStack pane = baseItem(definition.filler().material());
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(decoration(MINI_MESSAGE.deserialize(
                    placeholders.resolve(definition.filler().displayName(), context))));
            meta.lore(definition.filler().lore().stream()
                    .map(line -> decoration(MINI_MESSAGE.deserialize(
                            placeholders.resolve(line, context))))
                    .toList());
            if (definition.filler().customModelData() > 0) {
                meta.setCustomModelData(definition.filler().customModelData());
            }
            pane.setItemMeta(meta);
        }
        for (int slot : borderSlots(definition.size())) inventory.setItem(slot, pane);
    }

    private ItemStack item(MenuItemDefinition definition, MenuContext context) {
        return item(definition, context, Map.of());
    }

    private ItemStack item(
            MenuItemDefinition definition,
            MenuContext context,
            Map<String, String> localExtra
    ) {
        return item(definition, context, localExtra, null);
    }

    private ItemStack item(MenuItemDefinition definition, MenuContext context,
                           Map<String, String> localExtra, ItemStack teamLogo) {
        ItemStack stack = teamLogo == null ? baseItem(definition.material()) : teamLogo.clone();
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        meta.displayName(decoration(MINI_MESSAGE.deserialize(
                placeholders.resolve(definition.displayName(), context, localExtra))));
        List<Component> lore = new ArrayList<>();
        for (String line : definition.lore()) {
            String resolved = placeholders.resolve(line, context, localExtra);
            // 空描述等动态内容不占行；所有菜单统一避免连续空行。
            boolean empty = MINI_MESSAGE.stripTags(resolved).isBlank();
            if (empty && (!line.isBlank() || lore.isEmpty()
                    || lore.getLast().equals(Component.empty()))) continue;
            lore.add(empty ? Component.empty()
                    : decoration(MINI_MESSAGE.deserialize(resolved)));
        }
        while (!lore.isEmpty() && lore.getLast().equals(Component.empty())) lore.removeLast();
        meta.lore(lore);
        if (teamLogo == null && definition.customModelData() > 0) {
            meta.setCustomModelData(definition.customModelData());
        }
        // 隐藏成书“原稿”等原版附加说明，保留配置中的名称与 Lore。
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (meta instanceof BookMeta) meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        if (teamLogo == null) applyHead(meta, definition, context, localExtra);
        stack.setItemMeta(meta);
        return stack;
    }

    private Set<Integer> fillDynamic(
            Player viewer,
            Inventory inventory,
            MenuDefinition definition,
            CloudTeamMenuHolder holder,
            MenuContext context,
            TeamViewData data, List<OnlineMenuPlayer> onlinePlayers
    ) {
        if ("team-tasks".equals(definition.key())) {
            return new ProfessionTaskMenuRenderer(plugin.professionTasks(), messages).render(
                    inventory, definition, holder, context,
                    (template, values) -> item(template, context, values));
        }
        if ("main".equals(definition.key()) && !data.teams().isEmpty()) {
            return renderTeamEntries(viewer, inventory, definition, holder, context, data);
        }
        if ("team-view".equals(definition.key()) && !data.members().isEmpty()) {
            return renderMemberEntries(
                    inventory, definition, holder, context, data.members(), false);
        }
        if ("members".equals(definition.key()) && !data.members().isEmpty()) {
            return renderMemberEntries(
                    inventory, definition, holder, context, data.members(), true);
        }
        if ("invitations".equals(definition.key()) && !data.invitations().isEmpty()) {
            return renderInvitationEntries(inventory, definition, holder, context, data);
        }
        if ("applications".equals(definition.key()) && !data.applications().isEmpty()) {
            return renderApplicationEntries(inventory, definition, holder, context, data);
        }
        if ("invite-player".equals(definition.key())) {
            return renderInviteCandidates(inventory, definition, holder, context, data, onlinePlayers);
        }
        if ("logs".equals(definition.key()) && !data.logs().isEmpty()) {
            return renderLogEntries(inventory, definition, context, data);
        }
        return Set.of();
    }

    private Set<Integer> renderTeamEntries(
            Player viewer,
            Inventory inventory,
            MenuDefinition definition,
            CloudTeamMenuHolder holder,
            MenuContext context,
            TeamViewData data
    ) {
        MenuItemDefinition template = itemByDefinitionId(definition, "team-entry");
        if (template == null) return Set.of();
        Set<Integer> used = new HashSet<>();
        int index = 0;
        for (int slot : template.slots()) {
            if (index >= data.teams().size()) break;
            TeamRecord team = data.teams().get(index++);
            Map<String, String> local = new HashMap<>();
            local.put("team_name", "<white>" + team.name());
            local.put("team_name_plain", MINI_MESSAGE.stripTags(team.name()));
            local.put("leader_name", escape(team.leaderName()));
            local.put("member_count", String.valueOf(team.memberCount()));
            local.put("member_limit", String.valueOf(team.memberLimit()));
            local.put("team_level", String.valueOf(team.level()));
            local.put("team_description", team.description());
            local.put("team_status", !team.recruiting()
                    ? "停止招募" : team.memberCount() >= team.memberLimit()
                    ? "已满员" : "招募中");
            local.put("recruiting_state", team.recruiting()
                    ? "<green>正在招募</green>" : "<gray>停止招募</gray>");
            local.put("join_mode", "INVITE".equals(team.settings().joinMode().name())
                    ? "<yellow>仅邀请</yellow>" : "<green>公开申请</green>");
            local.put("head_uuid", team.creatorUuid().toString());
            local.put("head_name", team.creatorName());
            inventory.setItem(slot, item(template, context, local,
                    TeamLogoRenderer.create(team.logoData(), team.creatorUuid())));
            if (team.logoData() == null || team.logoData().isBlank())
                TeamLogoRenderer.requestDefaultSkin(viewer, inventory, slot, team.creatorUuid(), team.creatorName());
            String action = "OPEN_TEAM_VIEW:" + team.id();
            holder.bindAction(slot, ClickType.LEFT, action);
            holder.bindAction(slot, ClickType.RIGHT, action);
            used.add(slot);
        }
        return used;
    }

    private Set<Integer> renderMemberEntries(
            Inventory inventory,
            MenuDefinition definition,
            CloudTeamMenuHolder holder,
            MenuContext context,
            List<TeamMember> members,
            boolean clickable
    ) {
        MenuItemDefinition template = itemByDefinitionId(definition, "entry");
        if (template == null) template = itemByDefinitionId(definition, "member-entry");
        if (template == null) return Set.of();
        boolean teamLeader = isLeader(context);
        List<Integer> slots = template.slots();
        Set<Integer> used = new HashSet<>();
        int index = 0;
        for (int slot : slots) {
            if (index >= members.size()) break;
            TeamMember member = members.get(index++);
            Map<String, String> local = memberLocal(member);
            local.put("member_action_hint", teamLeader
                    ? "队长可点击管理该成员" : "仅队长可以管理成员");
            inventory.setItem(slot, item(template, context, local));
            if (clickable && teamLeader) {
                String action = "OPEN_MEMBER_MANAGE:" + member.playerUuid();
                holder.bindAction(slot, ClickType.LEFT, action);
                holder.bindAction(slot, ClickType.RIGHT, action);
            } else if (clickable) {
                holder.bindAction(slot, ClickType.LEFT, "NONE");
                holder.bindAction(slot, ClickType.RIGHT, "NONE");
            }
            used.add(slot);
        }
        return used;
    }

    private Set<Integer> renderInvitationEntries(
            Inventory inventory,
            MenuDefinition definition,
            CloudTeamMenuHolder holder,
            MenuContext context,
            TeamViewData data
    ) {
        MenuItemDefinition template = itemByDefinitionId(definition, "entry");
        if (template == null) return Set.of();
        Set<Integer> used = new HashSet<>();
        int index = 0;
        for (int slot : template.slots()) {
            if (index >= data.invitations().size()) break;
            TeamInvitation invitation = data.invitations().get(index++);
            Map<String, String> local = new HashMap<>();
            local.put("team_name", "<white>" + invitation.teamName());
            local.put("team_name_plain", MINI_MESSAGE.stripTags(invitation.teamName()));
            local.put("inviter_name", escape(invitation.inviterName()));
            local.put("leader_name", escape(invitation.leaderName()));
            local.put("member_count", String.valueOf(invitation.memberCount()));
            local.put("member_limit", String.valueOf(invitation.memberLimit()));
            local.put("head_name", invitation.inviterName());
            local.put("expires_in", DurationText.seconds(Math.max(0L,
                    (invitation.expiresAt() - System.currentTimeMillis()) / 1000L)));
            inventory.setItem(slot, item(template, context, local));
            holder.bindAction(slot, ClickType.LEFT,
                    "ACCEPT_INVITATION:" + invitation.id());
            holder.bindAction(slot, ClickType.RIGHT,
                    "DECLINE_INVITATION:" + invitation.id());
            used.add(slot);
        }
        return used;
    }

    private Set<Integer> renderApplicationEntries(
            Inventory inventory,
            MenuDefinition definition,
            CloudTeamMenuHolder holder,
            MenuContext context,
            TeamViewData data
    ) {
        MenuItemDefinition template = itemByDefinitionId(definition, "entry");
        if (template == null) return Set.of();
        Set<Integer> used = new HashSet<>();
        int index = 0;
        for (int slot : template.slots()) {
            if (index >= data.applications().size()) break;
            TeamApplication application = data.applications().get(index++);
            Map<String, String> local = new HashMap<>();
            local.put("player_name", escape(application.playerName()));
            local.put("head_uuid", application.playerUuid().toString());
            local.put("head_name", application.playerName());
            local.put("profession_name", professionName(application.professionName()));
            local.put("profession_level", String.valueOf(application.professionLevel()));
            local.put("applied_at", time(application.createdAt()));
            local.put("application_message", escape(application.message()));
            inventory.setItem(slot, item(template, context, local));
            holder.bindAction(slot, ClickType.LEFT,
                    "ACCEPT_APPLICATION:" + application.id());
            holder.bindAction(slot, ClickType.RIGHT,
                    "DECLINE_APPLICATION:" + application.id());
            used.add(slot);
        }
        return used;
    }

    private Set<Integer> renderInviteCandidates(
            Inventory inventory,
            MenuDefinition definition,
            CloudTeamMenuHolder holder,
            MenuContext context,
            TeamViewData data, List<OnlineMenuPlayer> onlinePlayers
    ) {
        MenuItemDefinition template = itemByDefinitionId(definition, "entry");
        if (template == null) return Set.of();
        Set<UUID> teamMembers = data.members().stream()
                .map(TeamMember::playerUuid)
                .collect(java.util.stream.Collectors.toSet());
        List<OnlineMenuPlayer> candidates = onlinePlayers.stream()
                .filter(player -> !player.uuid().equals(context.playerUuid()))
                .filter(player -> !teamMembers.contains(player.uuid()))
                .skip((long) currentPage(context) * template.slots().size())
                .limit(template.slots().size())
                .toList();
        Set<Integer> used = new HashSet<>();
        int index = 0;
        for (int slot : template.slots()) {
            if (index >= candidates.size()) break;
            OnlineMenuPlayer candidate = candidates.get(index++);
            Map<String, String> local = new HashMap<>();
            local.put("player_name", escape(candidate.name()));
            local.put("head_uuid", candidate.uuid().toString());
            local.put("head_name", candidate.name());
            local.put("profession_name", "<gray>在线玩家</gray>");
            local.put("profession_level", "-");
            local.put("team_status", "<gray>点击后校验</gray>");
            inventory.setItem(slot, item(template, context, local));
            String action = "INVITE_PLAYER:" + candidate.uuid();
            holder.bindAction(slot, ClickType.LEFT, action);
            holder.bindAction(slot, ClickType.RIGHT, action);
            used.add(slot);
        }
        return used;
    }

    private Set<Integer> renderLogEntries(
            Inventory inventory,
            MenuDefinition definition,
            MenuContext context,
            TeamViewData data
    ) {
        MenuItemDefinition template = itemByDefinitionId(definition, "entry");
        if (template == null) return Set.of();
        Set<Integer> used = new HashSet<>();
        int index = 0;
        for (int slot : template.slots()) {
            if (index >= data.logs().size()) break;
            TeamLogEntry log = data.logs().get(index++);
            Map<String, String> local = new HashMap<>(logFormatter.placeholders(log));
            local.put("log_time", time(log.createdAt()));
            inventory.setItem(slot, item(template, context, local));
            used.add(slot);
        }
        return used;
    }

    private MenuItemDefinition itemByDefinitionId(MenuDefinition menu, String id) {
        return menu.itemsBySlot().values().stream()
                .filter(item -> id.equals(item.id()))
                .findFirst()
                .orElse(null);
    }

    private Map<String, String> memberLocal(TeamMember member) {
        Map<String, String> local = new HashMap<>();
        local.put("member_name", escape(member.playerName()));
        local.put("head_uuid", member.playerUuid().toString());
        local.put("head_name", member.playerName());
        local.put("member_role", roleName(member.role()));
        local.put("member_level", String.valueOf(member.memberLevel()));
        local.put("profession_name", professionName(member.profession()));
        local.put("profession_level", String.valueOf(member.professionLevel()));
        local.put("joined_at", time(member.joinedAt()));
        local.put("online_status", Bukkit.getPlayer(member.playerUuid()) != null
                ? "<green>在线</green>" : "<red>离线</red>");
        local.put("last_seen", Bukkit.getPlayer(member.playerUuid()) != null
                ? "刚刚" : "-");
        return local;
    }

    private void changePage(
            Player player,
            CloudTeamMenuHolder holder,
            int direction
    ) {
        PlayerMenuState state = state(player.getUniqueId());
        int current = state.page(holder.pageKey());
        int pages = integer(holder.context().extra().get("pages"), 1);
        if (direction < 0 && current <= 0) {
            messages.send(player, "menu.first-page", Map.of());
            playOutcomeSound(player, false);
            return;
        }
        if (direction > 0 && current + 1 >= pages) {
            messages.send(player, "menu.last-page", Map.of());
            playOutcomeSound(player, false);
            return;
        }
        int next = Math.max(0, current + direction);
        state.page(holder.pageKey(), next);
        open(player, holder.pageKey(), holder.parentPage(), Map.of());
    }

    private int integer(String value, int fallback) {
        try {
            return Math.max(1, Integer.parseInt(value));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private void playOutcomeSound(Player player, boolean success) {
        MenuSounds sounds = MenuSounds.defaults();
        if (player.getOpenInventory().getTopInventory()
                .getHolder() instanceof CloudTeamMenuHolder holder) {
            MenuDefinition definition = menuConfig.menu(holder.pageKey());
            if (definition != null) sounds = definition.sounds();
        }
        MenuSound sound = success ? sounds.success() : sounds.error();
        if (sound != null) sound.play(player);
    }

    private int currentPage(MenuContext context) {
        try {
            return Math.max(0, Integer.parseInt(
                    context.extra().getOrDefault("page", "1")) - 1);
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private void applyHead(
            ItemMeta meta,
            MenuItemDefinition definition,
            MenuContext context,
            Map<String, String> localExtra
    ) {
        if (!(meta instanceof SkullMeta skullMeta)
                || definition.material() != Material.PLAYER_HEAD) {
            return;
        }
        if (isNavigationHead(definition)) {
            applyTexture(skullMeta, FALLBACK_HEAD_BASE);
            return;
        }
        if (applyTexture(skullMeta, definition.headBase())) return;

        UUID ownerUuid = resolveHeadOwner(definition.head(), context, localExtra);
        if (ownerUuid != null) {
            skullMeta.setOwningPlayer(Bukkit.getOfflinePlayer(ownerUuid));
        }
    }

    private boolean isNavigationHead(MenuItemDefinition definition) {
        if ("back".equalsIgnoreCase(definition.id())
                || "close".equalsIgnoreCase(definition.id())
                || "game-menu".equalsIgnoreCase(definition.id())) {
            return true;
        }
        String action = definition.defaultAction();
        int separator = action == null ? -1 : action.indexOf(':');
        String actionName = separator < 0
                ? action
                : action.substring(0, separator);
        return "BACK".equalsIgnoreCase(actionName)
                || "CLOSE".equalsIgnoreCase(actionName);
    }

    private UUID resolveHeadOwner(
            String configuredHead,
            MenuContext context,
            Map<String, String> localExtra
    ) {
        String dynamicUuid = localExtra.get("head_uuid");
        if (dynamicUuid == null || dynamicUuid.isBlank()) {
            dynamicUuid = context.extra().get("head_uuid");
        }
        UUID parsed = parseUuid(dynamicUuid);
        if (parsed != null) return parsed;

        String dynamicName = localExtra.get("head_name");
        if (dynamicName == null || dynamicName.isBlank()) {
            dynamicName = context.extra().get("head_name");
        }
        if (dynamicName != null && !dynamicName.isBlank()) {
            return Bukkit.getOfflinePlayer(dynamicName).getUniqueId();
        }

        String head = configuredHead == null ? "" : configuredHead.trim();
        if (head.equalsIgnoreCase("${player}")
                || head.equalsIgnoreCase("<player>")
                || head.equalsIgnoreCase("player")) {
            return context.playerUuid();
        }
        if (head.equalsIgnoreCase("${leader}")
                || head.equalsIgnoreCase("<leader>")
                || head.equalsIgnoreCase("leader")) {
            return context.team() == null ? context.playerUuid() : context.team().leaderUuid();
        }
        if (head.startsWith("uuid:")) {
            parsed = parseUuid(head.substring("uuid:".length()));
            if (parsed != null) return parsed;
        }
        parsed = parseUuid(head);
        if (parsed != null) return parsed;
        if (!head.isBlank()) {
            return Bukkit.getOfflinePlayer(head).getUniqueId();
        }
        return context.team() == null
                ? context.playerUuid()
                : context.team().leaderUuid();
    }

    private boolean applyTexture(SkullMeta skullMeta, String rawTexture) {
        if (rawTexture == null || rawTexture.isBlank()) return false;
        try {
            String value = rawTexture.trim();
            String textureUrl = decodeTextureUrl(value);
            if (textureUrl == null) return false;
            PlayerProfile profile = Bukkit.createPlayerProfile(
                    UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)));
            PlayerTextures textures = profile.getTextures();
            textures.setSkin(URI.create(textureUrl).toURL());
            profile.setTextures(textures);
            skullMeta.setOwnerProfile(profile);
            return true;
        } catch (RuntimeException | java.net.MalformedURLException exception) {
            return false;
        }
    }

    private String decodeTextureUrl(String value) {
        if (value.startsWith("http://") || value.startsWith("https://")) return value;
        if (TEXTURE_HASH.matcher(value).matches()) {
            return "https://textures.minecraft.net/texture/" + value;
        }
        try {
            String decoded = new String(
                    Base64.getDecoder().decode(value),
                    StandardCharsets.UTF_8);
            Matcher matcher = TEXTURE_URL.matcher(decoded);
            return matcher.find()
                    ? matcher.group(1).replace("\\/", "/")
                    : null;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private String roleName(com.cloudxmc.cloudteam.model.TeamRole role) {
        return switch (role) {
            case LEADER -> "队长";
            case MEMBER -> "成员";
        };
    }

    private boolean requiresLeader(String pageKey, Map<String, String> extra) {
        return LEADER_ONLY_PAGES.contains(pageKey);
    }

    private boolean leaderOnlyAction(String actionName, String pageKey) {
        if ("INPUT_TEAM_NAME".equals(actionName)) {
            return "settings".equals(pageKey);
        }
        return LEADER_ONLY_ACTIONS.contains(actionName);
    }

    private boolean isLeader(TeamViewData viewData, UUID playerUuid) {
        TeamRecord team = viewData.snapshot().team();
        return team != null && team.leaderUuid().equals(playerUuid);
    }

    private boolean isLeader(MenuContext context) {
        TeamRecord team = context.team();
        return team != null && team.leaderUuid().equals(context.playerUuid());
    }

    private String professionName(String id) {
        return ProfessionType.byId(id)
                .map(ProfessionType::displayName)
                .orElse("未选择");
    }

    private String time(long epochMillis) {
        return DATE_TIME.format(LocalDateTime.ofInstant(
                Instant.ofEpochMilli(epochMillis), DISPLAY_ZONE));
    }

    private UUID parseUuid(String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private Map<String, String> uuidExtra(String key, String value) {
        return value == null || value.isBlank() ? Map.of() : Map.of(key, value);
    }

    private Optional<UUID> findOnlineMember(String name) {
        if (name == null) return Optional.empty();
        Player player = Bukkit.getPlayerExact(name);
        return player == null ? Optional.empty() : Optional.of(player.getUniqueId());
    }

    private ItemStack baseItem(Material material) {
        return new ItemStack(material == null ? Material.PAPER : material);
    }

    private Component decoration(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }

    private Set<Integer> borderSlots(int size) {
        Set<Integer> slots = new HashSet<>();
        int rows = size / 9;
        for (int column = 0; column < 9; column++) {
            slots.add(column);
            slots.add((rows - 1) * 9 + column);
        }
        for (int row = 1; row < rows - 1; row++) {
            slots.add(row * 9);
            slots.add(row * 9 + 8);
        }
        return slots;
    }

    private void selectProfession(Player player, String argument, String parent) {
        ProfessionType profession = ProfessionType.byId(argument).orElse(null);
        if (profession == null) {
            messages.send(player, "profession.invalid", Map.of("profession", escape(argument)));
            return;
        }
        state(player.getUniqueId()).pendingProfession(profession);
        open(player, "profession-confirm", parent, Map.of());
    }

    private void confirmProfession(Player player, CloudTeamMenuHolder holder) {
        PlayerMenuState state = state(player.getUniqueId());
        ProfessionType profession = state.pendingProfession();
        if (profession == null) {
            open(player, "profession-select", holder.pageKey(), Map.of());
            return;
        }
        if (state.changingProfession() || holder.context().team() != null) {
            changeProfession(player, holder, profession);
            return;
        }
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.saveProfession(
                        player.getUniqueId(), player.getName(), profession)
                .whenComplete((profile, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                        return;
                    }
                    messages.send(player, "profession.selected", Map.of(
                            "profession", profession.displayName()));
                    plugin.professionProgressionService().setSelected(
                            player.getUniqueId(), profession);
                    if (!operation.currentPage()) return;
                    UUID invitationId = state.pendingInvitationId();
                    UUID joinTeamId = state.pendingJoinTeamId();
                    state.clearPendingJoin();
                    if (invitationId != null) {
                        resolveInvitation(player, invitationId.toString(), true);
                        return;
                    }
                    if (joinTeamId != null) {
                        teamService.findTeamById(joinTeamId).whenComplete(
                                (optional, error) -> completeOperation(player, operation, () -> {
                                    if (!operation.currentPage()) return;
                                    if (error != null || optional.isEmpty()) {
                                        messages.send(player, "team.not-found", Map.of());
                                        reopen(player, operation, "main", null, Map.of());
                                        return;
                                    }
                                    submitJoinApplication(player, optional.get());
                                }));
                        return;
                    }
                    reopen(player, operation, "create", holder.pageKey(), Map.of());
                }));
    }

    private void changeProfession(Player player, CloudTeamMenuHolder holder, ProfessionType profession) {
        var service = plugin.professionChangeService();
        if (service == null) return;
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        UUID teamId = holder.context().team() == null ? null : holder.context().team().id();
        var task = plugin.teamTaskService() == null ? null : plugin.teamTaskService().activeTask(uuid);
        UUID oldTask = task == null ? null : task.id();
        player.closeInventory();
        var guard = MenuOperationGuard.capture(state(player.getUniqueId()));
        service.change(player, profession).whenComplete((result, error) -> {
            // 业务刷新不依赖菜单仍打开；退出后重连由 Join 读取数据库。
            if (error == null && "success".equals(result)) {
                if (plugin.professionProgressionService() != null)
                    plugin.professionProgressionService().refresh(uuid, name);
                if (plugin.teamTaskService() != null && oldTask != null)
                    plugin.teamTaskService().abandonActive(uuid, oldTask);
                if (plugin.placeholderCacheService() != null)
                    plugin.placeholderCacheService().refresh(uuid, name);
                if (plugin.teamSyncService() != null && teamId != null)
                    plugin.teamSyncService().publishTeamUpdate(teamId, "PROFESSION_CHANGE", uuid.toString());
            }
            completeOperation(player, guard, () -> {
                String status = error == null ? result : "review";
                messages.send(player, "profession-change." + status, Map.of(
                        "cost", String.valueOf(service.settings().cost()), "profession", profession.displayName()));
                playOutcomeSound(player, "success".equals(status));
                if (!guard.currentPage()) return;
                state(player.getUniqueId()).changingProfession(false);
                reopen(player, guard, "profession-detail", "professions", Map.of("profession", profession.id()));
            });
        });
    }


    private void selectCapacity(Player player, String argument, String parent) {
        int capacity;
        try {
            capacity = Integer.parseInt(argument);
        } catch (NumberFormatException exception) {
            messages.send(player, "create.choose-capacity-first", Map.of());
            return;
        }
        TeamTier tier = creationSettings.tier(capacity);
        if (tier == null) {
            messages.send(player, "create.choose-capacity-first", Map.of());
            return;
        }
        PlayerMenuState state = state(player.getUniqueId());
        if (state.pendingTeamName() == null) {
            beginTeamCreationInput(player);
            return;
        }
        state.pendingCapacity(capacity);
        state.pendingAction(PlayerMenuState.PendingAction.CREATE_TEAM);
        state.creationExpiresAt(Instant.now().plusSeconds(
                creationSettings.confirmationTimeoutSeconds()));
        messages.send(player, "create.capacity-selected", Map.of(
                "capacity", String.valueOf(capacity),
                "cost", String.valueOf(tier.cost())));
        confirmTeamCreation(player);
    }

    private void beginTeamNameInput(Player player, CloudTeamMenuHolder holder) {
        if ("settings".equals(holder.pageKey())) {
            beginTextInput(player, holder, PlayerMenuState.InputMode.TEAM_RENAME);
            return;
        }
        if (!"create".equals(holder.pageKey())) {
            messages.send(player, "menu.unsupported-action", Map.of("action", "INPUT_TEAM_NAME"));
            return;
        }
        beginTeamCreationInput(player);
    }

    private void beginTeamCreationInput(Player player) {
        if (!PermissionUtil.canUse(player)) {
            messages.send(player, "general.no-permission", Map.of());
            return;
        }
        PlayerMenuState state = state(player.getUniqueId());
        state.clearCreation();
        long sequence = state.beginInput(PlayerMenuState.InputMode.TEAM_NAME,
                interactionSettings.inputTimeoutSeconds());
        state.inputReturn("main", null, Map.of());
        state.inputTimeout(SchedulerUtil.runAtEntityDelayedTask(player,
                () -> inputTimedOut(player, state, sequence),
                interactionSettings.inputTimeoutSeconds() * 20L));
        player.closeInventory();
        messages.send(player, "create.input-name", Map.of());
    }

    private void beginTextInput(
            Player player,
            CloudTeamMenuHolder holder,
            PlayerMenuState.InputMode mode
    ) {
        if (holder.context().team() == null) {
            messages.send(player, "general.not-team-member", Map.of());
            return;
        }
        PlayerMenuState state = state(player.getUniqueId());
        long sequence = state.beginInput(mode, interactionSettings.inputTimeoutSeconds());
        state.inputReturn(holder.pageKey(), holder.parentPage(), Map.of());
        state.inputTimeout(SchedulerUtil.runAtEntityDelayedTask(player,
                () -> inputTimedOut(player, state, sequence),
                interactionSettings.inputTimeoutSeconds() * 20L));
        player.closeInventory();
        messages.send(player, switch (mode) {
            case TEAM_NOTICE -> "team.input-notice";
            case TEAM_DESCRIPTION -> "team.input-description";
            case TEAM_RENAME -> "team.input-name";
            default -> "create.input-name";
        }, mode == PlayerMenuState.InputMode.TEAM_DESCRIPTION
                ? Map.of("max", String.valueOf(creationSettings.descriptionMaxLength())) : Map.of());
    }

    private void confirmTeamCreation(Player player) {
        PlayerMenuState state = state(player.getUniqueId());
        if (state.pendingCapacity() <= 0 || state.pendingTeamName() == null
                || state.creationExpired()) {
            messages.send(player, "create.input-expired", Map.of());
            state.clearCreation();
            open(player, "create", "team-main", Map.of());
            return;
        }
        UUID playerUuid = player.getUniqueId();
        String playerName = player.getName();
        int capacity = state.pendingCapacity();
        String name = state.pendingTeamName();
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.createTeam(playerUuid, playerName, capacity, name)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                        return;
                    }
                    handleCreationResult(player, result, operation);
                }));
    }

    private void confirmPendingAction(Player player, CloudTeamMenuHolder holder) {
        PlayerMenuState state = state(player.getUniqueId());
        switch (state.pendingAction()) {
            case CREATE_TEAM -> confirmTeamCreation(player);
            case ABANDON_TASK -> executeTaskAbandon(player);
            case TRANSFER -> executeTargetAction(player, holder,
                    PlayerMenuState.PendingAction.TRANSFER, true);
            case KICK -> executeTargetAction(player, holder,
                    PlayerMenuState.PendingAction.KICK, true);
            case LEAVE -> executeTeamAction(player, holder,
                    PlayerMenuState.PendingAction.LEAVE, false);
            case DISBAND -> executeTeamAction(player, holder,
                    PlayerMenuState.PendingAction.DISBAND, true);
            case NONE -> {
                messages.send(player, "create.input-expired", Map.of());
                open(player, "main", null, Map.of());
            }
        }
    }

    private void requestJoin(Player player, CloudTeamMenuHolder holder) {
        TeamRecord team = holder.context().team();
        if (team == null) {
            messages.send(player, "team.not-found", Map.of());
            open(player, "main", null, Map.of());
            return;
        }
        // 页面快照可能已过期；在要求选职业前重查，最终申请仍由数据库事务校验。
        UUID playerUuid = player.getUniqueId();
        teamService.findTeamById(team.id()).whenComplete((current, error) -> {
            if (stopped || !plugin.isEnabled()) return;
            SchedulerUtil.runAtEntity(player, () -> {
                    if (!player.isOnline() || !currentMenu(playerUuid, holder)
                            || player.getOpenInventory().getTopInventory().getHolder() != holder) return;
                    if (error != null) {
                        messages.send(player, "general.database-error", Map.of());
                        return;
                    }
                    if (current.isEmpty()) {
                        messages.send(player, "team.not-found", Map.of());
                        open(player, "main", null, Map.of());
                        return;
                    }
                    requestJoinExisting(player, holder, current.get());
            });
        });
    }

    private void requestJoinExisting(Player player, CloudTeamMenuHolder holder, TeamRecord team) {
        if (holder.context().profile() == null
                || holder.context().profile().profession() == null) {
            PlayerMenuState state = state(player.getUniqueId());
            state.pendingJoin(team.id(), team.name());
            messages.send(player, "profession.required", Map.of());
            open(player, "profession-select", "team-view",
                    Map.of("team_id", team.id().toString()));
            return;
        }
        submitJoinApplication(player, team);
    }

    private void submitJoinApplication(Player player, TeamRecord team) {
        String playerName = player.getName();
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.apply(team.id(), player.getUniqueId(), playerName,
                        "通过团队详情提交")
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                    } else if (result.success()) {
                        messages.send(player, "team.application-submitted", Map.of(
                                "team", team.name()));
                        Player leader = Bukkit.getPlayer(team.leaderUuid());
                        if (leader != null) {
                            SchedulerUtil.runAtEntity(leader,
                                    () -> messages.send(leader,
                                            "team.application-submitted-admin",
                                            Map.of("player", escape(playerName))));
                        }
                    } else {
                        sendTeamActionFailure(player, result);
                    }
                    reopen(player, operation, "main", null, Map.of());
                }));
    }

    private void invitePlayer(Player player, CloudTeamMenuHolder holder, String targetId) {
        TeamRecord team = holder.context().team();
        UUID targetUuid = parseUuid(targetId);
        Player target = targetUuid == null ? null : Bukkit.getPlayer(targetUuid);
        if (team == null) {
            messages.send(player, "general.not-team-member", Map.of());
            return;
        }
        if (target == null) {
            messages.send(player, "general.player-not-found", Map.of("player", "该玩家"));
            return;
        }
        UUID actorUuid = player.getUniqueId();
        String actorName = player.getName();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(actorUuid));
        // 目标的实时名称只在目标 Entity 读取，再把不可变字符串传回发起者。
        var nameSnapshot = new java.util.concurrent.atomic.AtomicReference<String>();
        SchedulerUtil.runAtEntityCompletion(target, () -> {
            if (target.isOnline()) nameSnapshot.set(target.getName());
        }).whenComplete((ignored, error) -> completeOperation(player, operation, () -> {
            if (!operation.currentPage()) return;
            String targetName = nameSnapshot.get();
            if (error != null || targetName == null) {
                messages.send(player, "general.player-not-found", Map.of("player", "该玩家"));
                reopen(player, operation, "invite-player", "management", Map.of());
                return;
            }
            teamService.invite(team.id(), actorUuid, actorName, targetUuid, targetName)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                    } else if (result.success()) {
                        messages.send(player, "team.invite-sent", Map.of(
                                "player", targetName));
                        SchedulerUtil.runAtEntity(target,
                                () -> {
                                    if (!stopped && target.isOnline()) messages.send(target, "team.invite-received",
                                            Map.of("team", team.name()));
                                });
                    } else {
                        sendTeamActionFailure(player, result);
                    }
                    reopen(player, operation, "invite-player", "management", Map.of());
                }));
        }));
    }

    private void handleInvitationClick(
            Player player,
            CloudTeamMenuHolder holder,
            String invitationId,
            boolean accept
    ) {
        if (!accept) {
            resolveInvitation(player, invitationId, false);
            return;
        }
        UUID id = parseUuid(invitationId);
        if (id == null) {
            messages.send(player, "team.not-found", Map.of());
            return;
        }
        if (holder.context().profile() == null
                || holder.context().profile().profession() == null) {
            state(player.getUniqueId()).pendingInvitation(id);
            messages.send(player, "profession.required", Map.of());
            open(player, "profession-select", "invitations", Map.of());
            return;
        }
        resolveInvitation(player, invitationId, true);
    }

    private void resolveInvitation(Player player, String invitationId, boolean accept) {
        UUID id = parseUuid(invitationId);
        if (id == null) {
            messages.send(player, "team.not-found", Map.of());
            return;
        }
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.resolveInvitation(
                        id, player.getUniqueId(), player.getName(), accept)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                    } else if (!result.success()) {
                        sendTeamActionFailure(player, result);
                    } else if (accept) {
                        messages.send(player, "team.invitation-accepted",
                                Map.of("team", result.detail() == null
                                        ? "当前团队" : result.detail()));
                        reopen(player, operation, "team-main", "main", Map.of());
                        teamHealthService.refresh(player.getUniqueId());
                        teamPresenceService.refresh(
                                player.getUniqueId(), player.getName());
                        publishTeamSync(result.teamId(), "MEMBER_UPDATE");
                        return;
                    } else {
                        messages.send(player, "team.invitation-declined", Map.of());
                    }
                    reopen(player, operation, "invitations", "main", Map.of());
                }));
    }

    private void resolveApplication(Player player, String applicationId, boolean accept) {
        UUID id = parseUuid(applicationId);
        if (id == null) {
            messages.send(player, "team.not-found", Map.of());
            return;
        }
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.resolveApplication(id, player.getUniqueId(), accept)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                    } else if (!result.success()) {
                        sendTeamActionFailure(player, result);
                    } else if (accept) {
                        messages.send(player, "team.application-accepted",
                                Map.of("player", escape(result.detail() == null
                                        ? "申请玩家" : result.detail())));
                        findOnlineMember(result.detail()).ifPresent(targetUuid -> {
                            teamHealthService.refresh(targetUuid);
                            Player target = Bukkit.getPlayer(targetUuid);
                            if (target != null) {
                                SchedulerUtil.runAtEntity(target, () -> {
                                    if (!stopped && target.isOnline()) teamPresenceService.refresh(
                                            targetUuid, target.getName());
                                });
                            }
                        });
                        publishTeamSync(result.teamId(), "MEMBER_UPDATE");
                    } else {
                        messages.send(player, "team.application-declined",
                                Map.of("player", escape(result.detail() == null
                                        ? "申请玩家" : result.detail())));
                    }
                    reopen(player, operation, "applications", "management", Map.of());
                }));
    }

    private void requestTargetAction(
            Player player,
            CloudTeamMenuHolder holder,
            PlayerMenuState.PendingAction action
    ) {
        UUID targetUuid = parseUuid(holder.context().extra().get("target_uuid"));
        if (targetUuid == null) {
            messages.send(player, "team.target-not-member", Map.of());
            return;
        }
        String targetName = holder.context().extra().getOrDefault(
                "member_name", "目标成员");
        state(player.getUniqueId()).pendingAction(action);
        state(player.getUniqueId()).pendingTarget(targetUuid, targetName);
        String title = action == PlayerMenuState.PendingAction.TRANSFER
                ? "转让队长" : "移出成员";
        openConfirm(player, holder.pageKey(), title,
                "目标成员：" + targetName,
                action == PlayerMenuState.PendingAction.TRANSFER
                        ? "转让后你将成为普通成员"
                        : "成员等级和职业成长将被清空");
    }


    private void requestTeamAction(
            Player player,
            CloudTeamMenuHolder holder,
            PlayerMenuState.PendingAction action
    ) {
        state(player.getUniqueId()).pendingAction(action);
        String title = action == PlayerMenuState.PendingAction.LEAVE
                ? "退出团队" : "解散团队";
        String description = action == PlayerMenuState.PendingAction.LEAVE
                ? "退出后个人团队等级和职业成长将清空"
                : "所有成员都会离开团队，个人成长将清空";
        openConfirm(player, holder.pageKey(), title, description, "确认后无法恢复");
    }

    private void executeTargetAction(
            Player player,
            CloudTeamMenuHolder holder,
            PlayerMenuState.PendingAction action,
            boolean requireLeader
    ) {
        TeamRecord team = holder.context().team();
        if (requireLeader && !isLeader(holder.context())) {
            messages.send(player, "team.leader-only", Map.of());
            playOutcomeSound(player, false);
            return;
        }
        PlayerMenuState state = state(player.getUniqueId());
        UUID targetUuid = state.pendingTargetUuid();
        String targetName = state.pendingTargetName() == null ? "目标成员" : state.pendingTargetName();
        if (team == null || targetUuid == null) {
            messages.send(player, "team.target-not-member", Map.of());
            return;
        }
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        var future = action == PlayerMenuState.PendingAction.TRANSFER
                ? teamService.transferLeader(team.id(), player.getUniqueId(), targetUuid)
                : teamService.kickMember(team.id(), player.getUniqueId(), targetUuid);
        future.whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
            if (operation.currentPage()) state.clearCreation();
            if (throwable != null) {
                messages.send(player, "general.database-error", Map.of());
            } else if (result.success()) {
                messages.send(player, action == PlayerMenuState.PendingAction.TRANSFER
                                ? "team.transfer-success" : "team.kick-success",
                        Map.of("player", targetName));
                if (action == PlayerMenuState.PendingAction.KICK) {
                    teamHealthService.refresh(targetUuid);
                    if (plugin.teamTaskService() != null) {
                        plugin.teamTaskService().cancelForPlayer(targetUuid);
                    }
                }
                teamPresenceService.refreshCachedTeam(team.id());
                publishTeamSync(team.id(),
                        action == PlayerMenuState.PendingAction.TRANSFER
                                ? "TEAM_UPDATE" : "MEMBER_UPDATE");
            } else {
                sendTeamActionFailure(player, result);
            }
            reopen(player, operation, action == PlayerMenuState.PendingAction.TRANSFER
                    ? "team-main" : "members", "management", Map.of());
        }));
    }

    private void executeTeamAction(
            Player player,
            CloudTeamMenuHolder holder,
            PlayerMenuState.PendingAction action,
            boolean requireLeader
    ) {
        TeamRecord team = holder.context().team();
        if (requireLeader && !isLeader(holder.context())) {
            messages.send(player, "team.leader-only", Map.of());
            playOutcomeSound(player, false);
            return;
        }
        if (team == null) {
            messages.send(player, "general.not-team-member", Map.of());
            return;
        }
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        var future = action == PlayerMenuState.PendingAction.LEAVE
                ? teamService.leaveTeam(team.id(), player.getUniqueId(), player.getName())
                : teamService.disbandTeam(team.id(), player.getUniqueId());
        future = future.whenComplete((result, error) -> {
            if (error == null && result.success() && action == PlayerMenuState.PendingAction.DISBAND) {
                teamRemoved(team.id());
            }
        });
        future.whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
            if (operation.currentPage()) state(player.getUniqueId()).clearCreation();
            if (throwable != null) {
                messages.send(player, "general.database-error", Map.of());
            } else if (result.success()) {
                if (action == PlayerMenuState.PendingAction.LEAVE
                        || action == PlayerMenuState.PendingAction.DISBAND) {
                    state(player.getUniqueId()).resetTeamBrowseFilter();
                }
                messages.send(player, action == PlayerMenuState.PendingAction.LEAVE
                        ? "team.leave-success" : "team.disband-success", Map.of());
                teamHealthService.remove(player);
                if (plugin.teamTaskService() != null) {
                    if (action == PlayerMenuState.PendingAction.DISBAND) {
                        plugin.teamTaskService().cancelForTeam(team.id());
                    } else {
                        plugin.teamTaskService().cancelForPlayer(player.getUniqueId());
                    }
                }
                if (action == PlayerMenuState.PendingAction.DISBAND) {
                    Bukkit.getOnlinePlayers().forEach(online ->
                            teamHealthService.refresh(online.getUniqueId()));
                    teamPresenceService.refreshCachedTeam(team.id());
                    publishTeamSync(team.id(), "TEAM_DISSOLVE");
                } else {
                    teamPresenceService.refreshCachedTeam(team.id());
                    publishTeamSync(team.id(), "MEMBER_UPDATE");
                }
            } else {
                sendTeamActionFailure(player, result);
            }
            reopen(player, operation, "main", null, Map.of());
        }));
    }

    private void toggleSetting(
            Player player,
            CloudTeamMenuHolder holder,
            SettingToggle toggle
    ) {
        TeamRecord team = holder.context().team();
        if (team == null) {
            messages.send(player, "general.not-team-member", Map.of());
            return;
        }
        var old = team.settings();
        var updated = switch (toggle) {
            case FRIENDLY_FIRE -> new com.cloudxmc.cloudteam.model.TeamSettingsSnapshot(
                    old.joinMode(), !old.friendlyFire(), old.teamChat());
            case JOIN_MODE -> new com.cloudxmc.cloudteam.model.TeamSettingsSnapshot(
                    old.joinMode()
                            == com.cloudxmc.cloudteam.model.TeamSettingsSnapshot.JoinMode.APPLICATION
                            ? com.cloudxmc.cloudteam.model.TeamSettingsSnapshot.JoinMode.INVITE
                            : com.cloudxmc.cloudteam.model.TeamSettingsSnapshot.JoinMode.APPLICATION,
                    old.friendlyFire(), old.teamChat());
            case TEAM_CHAT -> new com.cloudxmc.cloudteam.model.TeamSettingsSnapshot(
                    old.joinMode(), old.friendlyFire(), !old.teamChat());
        };
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.updateSettings(team.id(), player.getUniqueId(), updated)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                    } else if (result.success()) {
                        messages.send(player, "team.settings-updated", Map.of());
                        teamPresenceService.refreshCachedTeam(team.id());
                        publishTeamSync(team.id(), "TEAM_UPDATE");
                    } else {
                        sendTeamActionFailure(player, result);
                    }
                    reopen(player, operation, "settings", "management", Map.of());
                }));
    }

    private void toggleRecruiting(
            Player player,
            CloudTeamMenuHolder holder
    ) {
        TeamRecord team = holder.context().team();
        if (team == null) {
            messages.send(player, "general.not-team-member", Map.of());
            return;
        }
        boolean recruiting = !team.recruiting();
        String returnPage = holder.pageKey();
        String returnParent = holder.parentPage();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.updateRecruiting(team.id(), player.getUniqueId(), recruiting)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                            if (throwable != null) {
                                messages.send(player, "general.database-error", Map.of());
                            } else if (result.success()) {
                                messages.send(player, recruiting
                                        ? "team.recruiting-enabled"
                                        : "team.recruiting-disabled", Map.of());
                                teamPresenceService.refreshCachedTeam(team.id());
                                publishTeamSync(team.id(), "TEAM_UPDATE");
                            } else {
                                sendTeamActionFailure(player, result);
                            }
                            reopen(player, operation, returnPage, returnParent, Map.of());
                        }));
    }

    private void upgradeTeamTier(
            Player player,
            CloudTeamMenuHolder holder,
            String targetText
    ) {
        int targetCapacity;
        try {
            targetCapacity = Integer.parseInt(targetText);
        } catch (NumberFormatException exception) {
            messages.send(player, "team-tier.invalid", Map.of());
            return;
        }
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.upgradeTier(player.getUniqueId(), targetCapacity)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                            if (throwable != null) {
                                messages.send(player, "general.database-error", Map.of());
                            } else if (result.success()) {
                                messages.send(player, "team-tier.success", Map.of(
                                        "capacity", String.valueOf(
                                                result.team() == null
                                                        ? targetCapacity
                                                        : result.team().memberLimit()),
                                        "cost", String.valueOf(result.cost())));
                                teamPresenceService.refreshCachedTeam(
                                        result.team().id());
                                publishTeamSync(result.team().id(), "TEAM_UPDATE");
                            } else {
                                messages.send(player, switch (result.status()) {
                                    case NOT_IN_TEAM -> "general.not-team-member";
                                    case NO_PERMISSION -> "team.leader-only";
                                    case INVALID_TIER -> "team-tier.invalid";
                                    case ALREADY_MAX_TIER -> "team-tier.already-max";
                                    case UPGRADE_IN_PROGRESS ->
                                            "team-tier.in-progress";
                                    case ECONOMY_UNAVAILABLE ->
                                            "team-tier.economy-unavailable";
                                    case INSUFFICIENT_FUNDS ->
                                            "team-tier.insufficient-funds";
                                    default -> "general.database-error";
                                }, Map.of(
                                        "cost", String.valueOf(result.cost()),
                                        "balance", String.valueOf(result.balance())));
                            }
                            reopen(player, operation, "team-tier", "management", Map.of());
                        }));
    }

    private void previewHeldLogo(Player player, CloudTeamMenuHolder holder) {
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType().isAir()) {
            state(player.getUniqueId()).pendingLogo(null,
                    messages.plain("team.logo-default-name", Map.of()));
        } else {
            ItemStack preview = TeamLogoRenderer.appearanceOnly(held);
            state(player.getUniqueId()).pendingLogo(encodeItem(preview), itemName(held));
        }
        messages.send(player, "team.logo-preview", Map.of());
        open(player, "logo", holder.parentPage(), Map.of());
    }



    private void confirmLogo(Player player, CloudTeamMenuHolder holder) {
        TeamRecord team = holder.context().team();
        PlayerMenuState state = state(player.getUniqueId());
        if (team == null) {
            messages.send(player, "general.not-team-member", Map.of());
            return;
        }
        if (!state.logoPreviewSet()) {
            messages.send(player, "team.logo-preview", Map.of());
            return;
        }
        String data = state.pendingLogoData();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.updateLogo(team.id(), player.getUniqueId(), data)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                    } else if (result.success()) {
                        if (operation.currentPage()) state.clearLogoPreview();
                        messages.send(player, "team.logo-updated", Map.of());
                        publishTeamSync(team.id(), "TEAM_UPDATE");
                    } else {
                        sendTeamActionFailure(player, result);
                    }
                    reopen(player, operation, "logo", "management", Map.of());
                }));
    }

    private void renderLogoPreview(
            Player viewer,
            Inventory inventory,
            MenuContext context,
            PlayerMenuState state
    ) {
        String data = state.logoPreviewSet()
                ? state.pendingLogoData()
                : context.team() == null ? null : context.team().logoData();
        inventory.setItem(4, TeamLogoRenderer.create(data, context.team() == null
                ? context.playerUuid() : context.team().creatorUuid()));
        if (data == null || data.isBlank()) TeamLogoRenderer.requestDefaultSkin(viewer, inventory, 4,
                context.team() == null ? context.playerUuid() : context.team().creatorUuid(),
                context.team() == null ? context.playerName() : context.team().creatorName());
    }

    private String encodeItem(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    private String itemName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || meta.displayName() == null) {
            return item.getType().name();
        }
        return PlainTextComponentSerializer.plainText().serialize(meta.displayName());
    }

    private void sendTeamActionFailure(
            Player player,
            com.cloudxmc.cloudteam.model.TeamActionResult result
    ) {
        playOutcomeSound(player, false);
        String key = switch (result.status()) {
            case NOT_IN_TEAM -> "general.not-team-member";
            case NO_PERMISSION -> "team.no-permission";
            case TARGET_NOT_MEMBER -> "team.target-not-member";
            case TARGET_ALREADY_IN_TEAM -> "team.already-in-team";
            case TEAM_FULL -> "team.team-full";
            case DUPLICATE_PENDING -> "team.duplicate-pending";
            case RECRUITING_CLOSED -> "team.recruiting-closed";
            case NOT_FOUND -> "team.not-found";
            case EXPIRED -> "team.expired";
            case NAME_DUPLICATE -> "create.name-duplicate";
            case INVALID_NAME -> "create.name-invalid-format";
            case PROFESSION_REQUIRED -> "profession.required";
            case LEADER_CANNOT_LEAVE -> "team.leader-cannot-leave";
            case INVALID_TARGET -> "team.invalid-target";
            case INVALID_TIER -> "team-tier.invalid";
            case COOLDOWN -> "team.membership-cooldown";
            case STORAGE_ERROR, SUCCESS -> "general.database-error";
        };
        Map<String, String> replacements = result.status()
                == com.cloudxmc.cloudteam.model.TeamActionResult.Status.COOLDOWN
                ? Map.of("time", cooldownText(parseLong(result.detail())))
                : Map.of();
        messages.send(player, key, replacements);
    }

    private long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            return 0L;
        }
    }

    private String cooldownText(long remainingMillis) {
        long minutes = Math.max(1L, (remainingMillis + 59_999L) / 60_000L);
        return minutes + " 分钟";
    }

    private void handleCreationResult(Player player, TeamOperationResult result, MenuOperationGuard operation) {
        PlayerMenuState state = state(player.getUniqueId());
        switch (result.status()) {
            case SUCCESS -> {
                if (operation.currentPage()) state.clearCreation();
                plugin.teamBroadcastService().announceCreated(
                        result.team(), player.getName());
                teamHealthService.refresh(player.getUniqueId());
                teamPresenceService.refresh(player.getUniqueId(), player.getName());
                publishTeamSync(result.team().id(), "TEAM_UPDATE");
                reopen(player, operation, "team-main", "main", Map.of());
            }
            case INSUFFICIENT_FUNDS -> messages.send(player, "create.insufficient-funds", Map.of(
                    "cost", String.valueOf(result.cost()),
                    "balance", String.valueOf(result.balance())));
            case COOLDOWN -> messages.send(
                    player,
                    "team.membership-cooldown",
                    Map.of("time", cooldownText(result.cooldownMillis())));
            case ECONOMY_UNAVAILABLE -> messages.send(
                    player, "create.economy-unavailable", Map.of());
            case NAME_DUPLICATE -> messages.send(player, "create.name-duplicate", Map.of());
            case ALREADY_IN_TEAM -> messages.send(player, "create.already-in-team", Map.of());
            case PROFESSION_REQUIRED -> {
                messages.send(player, "profession.required", Map.of());
                reopen(player, operation, "profession-select", "main", Map.of());
            }
            case CREATION_IN_PROGRESS -> messages.send(
                    player, "general.player-not-ready", Map.of());
            case INVALID_NAME, INVALID_TIER -> messages.send(
                    player, "create.choose-capacity-first", Map.of());
            default -> messages.send(player, "general.database-error", Map.of());
        }
        if (result.status() != TeamOperationResult.Status.SUCCESS
                && result.status() != TeamOperationResult.Status.PROFESSION_REQUIRED) {
            reopen(player, operation, "create", "team-main", Map.of());
        }
    }

    private void checkIn(Player player, CloudTeamMenuHolder holder) {
        UUID playerUuid = player.getUniqueId();
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        teamService.checkIn(playerUuid).whenComplete((result, throwable) ->
                completeOperation(player, operation, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                        return;
                    }
                    switch (result.status()) {
                        case SUCCESS -> {
                            if (plugin.teamTaskService() != null) {
                                plugin.teamTaskService().addProgress(
                                        playerUuid, TeamTaskType.CHECKIN, 1L);
                            }
                            messages.send(player, "checkin.success", Map.of(
                                    "progress", String.valueOf(result.progress()),
                                    "level", String.valueOf(result.newLevel())));
                            if (result.newLevel() > result.oldLevel()) {
                                if (holder.context().team() != null) {
                                    teamHealthService.refreshTeam(
                                            holder.context().team().id());
                                    teamPresenceService.refreshCachedTeam(
                                            holder.context().team().id());
                                }
                                publishTeamSync(
                                        holder.context().team().id(), "TEAM_UPDATE");
                            }
                        }
                        case ALREADY_CHECKED_IN -> messages.send(
                                player, "checkin.already-checked-in", Map.of());
                        case NOT_IN_TEAM -> messages.send(
                                player, "general.not-team-member", Map.of());
                        case PROGRESSION_DISABLED -> messages.send(
                                player, "checkin.progression-disabled", Map.of());
                        case STORAGE_ERROR -> messages.send(
                                player, "general.database-error", Map.of());
                    }
                    reopen(player, operation, "team-checkin", holder.parentPage(), Map.of());
                }));
    }

    private void acceptTeamTask(Player player, String typeId) {
        TeamTaskType type = TeamTaskType.byId(typeId).orElse(null);
        if (type == null) {
            messages.send(player, "team-task.invalid", Map.of());
            return;
        }
        if (plugin.teamTaskService() == null) {
            messages.send(player, "general.database-loading", Map.of());
            return;
        }
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        plugin.teamTaskService().accept(player, type)
                .whenComplete((result, throwable) -> completeOperation(player, operation, () -> {
                    if (throwable != null
                            || result.status()
                            == com.cloudxmc.cloudteam.service.TeamTaskService.AcceptStatus.STORAGE_ERROR) {
                        messages.send(player, "general.database-error", Map.of());
                        reopen(player, operation, "team-tasks", "team-task-hub", Map.of());
                        return;
                    }
                    switch (result.status()) {
                        case SUCCESS -> {
                            plugin.teamTaskService().showTask(player, result.task());
                            messages.send(player,
                                    "team-task.accepted", Map.of(
                                            "task", plugin.professionTasks()
                                                    .definition(result.task().type()).name()));
                        }
                        case ALREADY_ACTIVE -> {
                            messages.send(player, "team-task.already-active", Map.of());
                            reopen(player, operation, "team-tasks", "team-task-hub", Map.of());
                        }
                        case NOT_IN_TEAM -> {
                            messages.send(player, "general.not-team-member", Map.of());
                            reopen(player, operation, "main", null, Map.of());
                        }
                        case STORAGE_ERROR -> {
                            messages.send(player, "general.database-error", Map.of());
                            reopen(player, operation, "team-tasks", "team-task-hub", Map.of());
                        }
                        case SIDEBAR_UNAVAILABLE -> {
                            messages.send(player, "team-task.sidebar-unavailable", Map.of());
                            reopen(player, operation, "team-tasks", "team-task-hub", Map.of());
                        }
                        case WRONG_PROFESSION, DAILY_COMPLETED, DISABLED -> {
                            String key = switch (result.status()) {
                                case WRONG_PROFESSION -> "team-task.wrong-profession";
                                case DAILY_COMPLETED -> "team-task.daily-completed";
                                default -> "team-task.disabled";
                            };
                            messages.send(player, key, Map.of());
                            reopen(player, operation, "team-tasks", "team-task-hub", Map.of());
                        }
                        case SESSION_CLOSED -> { }
                    }
                }));
    }

    private void requestTaskAbandon(Player player) {
        if (plugin.teamTaskService() == null
                || plugin.teamTaskService().activeTask(player.getUniqueId()) == null) {
            messages.send(player, "team-task.none", Map.of());
            playOutcomeSound(player, false);
            return;
        }
        TeamTaskRecord task =
                plugin.teamTaskService().activeTask(player.getUniqueId());
        if (task == null) return;
        state(player.getUniqueId()).pendingTaskId(task.id());
        state(player.getUniqueId()).pendingAction(
                PlayerMenuState.PendingAction.ABANDON_TASK);
        openConfirm(
                player,
                "team-tasks",
                "放弃团队任务",
                "当前任务：" + task.type().displayName(),
                "放弃后当前进度会被清空，可重新接受其他任务");
    }

    private void executeTaskAbandon(Player player) {
        PlayerMenuState state = state(player.getUniqueId());
        UUID taskId = state.pendingTaskId();
        state.clearCreation();
        player.closeInventory();
        MenuOperationGuard operation = MenuOperationGuard.capture(state(player.getUniqueId()));
        plugin.teamTaskService().abandonActive(player.getUniqueId(), taskId)
                .whenComplete((removed, throwable) -> completeOperation(player, operation, () -> {
                            if (operation.currentPage()) state(player.getUniqueId()).clearCreation();
                            if (throwable != null) {
                                messages.send(player, "general.database-error", Map.of());
                            } else if (Boolean.TRUE.equals(removed)) {
                                messages.send(player, "team-task.abandoned", Map.of());
                            } else {
                                messages.send(player, "team-task.none", Map.of());
                            }
                            reopen(player, operation, "team-tasks", "team-task-hub", Map.of());
                        }));
    }

    private String formatRemaining(long millis) {
        long seconds = Math.max(0L, (millis + 999L) / 1000L);
        return String.format("%02d:%02d", seconds / 60L, seconds % 60L);
    }

    private void sendNameFailure(Player player, TeamNameValidator.ValidationResult validation) {
        playOutcomeSound(player, false);
        switch (validation.failure()) {
            case TOO_SHORT -> messages.send(player, "create.name-too-short", Map.of(
                    "min", validation.detail() == null ? "2" : validation.detail()));
            case TOO_LONG -> messages.send(player, "create.name-too-long", Map.of(
                    "max", validation.detail() == null ? "6" : validation.detail()));
            case BLOCKED_CHARACTER -> messages.send(
                    player, "create.name-blocked-character", Map.of(
                            "character", escape(validation.detail())));
            case BANNED_WORD -> messages.send(player, "create.name-banned-word", Map.of());
            case BOLD_NOT_ALLOWED -> messages.send(player, "create.name-bold-not-allowed", Map.of());
            case INVALID_FORMAT -> messages.send(
                    player, "create.name-invalid-format", Map.of());
            default -> messages.send(player, "create.name-invalid-format", Map.of());
        }
    }

    private enum SettingToggle {
        FRIENDLY_FIRE,
        JOIN_MODE,
        TEAM_CHAT
    }

    private enum TextInputType {
        NOTICE,
        DESCRIPTION,
        RENAME
    }

    private String escape(String text) {
        return MINI_MESSAGE.escapeTags(text == null ? "" : text);
    }

    private void publishTeamSync(UUID teamId, String type) {
        if (plugin.teamSyncService() != null) {
            plugin.teamSyncService().publishTeamUpdate(teamId, type, "");
        }
    }
}
