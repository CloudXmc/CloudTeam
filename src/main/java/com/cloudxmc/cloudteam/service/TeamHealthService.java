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

    public TeamHealthService(CloudTeamPlugin plugin, TeamService teamService) {
        this.plugin = plugin;
        this.teamService = teamService;
        this.modifierKey = new NamespacedKey(plugin, "team_health_bonus");
    }

    public void refresh(UUID playerUuid) {
        teamService.findTeam(playerUuid).whenComplete((optional, throwable) -> {
            if (throwable != null) return;
            Player player = Bukkit.getPlayer(playerUuid);
            if (player == null) return;
            SchedulerUtil.runAtEntity(player,
                    () -> apply(player, optional.orElse(null)));
        });
    }

    public void refreshTeam(UUID teamId) {
        teamService.listMembers(teamId).whenComplete((members, throwable) -> {
            if (throwable != null) return;
            teamService.findTeamById(teamId).whenComplete((optional, error) -> {
                if (error != null || optional.isEmpty()) return;
                TeamRecord team = optional.get();
                for (TeamMember member : members) {
                    Player player = Bukkit.getPlayer(member.playerUuid());
                    if (player != null) {
                        SchedulerUtil.runAtEntity(player, () -> apply(player, team));
                    }
                }
            });
        });
    }

    public void remove(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (attribute == null) return;
        AttributeModifier existing = attribute.getModifier(modifierKey);
        if (existing != null) attribute.removeModifier(existing);
        if (player.getHealth() > attribute.getValue()) {
            player.setHealth(attribute.getValue());
        }
    }

    private void apply(Player player, TeamRecord team) {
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
