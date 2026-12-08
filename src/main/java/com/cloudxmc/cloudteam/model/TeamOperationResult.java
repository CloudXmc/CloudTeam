package com.cloudxmc.cloudteam.model;

public record TeamOperationResult(
        Status status,
        TeamRecord team,
        long cost,
        long balance,
        long cooldownMillis
) {
    public enum Status {
        SUCCESS,
        ALREADY_IN_TEAM,
        NAME_DUPLICATE,
        INVALID_NAME,
        PROFESSION_REQUIRED,
        INVALID_TIER,
        NOT_IN_TEAM,
        NO_PERMISSION,
        ALREADY_MAX_TIER,
        CREATION_IN_PROGRESS,
        UPGRADE_IN_PROGRESS,
        ECONOMY_UNAVAILABLE,
        INSUFFICIENT_FUNDS,
        COOLDOWN,
        STORAGE_ERROR
    }

    public boolean success() {
        return status == Status.SUCCESS;
    }

    public static TeamOperationResult failure(Status status) {
        return new TeamOperationResult(status, null, 0L, 0L, 0L);
    }

    public static TeamOperationResult cooldown(long remainingMillis) {
        return new TeamOperationResult(
                Status.COOLDOWN, null, 0L, 0L, Math.max(0L, remainingMillis));
    }
}
