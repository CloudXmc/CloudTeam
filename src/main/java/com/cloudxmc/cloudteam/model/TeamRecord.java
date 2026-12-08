package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamRecord(
        UUID id,
        String name,
        String nameKey,
        UUID leaderUuid,
        String leaderName,
        int memberLimit,
        int level,
        long experience,
        String notice,
        String description,
        String logoData,
        TeamSettingsSnapshot settings,
        int memberCount,
        long createdAt,
        long updatedAt
) {
}
