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

    public long totalRequiredExperience(int level) {
        long total = 0L;
        for (int current = 1; current < Math.clamp(level, 1, maxLevel); current++) {
            total = saturatingAdd(total, requiredExperience(current));
        }
        return total;
    }

    public TeamProgression progression(long totalExperience) {
        long total = Math.max(0L, totalExperience);
        int level = 1;
        while (level < maxLevel) {
            long nextLevelAt = saturatingAdd(totalRequiredExperience(level), requiredExperience(level));
            if (nextLevelAt <= totalRequiredExperience(level) || total < nextLevelAt) break;
            level++;
        }
        long levelStart = totalRequiredExperience(level);
        long required = level >= maxLevel ? 0L : requiredExperience(level);
        long experience = level >= maxLevel ? 0L : Math.min(required, Math.max(0L, total - levelStart));
        long remaining = level >= maxLevel ? 0L : Math.max(0L, required - experience);
        int percent = required <= 0L ? (level >= maxLevel ? 100 : 0)
                : (int) Math.min(99D, (double) experience * 100D / required);
        return new TeamProgression(level, experience, required, remaining, percent,
                Math.min(total, totalRequiredExperience(maxLevel)));
    }

    public long cappedTotalExperience(long totalExperience) {
        return Math.min(Math.max(0L, totalExperience), totalRequiredExperience(maxLevel));
    }

    private static long saturatingAdd(long left, long right) {
        if (right > 0L && left > Long.MAX_VALUE - right) return Long.MAX_VALUE;
        return left + right;
    }
}
