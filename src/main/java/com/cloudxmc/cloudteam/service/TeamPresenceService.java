package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class TeamPresenceService {

    private final TeamService teamService;
    private final ConcurrentHashMap<UUID, Membership> memberships =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Boolean> personalTeamChat =
            new ConcurrentHashMap<>();

    public TeamPresenceService(TeamService teamService) {
        this.teamService = teamService;
    }

    public void refresh(UUID playerUuid, String playerName) {
        teamService.findTeam(playerUuid).whenComplete((optional, throwable) -> {
            if (throwable != null) return;
            if (optional.isEmpty()) {
                memberships.remove(playerUuid);
                personalTeamChat.remove(playerUuid);
                return;
            }
            TeamRecord team = optional.get();
            teamService.listMembers(team.id()).whenComplete((members, error) -> {
                if (error != null) return;
                Map<UUID, String> names = members.stream().collect(Collectors.toMap(
                        TeamMember::playerUuid,
                        TeamMember::playerName,
                        (left, right) -> left,
                        java.util.LinkedHashMap::new));
                Set<UUID> memberIds = Set.copyOf(names.keySet());
                for (Map.Entry<UUID, String> entry : names.entrySet()) {
                    memberships.put(entry.getKey(), new Membership(
                            team.id(),
                            team.name(),
                            team.settings().teamChat(),
                            team.settings().friendlyFire(),
                            memberIds,
                            Map.copyOf(names)));
                }
            });
        });
    }

    public void refreshCachedTeam(UUID teamId) {
        Membership sample = memberships.values().stream()
                .filter(membership -> membership.teamId().equals(teamId))
                .findFirst()
                .orElse(null);
        if (sample == null) return;
        for (Map.Entry<UUID, String> member : sample.memberNames().entrySet()) {
            refresh(member.getKey(), member.getValue());
        }
    }

    public Membership membership(UUID playerUuid) {
        return memberships.get(playerUuid);
    }

    public Map<UUID, String> cachedMembers(UUID teamId) {
        return memberships.values().stream()
                .filter(membership -> membership.teamId().equals(teamId))
                .findFirst()
                .map(Membership::memberNames)
                .orElse(Map.of());
    }

    public boolean personalTeamChat(UUID playerUuid) {
        return personalTeamChat.getOrDefault(playerUuid, false);
    }

    public void personalTeamChat(UUID playerUuid, boolean enabled) {
        if (enabled) personalTeamChat.put(playerUuid, true);
        else personalTeamChat.remove(playerUuid);
    }

    public void clear(UUID playerUuid) {
        memberships.remove(playerUuid);
        personalTeamChat.remove(playerUuid);
    }

    public void sendToTeam(UUID teamId, net.kyori.adventure.text.Component component) {
        Membership membership = memberships.values().stream()
                .filter(value -> value.teamId().equals(teamId))
                .findFirst()
                .orElse(null);
        if (membership == null) return;
        for (UUID memberId : membership.memberIds()) {
            Player player = Bukkit.getPlayer(memberId);
            if (player != null) {
                SchedulerUtil.runAtEntity(player, () -> player.sendMessage(component));
            }
        }
    }

    public record Membership(
            UUID teamId,
            String teamName,
            boolean teamChatEnabled,
            boolean friendlyFire,
            Set<UUID> memberIds,
            Map<UUID, String> memberNames
    ) {
    }
}
