package com.cloudxmc.cloudteam.command;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.CheckinResult;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamActionResult;
import com.cloudxmc.cloudteam.model.TeamApplication;
import com.cloudxmc.cloudteam.model.TeamInvitation;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamOperationResult;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class TeamCommand implements CommandExecutor {

    private final CloudTeamPlugin plugin;

    public TeamCommand(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!PermissionUtil.canUse(sender)) {
            plugin.messages().send(sender, "general.no-permission", Map.of());
            return true;
        }
        if (sender instanceof Player player && plugin.commandRateLimiter() != null) {
            var decision = plugin.commandRateLimiter().accept(player.getUniqueId(),
                    java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), PermissionUtil.isAdmin(player));
            if (!decision.allowed()) {
                if (decision.notifyPlayer()) plugin.messages().send(player, "general.command-too-fast", Map.of(
                        "seconds", String.valueOf(Math.max(1L, (decision.waitMillis() + 999L) / 1000L))));
                return true;
            }
        }
        if (args.length == 0 || "menu".equalsIgnoreCase(args[0])) {
            return menu(sender, args);
        }
        if (plugin.updatePrepared() && !"admin".equalsIgnoreCase(args[0])) {
            plugin.messages().send(sender, "admin.update-prepared", Map.of());
            return true;
        }
        return switch (args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "admin" -> new TeamAdminCommand(plugin).execute(sender, args);
            case "create" -> create(sender, args);
            case "profession" -> profession(sender, args);
            case "checkin" -> checkin(sender);
            case "chat" -> toggleTeamChat(sender);
            case "spy" -> new ChatSpyCommand(plugin).execute(sender, args);
            case "invite" -> invite(sender, args);
            case "apply" -> apply(sender, args);
            case "accept" -> acceptInvitation(sender, args, true);
            case "decline" -> acceptInvitation(sender, args, false);
            case "approve" -> resolveApplication(sender, args, true);
            case "reject" -> resolveApplication(sender, args, false);
            case "transfer" -> transfer(sender, args);
            case "kick" -> kick(sender, args);
            case "leave" -> leave(sender);
            case "disband" -> disband(sender, args);
            case "notice" -> updateNotice(sender, args);
            case "description" -> updateDescription(sender, args);
            case "holo" -> hologram(sender, args);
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
            if (!PermissionUtil.isAdmin(sender)) {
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
            if (sender != finalTarget && sender instanceof Player administrator) {
                String targetName = finalTarget.getName();
                SchedulerUtil.runAtEntity(administrator, () -> {
                    if (administrator.isOnline()) plugin.messages().send(administrator,
                            "menu.admin-opened", Map.of("player", targetName));
                });
            }
        });
        return true;
    }

    private boolean create(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (!PermissionUtil.canUse(player)) {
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
        plugin.teamService().findTeam(player.getUniqueId()).whenComplete((team, error) -> SchedulerUtil.runAtEntity(player, () -> {
            if (!player.isOnline() || plugin.updatePrepared()) return;
            if (error != null) { plugin.messages().send(player, "general.database-error", Map.of()); return; }
            if (team.isPresent()) {
                plugin.menuService().open(player, "profession-detail", "professions", Map.of("profession", profession.id()));
                return;
            }
            saveInitialProfession(player, profession);
        }));
        return true;
    }

    private void saveInitialProfession(Player player, ProfessionType profession) {
        plugin.teamService().saveProfession(
                        player.getUniqueId(), player.getName(), profession)
                .whenComplete((profile, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                    } else {
                        plugin.messages().send(player, "profession.selected", Map.of(
                                "profession", profession.displayName()));
                        plugin.professionProgressionService().setSelected(
                                player.getUniqueId(), profession);
                    }
                }));
    }

    private boolean checkin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (!PermissionUtil.canUse(player)) {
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
                        case SUCCESS -> {
                            if (plugin.teamTaskService() != null) {
                                plugin.teamTaskService().addProgress(
                                        player.getUniqueId(),
                                        TeamTaskType.CHECKIN, 1L);
                            }
                            plugin.messages().send(player, "checkin.success", Map.of(
                                    "progress", String.valueOf(result.progress()),
                                    "level", String.valueOf(result.newLevel())));
                            plugin.teamHealthService().refresh(player.getUniqueId());
                            var membership = plugin.teamPresenceService().membership(
                                    player.getUniqueId());
                            if (membership != null) {
                                if (result.newLevel() > result.oldLevel()) {
                                    plugin.teamHealthService().refreshTeam(
                                            membership.teamId());
                                }
                                plugin.teamPresenceService().refreshCachedTeam(
                                        membership.teamId());
                            }
                        }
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

    private boolean toggleTeamChat(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        var membership = plugin.teamPresenceService().membership(player.getUniqueId());
        if (membership == null) {
            plugin.messages().send(player, "general.not-team-member", Map.of());
            return true;
        }
        if (!membership.teamChatEnabled()) {
            plugin.messages().send(player, "team.chat-unavailable", Map.of());
            return true;
        }
        boolean enabled = !plugin.teamPresenceService().personalTeamChat(
                player.getUniqueId());
        plugin.teamPresenceService().personalTeamChat(player.getUniqueId(), enabled);
        plugin.messages().send(player,
                enabled ? "team.chat-enabled" : "team.chat-disabled", Map.of());
        return true;
    }

    private boolean invite(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (args.length < 2) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam invite <在线玩家>"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            plugin.messages().send(player, "general.player-not-found", Map.of(
                    "player", args[1]));
            return true;
        }
        queryTeam(player, team -> plugin.teamService().invite(
                        team.id(), player.getUniqueId(), player.getName(),
                        target.getUniqueId(), target.getName())
                .whenComplete((result, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                    } else if (result.success()) {
                        plugin.messages().send(player, "team.invite-sent", Map.of(
                                "player", target.getName()));
                        SchedulerUtil.runAtEntity(target,
                                () -> plugin.messages().send(target,
                                        "team.invite-received",
                                        Map.of("team", team.name())));
                    } else {
                        sendTeamFailure(player, result);
                    }
                })));
        return true;
    }

    private boolean apply(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (args.length < 2) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam apply <团队名> [留言]"));
            return true;
        }
        String teamName = args[1];
        String message = args.length > 2
                ? String.join(" ", Arrays.copyOfRange(args, 2, args.length))
                : "通过指令提交";
        plugin.teamService().findTeamByName(teamName)
                .whenComplete((optional, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                        return;
                    }
                    if (optional.isEmpty()) {
                        plugin.messages().send(player, "team.not-found", Map.of());
                        return;
                    }
                    TeamRecord team = optional.get();
                    plugin.teamService().apply(
                                    team.id(), player.getUniqueId(), player.getName(), message)
                            .whenComplete((result, error) ->
                                    SchedulerUtil.runAtEntity(player, () -> {
                                        if (error != null) {
                                            plugin.messages().send(
                                                    player, "general.database-error", Map.of());
                                        } else if (result.success()) {
                                            plugin.messages().send(
                                                    player, "team.application-submitted",
                                                    Map.of("team", team.name()));
                                        } else {
                                            sendTeamFailure(player, result);
                                        }
                                    }));
                }));
        return true;
    }

    private boolean acceptInvitation(CommandSender sender, String[] args, boolean accept) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (args.length < 2) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam " + (accept ? "accept" : "decline") + " <团队名>"));
            return true;
        }
        plugin.teamService().listInvitations(player.getUniqueId())
                .whenComplete((invitations, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                        return;
                    }
                    Optional<TeamInvitation> match = invitations.stream()
                            .filter(invitation -> MiniMessage.miniMessage()
                                    .stripTags(invitation.teamName())
                                    .equalsIgnoreCase(args[1]))
                            .findFirst();
                    if (match.isEmpty()) {
                        plugin.messages().send(player, "team.not-found", Map.of());
                        return;
                    }
                    TeamInvitation invitation = match.get();
                    plugin.teamService().resolveInvitation(
                                    invitation.id(), player.getUniqueId(),
                                    player.getName(), accept)
                            .whenComplete((result, error) ->
                                    SchedulerUtil.runAtEntity(player, () -> {
                                        if (error != null) {
                                            plugin.messages().send(
                                                    player, "general.database-error", Map.of());
                                        } else if (!result.success()) {
                                            sendTeamFailure(player, result);
                                        } else {
                                            plugin.messages().send(
                                                    player,
                                                    accept ? "team.invitation-accepted"
                                                            : "team.invitation-declined",
                                                    Map.of("team",
                                                            result.detail() == null
                                                                    ? invitation.teamName()
                                                                    : result.detail()));
                                            if (accept) {
                                                plugin.teamHealthService().refresh(
                                                        player.getUniqueId());
                                                plugin.teamPresenceService().refresh(
                                                        player.getUniqueId(),
                                                        player.getName());
                                                publishSync(result.teamId(),
                                                        "MEMBER_UPDATE");
                                            }
                                        }
                                    }));
                }));
        return true;
    }

    private boolean resolveApplication(CommandSender sender, String[] args, boolean accept) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (args.length < 2) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam " + (accept ? "approve" : "reject") + " <玩家名>"));
            return true;
        }
        queryTeam(player, team -> plugin.teamService().listApplications(team.id())
                .whenComplete((applications, throwable) ->
                        SchedulerUtil.runAtEntity(player, () -> {
                            if (throwable != null) {
                                plugin.messages().send(
                                        player, "general.database-error", Map.of());
                                return;
                            }
                            Optional<TeamApplication> match = applications.stream()
                                    .filter(application -> application.playerName()
                                            .equalsIgnoreCase(args[1]))
                                    .findFirst();
                            if (match.isEmpty()) {
                                plugin.messages().send(
                                        player, "team.target-not-member", Map.of());
                                return;
                            }
                            TeamApplication application = match.get();
                            plugin.teamService().resolveApplication(
                                            application.id(), player.getUniqueId(), accept)
                                    .whenComplete((result, error) ->
                                            SchedulerUtil.runAtEntity(player, () -> {
                                                if (error != null) {
                                                    plugin.messages().send(player,
                                                            "general.database-error", Map.of());
                                                } else if (!result.success()) {
                                                    sendTeamFailure(player, result);
                                                } else {
                                                    plugin.messages().send(
                                                            player,
                                                            accept
                                                                    ? "team.application-accepted"
                                                                    : "team.application-declined",
                                                            Map.of("player",
                                                                    application.playerName()));
                                                    Player accepted = Bukkit.getPlayerExact(
                                                            application.playerName());
                                                    if (accept && accepted != null) {
                                                        plugin.teamHealthService().refresh(
                                                                accepted.getUniqueId());
                                                        plugin.teamPresenceService().refresh(
                                                                accepted.getUniqueId(),
                                                                accepted.getName());
                                                        publishSync(result.teamId(),
                                                                "MEMBER_UPDATE");
                                                    }
                                                }
                                            }));
                        })));
        return true;
    }

    private boolean transfer(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (args.length < 2) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam transfer <成员>"));
            return true;
        }
        queryMember(player, args[1], target ->
                plugin.teamService().transferLeader(
                                target.teamId(),
                                player.getUniqueId(),
                                target.playerUuid())
                        .whenComplete((result, throwable) ->
                                SchedulerUtil.runAtEntity(player, () -> {
                                    if (throwable != null) {
                                        plugin.messages().send(player,
                                                "general.database-error", Map.of());
                                    } else if (result.success()) {
                                        plugin.messages().send(player,
                                                "team.transfer-success",
                                                Map.of("player", target.playerName()));
                                        plugin.teamPresenceService().refreshCachedTeam(
                                                target.teamId());
                                        publishSync(target.teamId(), "TEAM_UPDATE");
                                    } else {
                                        sendTeamFailure(player, result);
                                    }
                                })));
        return true;
    }

    private boolean kick(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (args.length < 2) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam kick <成员>"));
            return true;
        }
        queryMember(player, args[1], target ->
                plugin.teamService().kickMember(
                                target.teamId(),
                                player.getUniqueId(),
                                target.playerUuid())
                        .whenComplete((result, throwable) ->
                                SchedulerUtil.runAtEntity(player, () -> {
                                    if (throwable != null) {
                                        plugin.messages().send(player,
                                                "general.database-error", Map.of());
                                    } else if (result.success()) {
                                        plugin.messages().send(player,
                                                "team.kick-success",
                                                Map.of("player", target.playerName()));
                                        plugin.teamHealthService().refresh(
                                                target.playerUuid());
                                        plugin.teamPresenceService().refreshCachedTeam(
                                                target.teamId());
                                        if (plugin.teamTaskService() != null) {
                                            plugin.teamTaskService().cancelForPlayer(
                                                    target.playerUuid());
                                        }
                                        publishSync(target.teamId(), "MEMBER_UPDATE");
                                    } else {
                                        sendTeamFailure(player, result);
                                    }
                                })));
        return true;
    }

    private boolean leave(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        queryTeam(player, team -> plugin.teamService().leaveTeam(
                        team.id(), player.getUniqueId(), player.getName())
                .whenComplete((result, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                    } else if (result.success()) {
                        plugin.messages().send(player, "team.leave-success", Map.of());
                        plugin.teamHealthService().remove(player);
                        if (plugin.teamTaskService() != null) {
                            plugin.teamTaskService().cancelForPlayer(
                                    player.getUniqueId());
                        }
                        plugin.teamPresenceService().refreshCachedTeam(team.id());
                        publishSync(team.id(), "MEMBER_UPDATE");
                    } else {
                        sendTeamFailure(player, result);
                    }
                })));
        return true;
    }

    private boolean disband(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        if (args.length < 2 || !"confirm".equalsIgnoreCase(args[1])) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam disband confirm"));
            return true;
        }
        queryTeam(player, team -> plugin.teamService().disbandTeam(
                        team.id(), player.getUniqueId())
                .whenComplete((result, error) -> {
                    if (error == null && result.success() && plugin.menuService() != null) {
                        plugin.menuService().teamRemoved(team.id());
                    }
                })
                .whenComplete((result, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                    } else if (result.success()) {
                        plugin.messages().send(player, "team.disband-success", Map.of());
                        if (plugin.teamTaskService() != null) {
                            plugin.teamTaskService().cancelForTeam(team.id());
                        }
                        Bukkit.getOnlinePlayers().forEach(online ->
                                plugin.teamHealthService().refresh(online.getUniqueId()));
                        plugin.teamPresenceService().refreshCachedTeam(team.id());
                        publishSync(team.id(), "TEAM_DISSOLVE");
                    } else {
                        sendTeamFailure(player, result);
                    }
                })));
        return true;
    }

    private boolean updateNotice(CommandSender sender, String[] args) {
        return updateTeamText(sender, args, true);
    }

    private boolean updateDescription(CommandSender sender, String[] args) {
        return updateTeamText(sender, args, false);
    }

    private boolean updateTeamText(CommandSender sender, String[] args, boolean notice) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "general.player-only", Map.of());
            return true;
        }
        String commandName = notice ? "notice" : "description";
        if (args.length < 2) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam " + commandName + " <文本>"));
            return true;
        }
        String text = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        int maxLength = notice ? 64 : 48;
        if (text.codePointCount(0, text.length()) > maxLength) {
            plugin.messages().send(player,
                    notice ? "team.notice-too-long" : "team.description-too-long",
                    Map.of());
            return true;
        }
        // 公告与描述只允许纯文本，避免通过 MiniMessage 交互标签执行命令。
        text = MiniMessage.miniMessage().escapeTags(text);
        String safeText = text;
        queryTeam(player, team -> {
            var future = notice
                    ? plugin.teamService().updateNotice(
                            team.id(), player.getUniqueId(), safeText)
                    : plugin.teamService().updateDescription(
                            team.id(), player.getUniqueId(), safeText);
            future.whenComplete((result, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                if (throwable != null) {
                    plugin.messages().send(player, "general.database-error", Map.of());
                } else if (result.success()) {
                    plugin.messages().send(player,
                            notice ? "team.notice-updated" : "team.description-updated",
                            Map.of());
                    if (result.teamId() != null) {
                        publishSync(result.teamId(), "TEAM_UPDATE");
                    }
                } else {
                    sendTeamFailure(player, result);
                }
            }));
        });
        return true;
    }

    private boolean hologram(CommandSender sender, String[] args) {
        if (!PermissionUtil.isAdmin(sender)) {
            plugin.messages().send(sender, "general.no-permission", Map.of());
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam holo <set|remove|refresh>"));
            return true;
        }
        if (plugin.teamHologramService() == null) {
            plugin.messages().send(sender, "general.player-not-ready", Map.of());
            return true;
        }
        switch (args[1].toLowerCase(java.util.Locale.ROOT)) {
            case "set" -> {
                if (!(sender instanceof Player player)) {
                    plugin.messages().send(sender, "general.player-only", Map.of());
                    return true;
                }
                plugin.teamHologramService().setLocation(player.getLocation());
                plugin.messages().send(player, "hologram.set", Map.of());
            }
            case "remove" -> {
                plugin.teamHologramService().remove();
                plugin.messages().send(sender, "hologram.removed", Map.of());
            }
            case "refresh" -> {
                plugin.teamHologramService().refreshNow();
                plugin.messages().send(sender, "hologram.refreshed", Map.of());
            }
            default -> sender.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam holo <set|remove|refresh>"));
        }
        return true;
    }

    private void queryTeam(Player player, java.util.function.Consumer<TeamRecord> consumer) {
        plugin.teamService().findTeam(player.getUniqueId())
                .whenComplete((optional, throwable) -> SchedulerUtil.runAtEntity(player, () -> {
                    if (throwable != null) {
                        plugin.messages().send(player, "general.database-error", Map.of());
                    } else if (optional.isEmpty()) {
                        plugin.messages().send(player, "general.not-team-member", Map.of());
                    } else {
                        consumer.accept(optional.get());
                    }
                }));
    }

    private void queryMember(
            Player actor,
            String targetName,
            java.util.function.Consumer<com.cloudxmc.cloudteam.model.TeamMember> consumer
    ) {
        queryTeam(actor, team -> plugin.teamService().listMembers(team.id())
                .whenComplete((members, throwable) ->
                        SchedulerUtil.runAtEntity(actor, () -> {
                            if (throwable != null) {
                                plugin.messages().send(
                                        actor, "general.database-error", Map.of());
                                return;
                            }
                            members.stream()
                                    .filter(member -> member.playerName()
                                            .equalsIgnoreCase(targetName))
                                    .findFirst()
                                    .ifPresentOrElse(consumer::accept,
                                            () -> plugin.messages().send(
                                                    actor, "team.target-not-member", Map.of()));
                        })));
    }

    private void publishSync(java.util.UUID teamId, String type) {
        if (plugin.teamSyncService() != null) {
            plugin.teamSyncService().publishTeamUpdate(teamId, type, "");
        }
    }

    private void sendTeamFailure(Player player, TeamActionResult result) {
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
        if (result.status() == TeamActionResult.Status.COOLDOWN) {
            long remaining = parseLong(result.detail());
            long minutes = Math.max(1L, (remaining + 59_999L) / 60_000L);
            plugin.messages().send(player, key, Map.of("time", minutes + " 分钟"));
        } else {
            plugin.messages().send(player, key, Map.of());
        }
    }

    private long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            return 0L;
        }
    }

    private boolean reload(CommandSender sender) {
        if (!PermissionUtil.isAdmin(sender)) {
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
        sender.sendMessage(net.kyori.adventure.text.Component.text("/cloudteam chat"));
        if (PermissionUtil.isAdmin(sender)) {
            plugin.messages().send(sender, "team-chat.spy-usage", Map.of());
        }
        sender.sendMessage(net.kyori.adventure.text.Component.text(
                "/cloudteam apply|accept|decline ..."));
        sender.sendMessage(net.kyori.adventure.text.Component.text(
                "/cloudteam invite|approve|reject|transfer|kick ...（队长）"));
        sender.sendMessage(net.kyori.adventure.text.Component.text(
                "/cloudteam notice|description ...（队长）"));
        sender.sendMessage(net.kyori.adventure.text.Component.text(
                "/cloudteam leave|disband confirm ..."));
        if (PermissionUtil.isAdmin(sender)) {
            sender.sendMessage(net.kyori.adventure.text.Component.text("/cloudteam reload"));
            sender.sendMessage(net.kyori.adventure.text.Component.text(
                    "/cloudteam holo <set|remove|refresh>"));
        }
        return true;
    }

    private void handleCreationResult(Player player, TeamOperationResult result) {
        switch (result.status()) {
            case SUCCESS -> {
                plugin.teamBroadcastService().announceCreated(
                        result.team(), player.getName());
                plugin.teamHealthService().refresh(player.getUniqueId());
                plugin.teamPresenceService().refresh(
                        player.getUniqueId(), player.getName());
                publishSync(result.team().id(), "TEAM_UPDATE");
            }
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
            case COOLDOWN -> plugin.messages().send(
                    player,
                    "team.membership-cooldown",
                    Map.of("time", cooldownText(result.cooldownMillis())));
            default -> plugin.messages().send(player, "general.database-error", Map.of());
        }
    }

    private String cooldownText(long remainingMillis) {
        long minutes = Math.max(1L, (remainingMillis + 59_999L) / 60_000L);
        return minutes + " 分钟";
    }
}
