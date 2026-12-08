package com.cloudxmc.cloudteam.model;

public record ProfessionGainResult(
        Status status,
        long gainedExperience,
        int oldLevel,
        int newLevel,
        long newExperience,
        long dailyExperience
) {
    public enum Status {
        SUCCESS,
        DAILY_CAP_REACHED,
        MAX_LEVEL,
        NOT_IN_TEAM,
        NOT_SELECTED,
        DISABLED,
        STORAGE_ERROR
    }
}
