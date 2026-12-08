package com.cloudxmc.cloudteam.config;

public record MemberSettings(
        int maxLevel,
        int levelsPerTeamLevel,
        long onlineExperiencePerMinute,
        long dailyExperienceCap,
        long professionExperienceRatioPercent,
        long levelExperienceBase,
        long levelExperienceStep
) {
    public long requiredExperience(int level) {
        return Math.max(1L, levelExperienceBase + Math.max(0, level - 1) * levelExperienceStep);
    }
}
