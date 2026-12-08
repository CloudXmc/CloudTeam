package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.service.LuckPermsService;
import com.cloudxmc.cloudteam.service.PlayerSnapshot;
import com.cloudxmc.cloudteam.service.TeamService;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlaceholderCacheService {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private final CloudTeamConfig config;
    private final TeamService teamService;
    private final LuckPermsService luckPerms;
    private final ConcurrentHashMap<UUID, Values> values = new ConcurrentHashMap<>();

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
        teamService.loadSnapshot(playerUuid, playerName)
                .whenComplete((snapshot, throwable) -> {
                    if (throwable != null) return;
                    update(playerUuid, playerName, snapshot,
                            luckPerms.primaryGroup(playerUuid));
                });
    }

    public void update(
            UUID playerUuid,
            String playerName,
            PlayerSnapshot snapshot,
            String lpGroup
    ) {
        TeamRecord team = snapshot.team();
        PlayerProfile profile = snapshot.profile();
        String legacyName = team == null ? "" : LEGACY.serialize(
                MINI_MESSAGE.deserialize(team.name()));
        String plainName = team == null ? ""
                : MINI_MESSAGE.stripTags(team.name());
        ProfessionType profession = profile == null ? null : profile.profession();
        Values value = new Values(
                legacyName,
                plainName,
                config.placeholderPrefix() + legacyName + config.placeholderSuffix(),
                team == null ? "" : team.leaderName(),
                team == null ? "0" : String.valueOf(team.memberCount()),
                team == null ? "0" : String.valueOf(team.memberLimit()),
                team == null ? "0" : String.valueOf(team.level()),
                team == null ? "0" : String.valueOf(teamService.requiredExperience(team)),
                "1",
                team == null ? "0" : String.valueOf(teamService.memberLevelCap(team)),
                team == null ? "0" : String.valueOf(teamService.healthBonus(team)),
                profession == null ? "" : profession.id(),
                profession == null ? "" : profession.displayName(),
                profile == null ? "0" : String.valueOf(profile.professionLevel()),
                profile == null ? "0" : String.valueOf(profile.professionExperience()),
                lpGroup == null ? "" : lpGroup,
                "请前往团队签到页查看");
        values.put(playerUuid, value);
    }

    public String get(UUID playerUuid, String identifier) {
        Values value = values.get(playerUuid);
        if (value == null) return "";
        return switch (identifier.toLowerCase(java.util.Locale.ROOT)) {
            case "team_name" -> value.teamName();
            case "team_name_plain" -> value.teamNamePlain();
            case "team_name_bracketed" -> value.teamNameBracketed();
            case "leader_name" -> value.leaderName();
            case "member_count" -> value.memberCount();
            case "member_limit" -> value.memberLimit();
            case "team_level" -> value.teamLevel();
            case "team_required" -> value.teamRequired();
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

    private record Values(
            String teamName,
            String teamNamePlain,
            String teamNameBracketed,
            String leaderName,
            String memberCount,
            String memberLimit,
            String teamLevel,
            String teamRequired,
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
