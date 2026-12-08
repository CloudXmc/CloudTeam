package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class TeamPresenceService {

    private final TeamService teamService;
    private final PlayerSnapshotCache<Membership> memberships = new PlayerSnapshotCache<>();
    private volatile boolean stopped;
    private final PlayerSnapshotCache<Boolean> personalTeamChat = new PlayerSnapshotCache<>();

    public TeamPresenceService(TeamService teamService) {
        this.teamService = teamService;
    }

    public void refresh(UUID playerUuid, String playerName) {
        if (stopped) return;
        Player player = Bukkit.getPlayer(playerUuid);
        if (player == null) { clear(playerUuid); return; }
        SchedulerUtil.runAtEntity(player, () -> {
            if (stopped || !player.isOnline()) return;
            load(playerUuid);
        });
    }

    private void load(UUID playerUuid) {
        Object ticket = memberships.begin(playerUuid);
        teamService.findTeam(playerUuid).whenComplete((optional, throwable) -> {
            if (stopped || throwable != null) return;
            if (optional.isEmpty()) {
                if (memberships.publish(playerUuid, ticket, null)) personalTeamChat.remove(playerUuid);
                return;
            }
            TeamRecord team = optional.get();
            teamService.listMembers(team.id()).whenComplete((members, error) -> {
                if (stopped || error != null) return;
                Map<UUID, String> names = members.stream().collect(Collectors.toMap(
                        TeamMember::playerUuid,
                        TeamMember::playerName,
                        (left, right) -> left,
                        java.util.LinkedHashMap::new));
                Set<UUID> memberIds = Set.copyOf(names.keySet());
                if (Bukkit.getPlayer(playerUuid) == null) return;
                if (!memberIds.contains(playerUuid)) return;
                memberships.publish(playerUuid, ticket, new Membership(
                            team.id(),
                            team.name(),
                            team.settings().teamChat(),
                            team.settings().friendlyFire(),
                            memberIds,
                            Map.copyOf(names)));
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

    public java.util.List<String> teamNames() {
        return memberships.values().stream().map(Membership::teamName).distinct()
                .map(name -> net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().stripTags(name))
                .limit(200).toList();
    }

    public Map<UUID, String> cachedMembers(UUID teamId) {
        return memberships.values().stream()
                .filter(membership -> membership.teamId().equals(teamId))
                .findFirst()
                .map(Membership::memberNames)
                .orElse(Map.of());
    }

    public boolean personalTeamChat(UUID playerUuid) {
        return Boolean.TRUE.equals(personalTeamChat.get(playerUuid));
    }

    public void personalTeamChat(UUID playerUuid, boolean enabled) {
        if (stopped) return;
        if (enabled) personalTeamChat.put(playerUuid, true);
        else personalTeamChat.remove(playerUuid);
    }

    public void clear(UUID playerUuid) {
        memberships.remove(playerUuid);
        personalTeamChat.remove(playerUuid);
    }

    public void stop() {
        stopped = true;
        memberships.close();
        personalTeamChat.close();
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
