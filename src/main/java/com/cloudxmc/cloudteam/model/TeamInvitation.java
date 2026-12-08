package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamInvitation(
        UUID id,
        UUID teamId,
        String teamName,
        String inviterName,
        UUID targetUuid,
        long createdAt,
        long expiresAt
) {
}
