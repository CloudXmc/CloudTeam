package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamInvitation(
        UUID id,
        UUID teamId,
        String teamName,
        String inviterName,
        UUID targetUuid,
        long createdAt,
        long expiresAt,
        String leaderName,
        int memberCount,
        int memberLimit
) {
    public TeamInvitation(UUID id, UUID teamId, String teamName, String inviterName,
                          UUID targetUuid, long createdAt, long expiresAt) {
        this(id, teamId, teamName, inviterName, targetUuid, createdAt, expiresAt, "-", 0, 0);
    }
}
