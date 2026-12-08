package com.cloudxmc.cloudteam.config;

import java.util.List;
import java.util.Map;

public record ProfessionSettings(
        boolean progressionEnabled,
        int maxLevel,
        long dailyExperienceCap,
        List<Long> requiredExperience,
        Map<String, Long> actionExperience
) {
    public long requiredExperience(int level) {
        if (level < 1 || level > requiredExperience.size()) return 0L;
        return requiredExperience.get(level - 1);
    }

    public long actionExperience(String professionId) {
        return actionExperience.getOrDefault(professionId, 1L);
    }
}
