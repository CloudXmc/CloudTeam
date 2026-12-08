package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.ProfessionGainResult;
import com.cloudxmc.cloudteam.model.ProfessionActivityResult;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.ProfessionActivity;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ProfessionProgressionService {

    private final CloudTeamPlugin plugin;
    private final TeamService teamService;
    private final MemberProgressionService memberProgressionService;
    private final ConcurrentHashMap<UUID, ProfessionType> selectedProfessions =
            new ConcurrentHashMap<>();

    public ProfessionProgressionService(
            CloudTeamPlugin plugin,
            TeamService teamService,
            MemberProgressionService memberProgressionService
    ) {
        this.plugin = plugin;
        this.teamService = teamService;
        this.memberProgressionService = memberProgressionService;
    }

    public void refresh(UUID playerUuid, String playerName) {
        teamService.loadSnapshot(playerUuid, playerName)
                .whenComplete((snapshot, throwable) -> {
                    if (throwable != null) return;
                    if (snapshot.profile().profession() == null) {
                        selectedProfessions.remove(playerUuid);
                    } else {
                        selectedProfessions.put(
                                playerUuid, snapshot.profile().profession());
                    }
                });
    }

    public void setSelected(UUID playerUuid, ProfessionType profession) {
        selectedProfessions.put(playerUuid, profession);
    }

    public void clear(UUID playerUuid) {
        selectedProfessions.remove(playerUuid);
    }

    public void award(Player player, ProfessionType profession) {
        award(player, profession, ProfessionActivity.unspecified());
    }

    public void award(Player player, ProfessionType profession, ProfessionActivity activity) {
        if (selectedProfessions.get(player.getUniqueId()) != profession) return;
        var tasks = plugin.teamTaskService();
        award(player.getUniqueId(), player.getName(), profession, System.currentTimeMillis(),
                tasks == null ? null : tasks.activityTaskId(player.getUniqueId(), profession), activity);
    }

    public void award(UUID playerUuid, String playerName, ProfessionType profession) {
        var tasks = plugin.teamTaskService();
        award(playerUuid, playerName, profession, System.currentTimeMillis(),
                tasks == null ? null : tasks.activityTaskId(playerUuid, profession));
    }

    public void award(UUID playerUuid, String playerName, ProfessionType profession,
                      long occurredAt, UUID taskId) {
        award(playerUuid, playerName, profession, occurredAt, taskId, ProfessionActivity.unspecified());
    }

    public void award(UUID playerUuid, String playerName, ProfessionType profession,
                      long occurredAt, UUID taskId, ProfessionActivity activity) {
        if (selectedProfessions.get(playerUuid) != profession) return;
        if (!plugin.config().professions().progressionEnabled()) return;
        if (plugin.teamTaskService() != null) plugin.teamTaskService().recordProfessionActivity(
                playerUuid, taskId, profession, occurredAt, 1, activity);
        long amount = plugin.config().professions().actionExperience(profession.id());
        if (amount <= 0L) return;
        teamService.gainProfessionExperience(
                        playerUuid, playerName, profession, amount)
                .whenComplete((result, throwable) -> {
                    if (throwable != null
                            || result.profession().status()
                            != ProfessionGainResult.Status.SUCCESS) {
                        return;
                    }
                    memberProgressionService.awardProfessionActivity(
                            playerUuid, result.profession().gainedExperience());
                    for (int level = result.profession().oldLevel() + 1;
                         level <= result.profession().newLevel();
                         level++) {
                        var commands = plugin.config().professions()
                                .commandsFor(profession.id(), level);
                        if (commands.isEmpty()) continue;
                        int milestoneLevel = level;
                        teamService.claimProfessionMilestone(
                                        playerUuid, profession, milestoneLevel)
                                .whenComplete((claimed, error) -> {
                                    if (error != null || !Boolean.TRUE.equals(claimed)) return;
                                    for (String command : commands) {
                                        String resolved = command.replace(
                                                "{player}", playerName);
                                        SchedulerUtil.runGlobal(() ->
                                                Bukkit.dispatchCommand(
                                                        Bukkit.getConsoleSender(), resolved));
                                    }
                                });
                    }
                    handleTeamGrowth(result);
                    if (result.profession().newLevel()
                            <= result.profession().oldLevel()) return;
                    Player player = Bukkit.getPlayer(playerUuid);
                    if (player == null) return;
                    SchedulerUtil.runAtEntity(player, () -> plugin.messages().send(
                            player, "profession.level-up", Map.of(
                                    "profession", profession.displayName(),
                                    "level", String.valueOf(
                                            result.profession().newLevel()))));
                });
    }

    private void handleTeamGrowth(ProfessionActivityResult result) {
        if (result.team() == null) return;
        var team = result.team();
        if (plugin.teamHealthService() != null) {
            plugin.teamHealthService().refreshTeam(team.teamId());
        }
        if (plugin.teamPresenceService() != null) {
            plugin.teamPresenceService().refreshCachedTeam(team.teamId());
            if (team.leveledUp()) {
                plugin.teamPresenceService().sendToTeam(
                        team.teamId(),
                        plugin.messages().component("team.level-up", Map.of(
                                "team", team.teamName(),
                                "level", String.valueOf(team.newLevel()))));
            }
        }
        if (team.leveledUp() && plugin.teamSyncService() != null) {
            plugin.teamSyncService().publishTeamUpdate(
                    team.teamId(), "TEAM_UPDATE", null);
        }
    }
}
