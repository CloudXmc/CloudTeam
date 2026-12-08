package com.cloudxmc.cloudteam.config;

import java.util.List;
import java.util.Map;

public record ProfessionSettings(
        boolean progressionEnabled,
        int maxLevel,
        long dailyExperienceCap,
        List<Long> requiredExperience,
        Map<String, Long> actionExperience,
        Map<String, Map<Integer, List<String>>> milestoneCommands
) {
    public long requiredExperience(int level) {
        if (level < 0 || Math.max(1, level) > requiredExperience.size()) return 0L;
        return requiredExperience.get(Math.max(1, level) - 1);
    }

    public long actionExperience(String professionId) {
        return actionExperience.getOrDefault(professionId, 1L);
    }

    public List<String> commandsFor(String professionId, int level) {
        return milestoneCommands
                .getOrDefault(professionId, Map.of())
                .getOrDefault(level, List.of());
    }
}
