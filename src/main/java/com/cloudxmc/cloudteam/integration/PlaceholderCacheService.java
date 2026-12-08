package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.service.LuckPermsService;
import com.cloudxmc.cloudteam.service.PlayerSnapshot;
import com.cloudxmc.cloudteam.service.PlayerSnapshotCache;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.service.TeamService;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

public final class PlaceholderCacheService {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private final CloudTeamConfig config;
    private final TeamService teamService;
    private final LuckPermsService luckPerms;
    private final PlayerSnapshotCache<Values> values = new PlayerSnapshotCache<>();
    private volatile boolean stopped;

    public PlaceholderCacheService(
            CloudTeamConfig config,
            TeamService teamService,
            LuckPermsService luckPerms
    ) {
        this.config = config;
        this.teamService = teamService;
        this.luckPerms = luckPerms;
    }

    public void refresh(UUID playerUuid, String playerName) {
        if (stopped) return;
        Player player = Bukkit.getPlayer(playerUuid);
        if (player == null) { clear(playerUuid); return; }
        SchedulerUtil.runAtEntity(player, () -> {
            if (stopped || !player.isOnline()) return;
            load(playerUuid, playerName);
        });
    }

    private void load(UUID playerUuid, String playerName) {
        Object ticket = values.begin(playerUuid);
        teamService.loadSnapshot(playerUuid, playerName)
                .whenComplete((snapshot, throwable) -> {
                    if (stopped || throwable != null) return;
                    if (snapshot.team() == null) {
                        publish(playerUuid, ticket, snapshot, luckPerms.primaryGroup(playerUuid), 0);
                        return;
                    }
                    teamService.findMember(snapshot.team().id(), playerUuid)
                            .whenComplete((member, error) -> publish(
                                    playerUuid, ticket, snapshot,
                                    luckPerms.primaryGroup(playerUuid),
                                    error == null && member.isPresent()
                                            ? member.get().memberLevel() : 0));
                });
    }

    public void update(
            UUID playerUuid,
            String playerName,
            PlayerSnapshot snapshot,
            String lpGroup,
            int memberLevel
    ) {
        if (stopped || Bukkit.getPlayer(playerUuid) == null) return;
        values.put(playerUuid, createValue(playerUuid, snapshot, lpGroup, memberLevel));
    }

    private void publish(UUID uuid, Object ticket, PlayerSnapshot snapshot, String group, int level) {
        if (stopped || Bukkit.getPlayer(uuid) == null) return;
        values.publish(uuid, ticket, createValue(uuid, snapshot, group, level));
    }

    private Values createValue(UUID playerUuid, PlayerSnapshot snapshot, String lpGroup, int memberLevel) {
        TeamRecord team = snapshot.team();
        PlayerProfile profile = snapshot.profile();
        String legacyName = team == null ? "" : LEGACY.serialize(
                MINI_MESSAGE.deserialize(team.name()));
        String plainName = team == null ? ""
                : MINI_MESSAGE.stripTags(team.name());
        String displayName = team == null
                ? resolveTemplate(config.placeholderDefault())
                : resolveTemplate(config.placeholderPrefix())
                        + legacyName
                        + resolveTemplate(config.placeholderSuffix());
        ProfessionType profession = profile == null ? null : profile.profession();
        Values previous = values.get(playerUuid);
        return new Values(
                legacyName,
                plainName,
                displayName,
                team == null ? "" : team.leaderName(),
                team == null ? "0" : String.valueOf(team.memberCount()),
                team == null ? "0" : String.valueOf(team.memberLimit()),
                team == null ? "0" : String.valueOf(team.level()),
                team == null ? "0" : String.valueOf(teamService.requiredExperience(team)),
                team == null ? "0" : String.valueOf(team.totalExperience()),
                memberLevel < 0
                        ? previous == null ? "1" : previous.memberLevel()
                        : String.valueOf(memberLevel),
                team == null ? "0" : String.valueOf(teamService.memberLevelCap(team)),
                team == null ? "0" : String.valueOf(teamService.healthBonus(team)),
                profession == null ? "" : profession.id(),
                profession == null ? "" : profession.displayName(),
                profile == null ? "0" : String.valueOf(profile.professionLevel()),
                profile == null ? "0" : String.valueOf(profile.professionExperience()),
                lpGroup == null ? "" : lpGroup,
                "请前往团队签到页查看");
    }

    public String get(UUID playerUuid, String identifier) {
        Values value = values.get(playerUuid);
        if (value == null) return "";
        return switch (identifier.toLowerCase(java.util.Locale.ROOT)) {
            case "team_name" -> value.teamName();
            case "team_name_plain" -> value.teamNamePlain();
            case "team_name_bracketed", "show_name" -> value.teamNameBracketed();
            case "leader_name" -> value.leaderName();
            case "member_count" -> value.memberCount();
            case "member_limit" -> value.memberLimit();
            case "team_level" -> value.teamLevel();
            case "team_required" -> value.teamRequired();
            case "team_total_experience" -> value.teamTotalExperience();
            case "member_level" -> value.memberLevel();
            case "member_level_cap" -> value.memberLevelCap();
            case "health_bonus" -> value.healthBonus();
            case "profession" -> value.professionId();
            case "profession_name" -> value.professionName();
            case "profession_level" -> value.professionLevel();
            case "profession_experience" -> value.professionExperience();
            case "lp_group" -> value.lpGroup();
            case "checkin_status" -> value.checkinStatus();
            default -> "";
        };
    }

    public void clear(UUID playerUuid) {
        values.remove(playerUuid);
    }

    public void stop() { stopped = true; values.close(); }

    private String resolveTemplate(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        if (raw.indexOf('<') >= 0) {
            return LEGACY.serialize(MINI_MESSAGE.deserialize(raw));
        }
        return LEGACY.serialize(
                LegacyComponentSerializer.legacyAmpersand().deserialize(raw));
    }

    private record Values(
            String teamName,
            String teamNamePlain,
            String teamNameBracketed,
            String leaderName,
            String memberCount,
            String memberLimit,
            String teamLevel,
            String teamRequired,
            String teamTotalExperience,
            String memberLevel,
            String memberLevelCap,
            String healthBonus,
            String professionId,
            String professionName,
            String professionLevel,
            String professionExperience,
            String lpGroup,
            String checkinStatus
    ) {
    }
}
