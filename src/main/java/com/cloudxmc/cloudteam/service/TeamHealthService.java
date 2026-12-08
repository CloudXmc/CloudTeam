package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;

import java.util.UUID;

public final class TeamHealthService {

    private final CloudTeamPlugin plugin;
    private final TeamService teamService;
    private final NamespacedKey modifierKey;
    private final PlayerSnapshotCache<TeamRecord> requests = new PlayerSnapshotCache<>();
    private volatile boolean stopped;

    public TeamHealthService(CloudTeamPlugin plugin, TeamService teamService) {
        this.plugin = plugin;
        this.teamService = teamService;
        this.modifierKey = new NamespacedKey(plugin, "team_health_bonus");
    }

    public void refresh(UUID playerUuid) {
        if (stopped) return;
        Player player = Bukkit.getPlayer(playerUuid);
        if (player == null) { requests.remove(playerUuid); return; }
        SchedulerUtil.runAtEntity(player, () -> {
            if (stopped || !player.isOnline()) return;
            Object ticket = requests.begin(playerUuid);
            teamService.findTeam(playerUuid).whenComplete((optional, throwable) -> {
                if (stopped || throwable != null) return;
                SchedulerUtil.runAtEntity(player, () -> {
                    TeamRecord team = optional.orElse(null);
                    if (!stopped && player.isOnline() && requests.publish(playerUuid, ticket, team)) {
                        apply(player, team);
                    }
                });
            });
        });
    }

    public void refreshTeam(UUID teamId) {
        teamService.listMembers(teamId).whenComplete((members, throwable) -> {
            if (stopped || throwable != null) return;
            // 名单只是候选快照；实际福利必须查询玩家当前团队，不能把旧团队属性贴回离队成员。
            for (TeamMember member : members) refresh(member.playerUuid());
        });
    }

    public void remove(Player player) {
        requests.remove(player.getUniqueId());
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (attribute == null) return;
        AttributeModifier existing = attribute.getModifier(modifierKey);
        if (existing != null) attribute.removeModifier(existing);
        if (player.getHealth() > attribute.getValue()) {
            player.setHealth(attribute.getValue());
        }
    }

    public void stop() { stopped = true; requests.close(); }

    private void apply(Player player, TeamRecord team) {
        if (plugin.competitionService() != null && plugin.competitionService().restricted(player.getUniqueId())
                && !plugin.competitionService().players().restoring(player.getUniqueId())) return;
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (attribute == null) return;
        AttributeModifier existing = attribute.getModifier(modifierKey);
        if (existing != null) attribute.removeModifier(existing);
        int bonus = teamService.healthBonus(team);
        if (bonus <= 0) {
            if (player.getHealth() > attribute.getValue()) {
                player.setHealth(attribute.getValue());
            }
            return;
        }
        attribute.addModifier(new AttributeModifier(
                modifierKey, bonus, AttributeModifier.Operation.ADD_NUMBER));
        if (player.getHealth() > attribute.getValue()) {
            player.setHealth(attribute.getValue());
        }
    }
}
