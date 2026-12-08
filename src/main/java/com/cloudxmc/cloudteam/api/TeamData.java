package com.cloudxmc.cloudteam.api;

import java.util.UUID;

/** Immutable current team snapshot. */
public record TeamData(
        UUID teamId,
        String name,
        UUID leaderUuid,
        String leaderName,
        int memberCount,
        int memberLimit,
        int level,
        long totalExperience,
        boolean recruiting
) { }
