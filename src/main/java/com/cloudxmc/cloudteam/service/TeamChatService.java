package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.TeamChatSettings;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 发送检查在发送者 Entity，投递检查在各收件人 Entity；网络线程只传入纯文本快照。 */
public final class TeamChatService implements AutoCloseable {
    private final CloudTeamPlugin plugin;
    private final TeamChatSettings settings;
    private final TeamChatRateLimiter limiter;
    private final Set<UUID> spies = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    public TeamChatService(CloudTeamPlugin plugin, TeamChatSettings settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.limiter = new TeamChatRateLimiter(settings);
    }

    public void send(Player player, String content, long occurredNanos) {
        if (closed || !player.isOnline()) return;
        if (!PermissionUtil.canUse(player)) {
            plugin.teamPresenceService().personalTeamChat(player.getUniqueId(), false);
            plugin.messages().send(player, "general.no-permission", Map.of());
            return;
        }
        UUID uuid = player.getUniqueId();
        var presence = plugin.teamPresenceService();
        var membership = presence.membership(uuid);
        if (membership == null || !presence.personalTeamChat(uuid) || !membership.teamChatEnabled()) return;
        var decision = limiter.accept(uuid, content, java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(occurredNanos),
                false);
        if (decision.reason() != TeamChatRateLimiter.Reason.ALLOWED) {
            String key = switch (decision.reason()) {
                case EMPTY -> "team-chat.empty";
                case TOO_LONG -> "team-chat.too-long";
                case DUPLICATE -> "team-chat.duplicate";
                default -> "team-chat.too-fast";
            };
            plugin.messages().send(player, key, Map.of(
                    "seconds", String.valueOf(Math.max(1, (decision.waitMillis() + 999) / 1000)),
                    "limit", String.valueOf(settings.maximumLength())));
            return;
        }
        if (plugin.teamSyncService() != null) plugin.teamSyncService().sendTeamChat(
                membership.teamId(), membership.teamName(), player.getName(), content);
        else deliver(membership.teamId(), membership.teamName(), player.getName(), content);
        if (plugin.teamTaskService() != null) plugin.teamTaskService().addProgress(uuid, TeamTaskType.CHAT, 1);
    }

    /** 本服和跨服事件共用此入口；只有已通过发送服检查的消息才能到这里。 */
    public void deliver(UUID teamId, String teamName, String playerName, String content) {
        if (closed) return;
        var presence = plugin.teamPresenceService();
        var normal = plugin.teamChatFormatter().format(teamName, playerName, content);
        for (UUID uuid : presence.cachedMembers(teamId).keySet()) {
            Player recipient = Bukkit.getPlayer(uuid);
            if (recipient == null) continue;
            SchedulerUtil.runAtEntity(recipient, () -> {
                if (closed || !recipient.isOnline()) return;
                var membership = presence.membership(uuid);
                if (membership != null && membership.teamId().equals(teamId)) recipient.sendMessage(normal);
            });
        }
        if (!settings.spyEnabled()) return;
        var component = plugin.teamChatFormatter().formatSpy(teamName, playerName, content);
        for (UUID uuid : spies) {
            Player recipient = Bukkit.getPlayer(uuid);
            if (recipient == null) { spies.remove(uuid); continue; }
            SchedulerUtil.runAtEntity(recipient, () -> {
                if (closed || !spies.contains(uuid) || !recipient.isOnline()) return;
                if (!PermissionUtil.isAdmin(recipient)) { spies.remove(uuid); return; }
                var membership = plugin.teamPresenceService().membership(uuid);
                if (membership != null && membership.teamId().equals(teamId)) return;
                recipient.sendMessage(component);
            });
        }
    }
    public boolean spyAvailable() { return !closed && settings.spyEnabled(); }
    public boolean spying(UUID uuid) { return spies.contains(uuid); }
    public void spying(UUID uuid, boolean enabled) {
        if (enabled && spyAvailable()) spies.add(uuid); else spies.remove(uuid);
    }
    public void clear(UUID uuid) { limiter.clear(uuid); spies.remove(uuid); }
    @Override public void close() { closed = true; spies.clear(); limiter.clear(); }
}
