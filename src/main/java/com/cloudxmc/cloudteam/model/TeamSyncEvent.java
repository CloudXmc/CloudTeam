package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamSyncEvent(
        UUID eventId,
        String serverId,
        UUID teamId,
        String eventType,
        String payload,
        long createdAt,
        long expiresAt
) {
}
