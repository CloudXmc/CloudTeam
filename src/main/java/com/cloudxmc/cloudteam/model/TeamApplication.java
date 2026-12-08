package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamApplication(
        UUID id,
        UUID teamId,
        UUID playerUuid,
        String playerName,
        String professionName,
        int professionLevel,
        String message,
        long createdAt,
        long expiresAt
) {
}
