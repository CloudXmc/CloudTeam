package com.cloudxmc.cloudteam.command;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.TeamAdminAction;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.Map;
import java.util.UUID;

/** 管理指令：主指令只分派，权限在提交前及异步查询回写后分别核对。 */
public final class TeamAdminCommand {
    private final CloudTeamPlugin plugin;
    public TeamAdminCommand(CloudTeamPlugin plugin) { this.plugin = plugin; }

    public boolean execute(CommandSender sender, String[] args) {
        if (!PermissionUtil.isAdmin(sender)) { send(sender, "general.no-permission", Map.of()); return true; }
        var service = plugin.teamAdminService();
        if (service == null) { send(sender, "general.database-loading", Map.of()); return true; }
        if (args.length < 2) { send(sender, "admin.usage", Map.of()); return true; }
        String operation = args[1].toLowerCase(java.util.Locale.ROOT);
        if (operation.equals("prepareupdate") && args.length == 2) {
            send(sender, "admin.update-preparing", Map.of());
            plugin.updatePreparation().prepare().whenComplete((ignored, error) -> reply(sender, () ->
                    send(sender, error == null ? "admin.update-ready" : "general.database-error", Map.of())));
            return true;
        }
        if (plugin.updatePrepared()) { send(sender, "admin.update-prepared", Map.of()); return true; }
        if (operation.equals("list")) {
            int page;
            try { page = args.length == 2 ? 1 : Integer.parseInt(args[2]); }
            catch (NumberFormatException error) { send(sender, "admin.usage", Map.of()); return true; }
            if (page < 1 || page > 100000 || args.length > 3) { send(sender, "admin.usage", Map.of()); return true; }
            int requested = page;
            service.list(page - 1).whenComplete((teams, error) -> reply(sender, () -> {
                if (!current(service) || !PermissionUtil.isAdmin(sender)) return;
                if (error != null) { send(sender, "general.database-error", Map.of()); return; }
                send(sender, "admin.list-header", Map.of("page", String.valueOf(requested)));
                if (teams.isEmpty()) send(sender, "admin.list-empty", Map.of());
                teams.forEach(team -> send(sender, "admin.info", Map.of("team", safe(team.name()),
                        "id", team.id().toString(), "level", String.valueOf(team.level()),
                        "experience", String.valueOf(team.experience()),
                        "total_experience", String.valueOf(team.totalExperience()),
                        "members", String.valueOf(team.memberCount()),
                        "capacity", String.valueOf(team.memberLimit()))));
            }));
            return true;
        }
        TeamAdminAction action = switch (operation) {
            case "delete" -> TeamAdminAction.DELETE;
            case "setlevel" -> TeamAdminAction.LEVEL;
            case "setexp" -> TeamAdminAction.EXPERIENCE;
            case "setcapacity" -> TeamAdminAction.CAPACITY;
            default -> null;
        };
        boolean info = operation.equals("info");
        if (!info && action == null || args.length != (info ? 3 : 4)) {
            send(sender, "admin.usage", Map.of()); return true;
        }
        if (action == TeamAdminAction.DELETE && !"confirm".equalsIgnoreCase(args[3])) {
            send(sender, "admin.delete-confirm", Map.of("team", safe(args[2]))); return true;
        }
        long value;
        try { value = info || action == TeamAdminAction.DELETE ? 0 : Long.parseLong(args[3]); }
        catch (NumberFormatException error) { send(sender, "admin.invalid-value", Map.of()); return true; }
        UUID actorId = sender instanceof Player player ? player.getUniqueId() : new UUID(0, 0);
        String actorName = sender.getName();
        service.find(args[2]).whenComplete((optional, error) -> reply(sender, () -> {
            if (!current(service) || !PermissionUtil.isAdmin(sender)) return;
            if (error != null) { send(sender, "general.database-error", Map.of()); return; }
            if (optional.isEmpty()) { send(sender, "team.not-found", Map.of()); return; }
            var team = optional.get();
            if (info) {
                send(sender, "admin.info", Map.of("team", safe(team.name()), "id", team.id().toString(),
                        "level", String.valueOf(team.level()), "experience", String.valueOf(team.experience()),
                        "total_experience", String.valueOf(team.totalExperience()),
                        "members", String.valueOf(team.memberCount()), "capacity", String.valueOf(team.memberLimit())));
                return;
            }
            service.change(team.id(), action, value, actorId, actorName).whenComplete((result, writeError) -> {
                if (!current(service)) return;
                if (writeError == null && result.success()) {
                    if (action == TeamAdminAction.DELETE && plugin.menuService() != null) plugin.menuService().teamRemoved(team.id());
                    // 清理/刷新不能依赖管理员仍在线，否则管理者断线会遗留成员状态。
                    if (action == TeamAdminAction.DELETE && plugin.teamTaskService() != null) plugin.teamTaskService().cancelForTeam(team.id());
                    for (Player online : Bukkit.getOnlinePlayers()) SchedulerUtil.runAtEntity(online, () -> {
                        if (!current(service) || !online.isOnline()) return;
                        UUID uuid = online.getUniqueId();
                        plugin.teamPresenceService().refresh(uuid, online.getName());
                        plugin.teamHealthService().refresh(uuid);
                        plugin.professionProgressionService().refresh(uuid, online.getName());
                        plugin.placeholderCacheService().refresh(uuid, online.getName());
                        if (action != TeamAdminAction.DELETE && online.getOpenInventory().getTopInventory().getHolder() instanceof com.cloudxmc.cloudteam.gui.CloudTeamMenuHolder holder
                                && holder.context().team() != null && holder.context().team().id().equals(team.id())) online.closeInventory();
                    });
                    if (plugin.teamHologramService() != null) plugin.teamHologramService().refreshNow();
                    if (plugin.teamSyncService() != null) plugin.teamSyncService().publishTeamUpdate(team.id(),
                            action == TeamAdminAction.DELETE ? "TEAM_DISSOLVE" : "TEAM_UPDATE", "");
                    plugin.getLogger().info("管理员操作：" + actorName + " " + operation + " " + team.id() + " value=" + value);
                }
                reply(sender, () -> {
                    if (!current(service)) return;
                    if (writeError != null) send(sender, "general.database-error", Map.of());
                    else if (result.success()) send(sender, action == TeamAdminAction.DELETE ? "admin.deleted" : "admin.updated",
                            Map.of("team", safe(team.name())));
                    else send(sender, result.status() == com.cloudxmc.cloudteam.model.TeamActionResult.Status.NOT_FOUND
                            ? "team.not-found" : "admin.invalid-value", Map.of());
                });
            });
        }));
        return true;
    }

    private boolean current(com.cloudxmc.cloudteam.service.TeamAdminService expected) {
        return plugin.isEnabled() && plugin.teamAdminService() == expected;
    }
    private void reply(CommandSender sender, Runnable action) {
        if (!plugin.isEnabled()) return;
        if (sender instanceof Player player) SchedulerUtil.runAtEntity(player, () -> { if (player.isOnline()) action.run(); });
        else SchedulerUtil.runGlobal(action);
    }
    private void send(CommandSender sender, String key, Map<String, String> values) { plugin.messages().send(sender, key, values); }
    private String safe(String value) { return MiniMessage.miniMessage().escapeTags(value); }
}
