package com.cloudxmc.cloudteam.command;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.CheckinResult;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamOperationResult;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Map;

public final class TeamCommand implements CommandExecutor {

    private final CloudTeamPlugin plugin;

    public TeamCommand(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || "menu".equalsIgnoreCase(args[0])) {
            return menu(sender, args);
        }
        return switch (args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "create" -> create(sender, args);
            case "profession" -> profession(sender, args);
            case "checkin" -> checkin(sender);
            case "reload" -> reload(sender);
            case "help" -> help(sender);
            default -> help(sender);
        };
    }

    private boolean menu(CommandSender sender, String[] args) {
        if (plugin.menuService() == null) {
            plugin.messages().send(sender, "general.database-loading", Map.of());
            return true;
        }
        Player target;
        if (args.length >= 2) {
            if (!sender.hasPermission("cloudteam.menu.others")) {
                plugin.messages().send(sender, "general.no-permission", Map.of());
                return true;
            }
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                plugin.messages().send(sender, "general.player-not-found", Map.of(
                        "player", args[1]));
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        Player finalTarget = target;
        SchedulerUtil.runAtEntity(target, () -> {
            plugin.menuService().open(finalTarget, "main");
            if (sender != target && sender instanceof Player) {
                plugin.messages().send(sender, "menu.admin-opened", Map.of(
                        "player", finalTarget.getName()));
            }
        });
        return true;
    }

    private boolean create(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (!player.hasPermission("cloudteam.create")) {
            plugin.messages().send(player, "general.no-permission", Map.of());
            return true;
        }
        if (args.length < 3) {
            player.sendMessage(plugin.messages().component("create.choose-capacity-first", Map.of()));
            return true;
        }
        int capacity;
        try {
            capacity = Integer.parseInt(args[1]);
        } catch (NumberFormatException exception) {
            plugin.messages().send(player, "create.choose-capacity-first", Map.of());
            return true;
        }
        String teamName = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        var validation = plugin.teamService().validateName(teamName);
        if (!validation.valid()) {
            plugin.messages().send(player, "create.name-invalid-format", Map.of());
            return true;
        }
        plugin.teamService().createTeam(
                        player.getUniqueId(), player.getName(), capacity, teamName)
                .whenComplete((result, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                        return;
                    }
                    handleCreationResult(player, result);
                }));
        return true;
    }

    private boolean profession(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (args.length < 2) {
            plugin.messages().send(player, "profession.invalid", Map.of(
                    "profession", ""));
            return true;
        }
        ProfessionType profession = ProfessionType.byId(args[1]).orElse(null);
        if (profession == null) {
            plugin.messages().send(player, "profession.invalid", Map.of(
                    "profession", args[1]));
            return true;
        }
        plugin.teamService().saveProfession(
                        player.getUniqueId(), player.getName(), profession)
                .whenComplete((profile, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                    } else {
                        plugin.messages().send(player, "profession.selected", Map.of(
                                "profession", profession.displayName()));
                    }
                }));
        return true;
    }

    private boolean checkin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (!player.hasPermission("cloudteam.checkin")) {
            plugin.messages().send(player, "general.no-permission", Map.of());
            return true;
        }
        plugin.teamService().checkIn(player.getUniqueId())
                .whenComplete((result, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                        return;
                    }
                    switch (result.status()) {
                        case SUCCESS -> plugin.messages().send(player, "checkin.success", Map.of(
                                "progress", String.valueOf(result.progress()),
                                "level", String.valueOf(result.newLevel())));
                        case ALREADY_CHECKED_IN -> plugin.messages().send(
                                player, "checkin.already-checked-in", Map.of());
                        case NOT_IN_TEAM -> plugin.messages().send(
                                player, "general.not-team-member", Map.of());
                        case PROGRESSION_DISABLED -> plugin.messages().send(
                                player, "checkin.progression-disabled", Map.of());
                        case STORAGE_ERROR -> plugin.messages().send(
                                player, "general.database-error", Map.of());
                    }
                }));
        return true;
    }

    private boolean reload(CommandSender sender) {
        if (!sender.hasPermission("cloudteam.admin")) {
            plugin.messages().send(sender, "general.no-permission", Map.of());
            return true;
        }
        SchedulerUtil.runAsync(() -> {
            plugin.reloadAll();
            if (sender instanceof Player player) {
                SchedulerUtil.runAtEntity(player,
                        () -> plugin.messages().send(player,
                                "general.reload-success", Map.of()));
            } else {
                plugin.messages().send(sender, "general.reload-success", Map.of());
            }
        });
        return true;
    }

    private boolean help(CommandSender sender) {
        sender.sendMessage(plugin.messages().component("general.command-header", Map.of()));
        sender.sendMessage(net.kyori.adventure.text.Component.text("/cloudteam menu [玩家]"));
        sender.sendMessage(net.kyori.adventure.text.Component.text("/cloudteam create <3|4|5> <队名>"));
        sender.sendMessage(net.kyori.adventure.text.Component.text("/cloudteam profession <职业ID>"));
        sender.sendMessage(net.kyori.adventure.text.Component.text("/cloudteam checkin"));
        sender.sendMessage(net.kyori.adventure.text.Component.text("/cloudteam reload"));
        return true;
    }

    private void handleCreationResult(Player player, TeamOperationResult result) {
        switch (result.status()) {
            case SUCCESS -> plugin.messages().send(player, "create.success", Map.of(
                    "team_name", result.team().name(),
                    "capacity", String.valueOf(result.team().memberLimit())));
            case NAME_DUPLICATE -> plugin.messages().send(player, "create.name-duplicate", Map.of());
            case ALREADY_IN_TEAM -> plugin.messages().send(player, "create.already-in-team", Map.of());
            case ECONOMY_UNAVAILABLE -> plugin.messages().send(
                    player, "create.economy-unavailable", Map.of());
            case PROFESSION_REQUIRED -> plugin.messages().send(
                    player, "profession.required", Map.of());
            case INSUFFICIENT_FUNDS -> plugin.messages().send(
                    player, "create.insufficient-funds", Map.of(
                            "cost", String.valueOf(result.cost()),
                            "balance", String.valueOf(result.balance())));
            default -> plugin.messages().send(player, "general.database-error", Map.of());
        }
    }
}
