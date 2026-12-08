package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.TeamSyncEvent;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.TeamSyncRepository;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

public final class TeamSyncService {

    private final CloudTeamPlugin plugin;
    private final TeamPresenceService presenceService;
    private final TeamHealthService healthService;
    private final PlaceholderCacheLookup placeholderCache;
    private final TeamChatFormatter chatFormatter;
    private final TeamSyncRepository repository;
    private final String serverId;
    private SchedulerUtil.Cancelable task;
    private volatile boolean stopped = true;

    public TeamSyncService(
            CloudTeamPlugin plugin,
            TeamSyncRepository repository,
            TeamPresenceService presenceService,
            TeamHealthService healthService,
            PlaceholderCacheLookup placeholderCache,
            TeamChatFormatter chatFormatter
    ) {
        this.plugin = plugin;
        this.repository = repository;
        this.presenceService = presenceService;
        this.healthService = healthService;
        this.placeholderCache = placeholderCache;
        this.chatFormatter = chatFormatter;
        this.serverId = plugin.config().serverId();
    }

    public void start() {
        stop();
        stopped = false;
        if (!plugin.config().sync().enabled()) return;
        long ticks = plugin.config().sync().pollIntervalSeconds() * 20L;
        task = SchedulerUtil.runAsyncTimer(this::poll, 20L, Math.max(20L, ticks));
    }

    public void stop() {
        stopped = true;
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    public void publishTeamUpdate(UUID teamId, String type, String detail) {
        publish(teamId, type, detail);
    }

    public void sendTeamChat(
            UUID teamId,
            String teamName,
            String playerName,
            String message
    ) {
        if (stopped) return;
        if (plugin.teamChatService() != null) {
            plugin.teamChatService().deliver(teamId, teamName, playerName, message);
        } else presenceService.sendToTeam(teamId, chatFormatter.format(teamName, playerName, message));
        if (!plugin.config().sync().enabled()) return;
        String payload = encode(playerName, teamName, message);
        SchedulerUtil.runAsync(() -> {
            if (stopped) return;
            try {
                repository.publish(
                        serverId,
                        teamId,
                        "TEAM_CHAT",
                        payload,
                        expiry());
            } catch (SQLException exception) {
                plugin.getLogger().warning("发送跨服团队聊天事件失败："
                        + exception.getMessage());
            }
        });
    }

    private void publish(UUID teamId, String type, String payload) {
        if (stopped || !plugin.config().sync().enabled()) return;
        SchedulerUtil.runAsync(() -> {
            if (stopped) return;
            try {
                repository.publish(serverId, teamId, type, payload, expiry());
            } catch (SQLException exception) {
                plugin.getLogger().warning("发布团队同步事件失败："
                        + exception.getMessage());
            }
        });
    }

    private void poll() {
        if (stopped || !plugin.config().sync().enabled()) return;
        try {
            var events = repository.pending(
                    serverId, System.currentTimeMillis(), 100);
            for (TeamSyncEvent event : events) {
                if (stopped) return;
                handle(event);
                repository.acknowledge(event.eventId(), serverId);
            }
            long retention = plugin.config().sync().retentionHours() * 60L * 60L * 1000L;
            if (plugin.config().maintenanceServer()) {
                repository.cleanup(System.currentTimeMillis());
            }
        } catch (SQLException exception) {
            plugin.getLogger().warning("轮询团队同步事件失败："
                    + exception.getMessage());
        }
    }

    private void handle(TeamSyncEvent event) {
        if (stopped) return;
        if ("TEAM_CHAT".equals(event.eventType())) {
            String[] parts = decode(event.payload());
            if (parts.length == 3) {
                if (plugin.teamChatService() != null) {
                    plugin.teamChatService().deliver(event.teamId(), parts[1], parts[0], parts[2]);
                } else presenceService.sendToTeam(event.teamId(),
                        chatFormatter.format(parts[1], parts[0], parts[2]));
            }
            return;
        }
        Map<UUID, String> members = presenceService.cachedMembers(event.teamId());
        if ("PROFESSION_CHANGE".equals(event.eventType()) && plugin.professionProgressionService() != null) {
            for (var member : members.entrySet()) plugin.professionProgressionService().refresh(member.getKey(), member.getValue());
        }
        presenceService.refreshCachedTeam(event.teamId());
        if ("TEAM_DISSOLVE".equals(event.eventType())) {
            if (plugin.menuService() != null) plugin.menuService().teamRemoved(event.teamId());
            if (plugin.teamTaskService() != null) {
                plugin.teamTaskService().cancelForTeam(event.teamId());
            }
            for (UUID memberId : members.keySet()) {
                healthService.refresh(memberId);
                placeholderCache.refresh(memberId, members.get(memberId));
            }
        } else {
            healthService.refreshTeam(event.teamId());
            for (Map.Entry<UUID, String> member : members.entrySet()) {
                placeholderCache.refresh(member.getKey(), member.getValue());
            }
        }
        if (plugin.teamHologramService() != null) {
            plugin.teamHologramService().refreshNow();
        }
    }

    private long expiry() {
        return System.currentTimeMillis()
                + plugin.config().sync().retentionHours() * 60L * 60L * 1000L;
    }

    private String encode(String playerName, String teamName, String message) {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return encoder.encodeToString(playerName.getBytes(StandardCharsets.UTF_8))
                + "."
                + encoder.encodeToString(teamName.getBytes(StandardCharsets.UTF_8))
                + "."
                + encoder.encodeToString(message.getBytes(StandardCharsets.UTF_8));
    }

    private String[] decode(String payload) {
        if (payload == null || payload.isBlank()) return new String[0];
        String[] encoded = payload.split("\\.", -1);
        if (encoded.length != 3) return new String[0];
        Base64.Decoder decoder = Base64.getUrlDecoder();
        return new String[]{
                new String(decoder.decode(encoded[0]), StandardCharsets.UTF_8),
                new String(decoder.decode(encoded[1]), StandardCharsets.UTF_8),
                new String(decoder.decode(encoded[2]), StandardCharsets.UTF_8)
        };
    }

    @FunctionalInterface
    public interface PlaceholderCacheLookup {
        void refresh(UUID playerUuid, String playerName);
    }
}
