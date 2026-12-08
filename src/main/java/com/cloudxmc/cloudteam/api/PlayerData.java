package com.cloudxmc.cloudteam.api;

import java.util.Optional;
import java.util.UUID;

/** Immutable player snapshot returned by {@link CloudTeamApi}. */
public record PlayerData(
        UUID playerUuid,
        String playerName,
        Optional<ProfessionData> profession,
        Optional<TeamData> team
) {
    public PlayerData {
        profession = profession == null ? Optional.empty() : profession;
        team = team == null ? Optional.empty() : team;
    }
}
