package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.MemberGainResult;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MemberProgressionService {

    private final CloudTeamPlugin plugin;
    private final TeamService teamService;
    private final ConcurrentHashMap<UUID, OnlineMinuteClock> onlinePlayers = new ConcurrentHashMap<>();
    private SchedulerUtil.Cancelable task;
    private volatile boolean stopped;

    public MemberProgressionService(CloudTeamPlugin plugin, TeamService teamService) {
        this.plugin = plugin;
        this.teamService = teamService;
    }

    public void start() {
        stop();
        stopped = false;
        task = SchedulerUtil.runAsyncTimer(this::awardOnlineMinute, 20L, 20L);
        for (Player player : Bukkit.getOnlinePlayers()) {
            onlinePlayers.put(player.getUniqueId(), new OnlineMinuteClock(System.nanoTime()));
        }
    }

    public void stop() {
        stopped = true;
        if (task != null) {
            task.cancel();
            task = null;
        }
        onlinePlayers.clear();
    }

    public void awardProfessionActivity(UUID playerUuid, long professionExperience) {
        if (stopped) return;
        long percent = plugin.config().members().professionExperienceRatioPercent();
        if (percent <= 0L || professionExperience <= 0L) return;
        long memberExperience = Math.max(1L,
                Math.round(professionExperience * percent / 100.0D));
        award(playerUuid, memberExperience);
    }

    private void awardOnlineMinute() {
        if (stopped) return;
        boolean enabled = plugin.config().professions().progressionEnabled();
        long amount = plugin.config().members().onlineExperiencePerMinute();
        long now = System.nanoTime();
        for (Map.Entry<UUID, OnlineMinuteClock> entry : onlinePlayers.entrySet()) {
            UUID uuid = entry.getKey();
            OnlineMinuteClock clock = entry.getValue();
            var membership = plugin.teamPresenceService().membership(uuid);
            var reservation = clock.reserve(now, membership == null ? null : membership.teamId(),
                    enabled && amount > 0);
            if (reservation == null) continue;
            long gain = amount > Long.MAX_VALUE / reservation.minutes() ? Long.MAX_VALUE
                    : amount * reservation.minutes();
            teamService.addMemberExperience(uuid, gain, membership.teamId(), reservation.joinedBefore())
                    .whenComplete((result, error) -> {
                        if (error == null && result.status() == MemberGainResult.Status.NOT_IN_TEAM) {
                            clock.membershipChanged(reservation, System.nanoTime());
                        } else {
                            boolean consumed = error == null
                                    && result.status() != MemberGainResult.Status.STORAGE_ERROR;
                            clock.finish(reservation, consumed);
                        }
                        if (!stopped && onlinePlayers.get(uuid) == clock) notifyLevelUp(uuid, result, error);
                    });
        }
    }

    private void award(UUID playerUuid, long amount) {
        teamService.addMemberExperience(playerUuid, amount)
                .whenComplete((result, throwable) -> {
                    notifyLevelUp(playerUuid, result, throwable);
                });
    }

    private void notifyLevelUp(UUID playerUuid, MemberGainResult result, Throwable throwable) {
        if (stopped) return;
        if (throwable != null
                || result.status() != MemberGainResult.Status.SUCCESS
                || result.newLevel() <= result.oldLevel()) {
            return;
        }
        Player player = Bukkit.getPlayer(playerUuid);
        if (player == null) return;
        SchedulerUtil.runAtEntity(player, () -> {
            if (stopped || !player.isOnline()) return;
            plugin.messages().send(player, "member.level-up", Map.of(
                    "level", String.valueOf(result.newLevel()),
                    "team", result.teamName()));
        });
    }

    public void playerJoined(UUID playerUuid, String playerName) {
        if (!stopped) onlinePlayers.putIfAbsent(playerUuid, new OnlineMinuteClock(System.nanoTime()));
    }

    public void playerQuit(UUID playerUuid) {
        onlinePlayers.remove(playerUuid);
    }
}
