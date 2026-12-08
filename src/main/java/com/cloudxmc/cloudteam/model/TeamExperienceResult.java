package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamExperienceResult(
        UUID teamId,
        String teamName,
        long progress,
        int oldLevel,
        int newLevel
) {
    public boolean leveledUp() {
        return newLevel > oldLevel;
    }
}
