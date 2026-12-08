package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.MemberGainResult;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MemberProgressionService {

    private final CloudTeamPlugin plugin;
    private final TeamService teamService;
    private final ConcurrentHashMap<UUID, String> onlinePlayers = new ConcurrentHashMap<>();
    private SchedulerUtil.Cancelable task;

    public MemberProgressionService(CloudTeamPlugin plugin, TeamService teamService) {
        this.plugin = plugin;
        this.teamService = teamService;
    }

    public void start() {
        stop();
        task = SchedulerUtil.runAsyncTimer(this::awardOnlineMinute, 1200L, 1200L);
        for (Player player : Bukkit.getOnlinePlayers()) {
            onlinePlayers.put(player.getUniqueId(), player.getName());
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        onlinePlayers.clear();
    }

    public void awardProfessionActivity(UUID playerUuid, long professionExperience) {
        long percent = plugin.config().members().professionExperienceRatioPercent();
        if (percent <= 0L || professionExperience <= 0L) return;
        long memberExperience = Math.max(1L,
                Math.round(professionExperience * percent / 100.0D));
        award(playerUuid, memberExperience);
    }

    private void awardOnlineMinute() {
        if (!plugin.config().professions().progressionEnabled()) return;
        long amount = plugin.config().members().onlineExperiencePerMinute();
        if (amount <= 0L) return;
        for (Map.Entry<UUID, String> entry : onlinePlayers.entrySet()) {
            award(entry.getKey(), amount);
            if (plugin.teamTaskService() != null) {
                plugin.teamTaskService().addProgress(
                        entry.getKey(), TeamTaskType.ONLINE, 60L);
            }
        }
    }

    private void award(UUID playerUuid, long amount) {
        teamService.addMemberExperience(playerUuid, amount)
                .whenComplete((result, throwable) -> {
                    if (throwable != null
                            || result.status() != MemberGainResult.Status.SUCCESS
                            || result.newLevel() <= result.oldLevel()) {
                        return;
                    }
                    Player player = Bukkit.getPlayer(playerUuid);
                    if (player == null) return;
                    SchedulerUtil.runAtEntity(player, () -> plugin.messages().send(
                            player, "member.level-up", Map.of(
                                    "level", String.valueOf(result.newLevel()),
                                    "team", result.teamName())));
                });
    }

    public void playerJoined(UUID playerUuid, String playerName) {
        onlinePlayers.put(playerUuid, playerName);
    }

    public void playerQuit(UUID playerUuid) {
        onlinePlayers.remove(playerUuid);
    }
}
