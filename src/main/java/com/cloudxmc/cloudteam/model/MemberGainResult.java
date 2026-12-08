package com.cloudxmc.cloudteam.model;

public record MemberGainResult(
        Status status,
        long gainedExperience,
        int oldLevel,
        int newLevel,
        long newExperience,
        int levelCap,
        String teamName
) {
    public enum Status {
        SUCCESS,
        NOT_IN_TEAM,
        TEAM_LEVEL_CAP_REACHED,
        DAILY_CAP_REACHED,
        STORAGE_ERROR
    }
}
