package com.cloudxmc.cloudteam.api;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Public read-only integration API. All database-backed methods complete asynchronously. */
public interface CloudTeamApi {

    /** Loads a player's profession and current team snapshot by UUID, including offline players. */
    CompletableFuture<PlayerData> getPlayerData(UUID playerUuid);

    /** Returns the player's selected profession, or empty when none has been selected. */
    default CompletableFuture<Optional<ProfessionData>> getProfession(UUID playerUuid) {
        return getPlayerData(playerUuid).thenApply(PlayerData::profession);
    }

    /** Returns the player's current team, or empty when the player is not in a team. */
    default CompletableFuture<Optional<TeamData>> getTeam(UUID playerUuid) {
        return getPlayerData(playerUuid).thenApply(PlayerData::team);
    }
}
