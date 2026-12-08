package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CheckinSettings;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.config.MessageService;
import com.cloudxmc.cloudteam.economy.TeamEconomy;
import com.cloudxmc.cloudteam.model.CheckinResult;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamOperationResult;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.service.LuckPermsService;
import com.cloudxmc.cloudteam.service.PlayerSnapshot;
import com.cloudxmc.cloudteam.service.TeamService;
import com.cloudxmc.cloudteam.service.TeamNameValidator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MenuService {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final CloudTeamPlugin plugin;
    private final MenuConfigService menuConfig;
    private final MenuPlaceholderService placeholders;
    private final MessageService messages;
    private final TeamService teamService;
    private final TeamEconomy economy;
    private final LuckPermsService luckPerms;
    private final CreationSettings creationSettings;
    private final CheckinSettings checkinSettings;
    private final ConcurrentHashMap<UUID, PlayerMenuState> states = new ConcurrentHashMap<>();

    public MenuService(
            CloudTeamPlugin plugin,
            MenuConfigService menuConfig,
            MessageService messages,
            TeamService teamService,
            TeamEconomy economy,
            LuckPermsService luckPerms,
            CreationSettings creationSettings,
            CheckinSettings checkinSettings
    ) {
        this.plugin = plugin;
        this.menuConfig = menuConfig;
        this.messages = messages;
        this.teamService = teamService;
        this.economy = economy;
        this.luckPerms = luckPerms;
        this.creationSettings = creationSettings;
        this.checkinSettings = checkinSettings;
        this.placeholders = new MenuPlaceholderService(creationSettings, checkinSettings, teamService);
    }

    public PlayerMenuState state(UUID playerUuid) {
        return states.computeIfAbsent(playerUuid, ignored -> new PlayerMenuState());
    }

    public void clearState(UUID playerUuid) {
        states.remove(playerUuid);
    }

    public void open(Player player, String pageKey) {
        open(player, pageKey, null, Map.of());
    }

    public void open(Player player, String pageKey, String parentPage, Map<String, String> extra) {
        UUID playerUuid = player.getUniqueId();
        String playerName = player.getName();
        teamService.loadSnapshot(playerUuid, playerName).whenComplete((snapshot, throwable) -> {
            if (throwable != null) {
                SchedulerUtil.runAtEntity(player,
                        () -> messages.send(player, "general.database-error", Map.of()));
                return;
            }
            double balance = economy.available()
                    ? economy.balance(Bukkit.getOfflinePlayer(playerUuid))
                    : 0.0D;
            String group = luckPerms.primaryGroup(playerUuid);
            SchedulerUtil.runAtEntity(player, () -> {
                Player online = Bukkit.getPlayer(playerUuid);
                if (online == null) return;
                render(online, pageKey, parentPage, snapshot, Math.max(0.0D, balance), group, extra);
            });
        });
    }

    public void openConfirm(Player player, String parentPage, String title, String description,
                            String warning) {
        open(player, "confirm", parentPage, Map.of(
                "confirm_title", title,
                "confirm_description", description,
                "confirm_warning", warning));
    }

    public void handleAction(Player player, CloudTeamMenuHolder holder, String action) {
        if (action == null || action.isBlank() || "NONE".equalsIgnoreCase(action)) return;
        String actionName = action;
        String argument = "";
        int separator = action.indexOf(':');
        if (separator >= 0) {
            actionName = action.substring(0, separator);
            argument = action.substring(separator + 1);
        }
        switch (actionName) {
            case "CLOSE" -> player.closeInventory();
            case "BACK" -> {
                if (holder.parentPage() == null) player.closeInventory();
                else open(player, holder.parentPage(), null, Map.of());
            }
            case "CANCEL_PENDING_ACTION" -> {
                state(player.getUniqueId()).clearCreation();
                open(player, "main", null, Map.of());
            }
            case "OPEN_MY_TEAM_OR_CREATE" -> {
                if (holder.context().team() != null) {
                    open(player, "team-main", "main", Map.of());
                } else if (holder.context().profile().profession() == null) {
                    open(player, "profession-select", "main", Map.of());
                } else {
                    open(player, "create", "main", Map.of());
                }
            }
            case "OPEN_CREATE" -> open(player, "create", holder.pageKey(), Map.of());
            case "OPEN_TEAM_VIEW" -> open(player, "team-view", holder.pageKey(), Map.of());
            case "OPEN_INVITATIONS" -> open(player, "invitations", holder.pageKey(), Map.of());
            case "OPEN_PROFESSIONS" -> open(player, "professions", holder.pageKey(), Map.of());
            case "OPEN_MEMBERS" -> open(player, "members", holder.pageKey(), Map.of());
            case "OPEN_MEMBER_MANAGE" -> open(player, "member-manage", holder.pageKey(), Map.of());
            case "OPEN_INVITE_PLAYER" -> open(player, "invite-player", holder.pageKey(), Map.of());
            case "OPEN_APPLICATIONS" -> open(player, "applications", holder.pageKey(), Map.of());
            case "OPEN_NOTICE" -> open(player, "notice", holder.pageKey(), Map.of());
            case "OPEN_TEAM_LOGS" -> open(player, "logs", holder.pageKey(), Map.of());
            case "OPEN_TEAM_LEVEL" -> open(player, "team-level", holder.pageKey(), Map.of());
            case "OPEN_TEAM_DETAILS" -> open(player, "team-details", holder.pageKey(), Map.of());
            case "OPEN_TEAM_MANAGEMENT" -> open(player, "management", holder.pageKey(), Map.of());
            case "OPEN_TEAM_CHECKIN" -> open(player, "team-checkin", holder.pageKey(), Map.of());
            case "OPEN_SETTINGS" -> open(player, "settings", holder.pageKey(), Map.of());
            case "OPEN_LOGO" -> open(player, "logo", holder.pageKey(), Map.of());
            case "OPEN_HELP" -> open(player, "help", holder.pageKey(), Map.of());
            case "SELECT_PROFESSION" -> selectProfession(player, argument, holder.pageKey());
            case "CONFIRM_PROFESSION" -> confirmProfession(player, holder);
            case "SELECT_TEAM_CAPACITY" -> selectCapacity(player, argument, holder.pageKey());
            case "INPUT_TEAM_NAME" -> beginTeamNameInput(player, holder);
            case "CONFIRM_PENDING_ACTION" -> confirmTeamCreation(player, holder);
            case "TEAM_CHECKIN" -> checkIn(player, holder.pageKey());
            default -> messages.send(player, "menu.unsupported-action", Map.of(
                    "action", escape(action)));
        }
    }

    public void submitTeamName(Player player, String input) {
        PlayerMenuState state = state(player.getUniqueId());
        if (state.inputMode() != PlayerMenuState.InputMode.TEAM_NAME) return;
        state.clearInput();
        if ("T".equalsIgnoreCase(input)) {
            messages.send(player, "create.name-cancelled", Map.of());
            open(player, "create", "profession-confirm", Map.of());
            return;
        }
        var validation = teamService.validateName(input);
        if (!validation.valid()) {
            sendNameFailure(player, validation);
            open(player, "create", "profession-confirm", Map.of());
            return;
        }
        if (state.pendingCapacity() <= 0) {
            messages.send(player, "create.choose-capacity-first", Map.of());
            open(player, "create", "profession-confirm", Map.of());
            return;
        }
        state.pendingTeamName(validation.displayName());
        state.creationExpiresAt(Instant.now().plusSeconds(
                creationSettings.confirmationTimeoutSeconds()));
        TeamTier tier = creationSettings.tier(state.pendingCapacity());
        long cost = tier == null ? 0L : tier.cost();
        openConfirm(
                player,
                "create",
                "创建 " + state.pendingCapacity() + " 人团队",
                "团队名称：" + validation.plainText(),
                "将扣除 " + cost + " 金币并创建团队");
    }

    private void render(Player player, String pageKey, String parentPage, PlayerSnapshot snapshot,
                        double balance, String group, Map<String, String> extra) {
        MenuDefinition definition = menuConfig.menu(pageKey);
        if (definition == null) {
            messages.send(player, "menu.unavailable", Map.of("menu", escape(pageKey)));
            return;
        }
        PlayerMenuState state = state(player.getUniqueId());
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
                extra);
        CloudTeamMenuHolder holder = new CloudTeamMenuHolder(pageKey, parentPage, context);
        Component title = decoration(MINI_MESSAGE.deserialize(
                placeholders.resolve(definition.title(), context)));
        Inventory inventory = Bukkit.createInventory(holder, definition.size(), title);
        holder.inventory(inventory);
        fill(inventory, definition, context);
        for (Map.Entry<Integer, MenuItemDefinition> entry : definition.itemsBySlot().entrySet()) {
            inventory.setItem(entry.getKey(), item(entry.getValue(), context));
        }
        player.openInventory(inventory);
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
        ItemStack stack = baseItem(definition.material());
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        meta.displayName(decoration(MINI_MESSAGE.deserialize(
                placeholders.resolve(definition.displayName(), context))));
        List<Component> lore = new ArrayList<>();
        for (String line : definition.lore()) {
            lore.add(decoration(MINI_MESSAGE.deserialize(
                    placeholders.resolve(line, context))));
        }
        meta.lore(lore);
        if (definition.customModelData() > 0) {
            meta.setCustomModelData(definition.customModelData());
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        stack.setItemMeta(meta);
        return stack;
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
        teamService.saveProfession(
                        player.getUniqueId(), player.getName(), profession)
                .whenComplete((profile, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                        return;
                    }
                    messages.send(player, "profession.selected", Map.of(
                            "profession", profession.displayName()));
                    open(player, "create", holder.pageKey(), Map.of());
                }));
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
        state.pendingCapacity(capacity);
        state.creationExpiresAt(Instant.now().plusSeconds(
                creationSettings.confirmationTimeoutSeconds()));
        messages.send(player, "create.capacity-selected", Map.of(
                "capacity", String.valueOf(capacity),
                "cost", String.valueOf(tier.cost())));
        open(player, "create", parent, Map.of());
    }

    private void beginTeamNameInput(Player player, CloudTeamMenuHolder holder) {
        if (!"create".equals(holder.pageKey())) {
            messages.send(player, "menu.unsupported-action", Map.of(
                    "action", "INPUT_TEAM_NAME"));
            return;
        }
        PlayerMenuState state = state(player.getUniqueId());
        if (state.pendingCapacity() <= 0) {
            messages.send(player, "create.choose-capacity-first", Map.of());
            return;
        }
        state.inputMode(PlayerMenuState.InputMode.TEAM_NAME);
        player.closeInventory();
        messages.send(player, "create.input-name", Map.of());
    }

    private void confirmTeamCreation(Player player, CloudTeamMenuHolder holder) {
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
        teamService.createTeam(playerUuid, playerName, capacity, name)
                .whenComplete((result, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                        return;
                    }
                    handleCreationResult(player, result);
                }));
    }

    private void handleCreationResult(Player player, TeamOperationResult result) {
        PlayerMenuState state = state(player.getUniqueId());
        switch (result.status()) {
            case SUCCESS -> {
                state.clearCreation();
                messages.send(player, "create.success", Map.of(
                        "team_name", result.team().name(),
                        "capacity", String.valueOf(result.team().memberLimit())));
                open(player, "team-main", "main", Map.of());
            }
            case INSUFFICIENT_FUNDS -> messages.send(player, "create.insufficient-funds", Map.of(
                    "cost", String.valueOf(result.cost()),
                    "balance", String.valueOf(result.balance())));
            case ECONOMY_UNAVAILABLE -> messages.send(
                    player, "create.economy-unavailable", Map.of());
            case NAME_DUPLICATE -> messages.send(player, "create.name-duplicate", Map.of());
            case ALREADY_IN_TEAM -> messages.send(player, "create.already-in-team", Map.of());
            case PROFESSION_REQUIRED -> {
                messages.send(player, "profession.required", Map.of());
                open(player, "profession-select", "main", Map.of());
            }
            case CREATION_IN_PROGRESS -> messages.send(
                    player, "general.player-not-ready", Map.of());
            case INVALID_NAME, INVALID_TIER -> messages.send(
                    player, "create.choose-capacity-first", Map.of());
            default -> messages.send(player, "general.database-error", Map.of());
        }
        if (result.status() != TeamOperationResult.Status.SUCCESS
                && result.status() != TeamOperationResult.Status.PROFESSION_REQUIRED) {
            open(player, "create", "team-main", Map.of());
        }
    }

    private void checkIn(Player player, String parent) {
        UUID playerUuid = player.getUniqueId();
        player.closeInventory();
        teamService.checkIn(playerUuid).whenComplete((result, throwable) ->
                SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        messages.send(player, "general.database-error", Map.of());
                        return;
                    }
                    switch (result.status()) {
                        case SUCCESS -> {
                            messages.send(player, "checkin.success", Map.of(
                                    "progress", String.valueOf(result.progress()),
                                    "level", String.valueOf(result.newLevel())));
                            if (result.newLevel() > result.oldLevel()) {
                                messages.send(player, "checkin.level-up", Map.of(
                                        "team", player.getName(),
                                        "level", String.valueOf(result.newLevel())));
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
                    open(player, "team-checkin", parent, Map.of());
                }));
    }

    private void sendNameFailure(Player player, TeamNameValidator.ValidationResult validation) {
        switch (validation.failure()) {
            case TOO_SHORT -> messages.send(player, "create.name-too-short", Map.of(
                    "min", "2"));
            case TOO_LONG -> messages.send(player, "create.name-too-long", Map.of(
                    "max", "6"));
            case BLOCKED_CHARACTER -> messages.send(
                    player, "create.name-blocked-character", Map.of(
                            "character", escape(validation.detail())));
            case BANNED_WORD -> messages.send(player, "create.name-banned-word", Map.of());
            case INVALID_FORMAT -> messages.send(
                    player, "create.name-invalid-format", Map.of());
            default -> messages.send(player, "create.name-invalid-format", Map.of());
        }
    }

    private String escape(String text) {
        return MINI_MESSAGE.escapeTags(text == null ? "" : text);
    }
}
