package com.cloudxmc.cloudteam.api;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.service.PlayerSnapshot;
import com.cloudxmc.cloudteam.service.TeamService;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Internal ServicesManager provider. */
public final class CloudTeamApiProvider implements CloudTeamApi {

    private final CloudTeamPlugin plugin;

    public CloudTeamApiProvider(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public CompletableFuture<PlayerData> getPlayerData(UUID playerUuid) {
        if (playerUuid == null) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("playerUuid 不能为空"));
        }
        TeamService service = plugin.teamService();
        if (!plugin.isEnabled() || service == null) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("CloudTeam 数据服务尚未就绪"));
        }
        return service.loadSnapshot(playerUuid, "").thenApply(this::snapshot);
    }

    private PlayerData snapshot(PlayerSnapshot snapshot) {
        PlayerProfile profile = snapshot.profile();
        ProfessionType profession = profile == null ? null : profile.profession();
        Optional<ProfessionData> professionData = profession == null
                ? Optional.empty()
                : Optional.of(new ProfessionData(
                        profession.id(), profession.displayName(),
                        profile.professionLevel(), profile.professionExperience()));
        TeamRecord team = snapshot.team();
        Optional<TeamData> teamData = team == null
                ? Optional.empty()
                : Optional.of(new TeamData(
                        team.id(), team.name(), team.leaderUuid(), team.leaderName(),
                        team.memberCount(), team.memberLimit(), team.level(),
                        team.totalExperience(), team.recruiting()));
        return new PlayerData(profile.playerUuid(), profile.playerName(), professionData, teamData);
    }
}
