package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamLogEntry(
        UUID id,
        UUID teamId,
        String actorName,
        String actionType,
        String detail,
        long createdAt
) {
}
