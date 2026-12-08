package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamRecord(
        UUID id,
        String name,
        String nameKey,
        UUID creatorUuid,
        String creatorName,
        UUID leaderUuid,
        String leaderName,
        int memberLimit,
        int level,
        long experience,
        long totalExperience,
        String notice,
        String description,
        String logoData,
        TeamSettingsSnapshot settings,
        boolean recruiting,
        int memberCount,
        long createdAt,
        long updatedAt
) {
}
