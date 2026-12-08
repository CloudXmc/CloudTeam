package com.cloudxmc.cloudteam.model;

public record CheckinResult(
        Status status,
        long progress,
        int oldLevel,
        int newLevel
) {
    public enum Status {
        SUCCESS,
        ALREADY_CHECKED_IN,
        NOT_IN_TEAM,
        PROGRESSION_DISABLED,
        STORAGE_ERROR
    }
}
