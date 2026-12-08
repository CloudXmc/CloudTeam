package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamMember(
        UUID playerUuid,
        UUID teamId,
        String playerName,
        TeamRole role,
        int memberLevel,
        long memberExperience,
        String profession,
        int professionLevel,
        long joinedAt
) {
}
