package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record PlayerProfile(
        UUID playerUuid,
        String playerName,
        ProfessionType profession,
        int professionLevel,
        long professionExperience
) {
    public static PlayerProfile empty(UUID playerUuid, String playerName) {
        return new PlayerProfile(playerUuid, playerName, null, 1, 0);
    }
}
