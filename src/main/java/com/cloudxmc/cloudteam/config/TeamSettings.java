package com.cloudxmc.cloudteam.config;

import java.util.List;

public record TeamSettings(
        int maxLevel,
        int healthPerLevel,
        List<Long> requiredExperience,
        boolean singleTeamPerPlayer
) {
    public long requiredExperience(int level) {
        if (level < 1 || level > requiredExperience.size()) return 0L;
        return requiredExperience.get(level - 1);
    }
}
