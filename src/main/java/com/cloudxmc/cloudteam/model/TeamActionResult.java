package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamActionResult(
        Status status,
        UUID teamId,
        String detail
) {
    public enum Status {
        SUCCESS,
        NOT_IN_TEAM,
        NO_PERMISSION,
        TARGET_NOT_MEMBER,
        TARGET_ALREADY_IN_TEAM,
        TEAM_FULL,
        DUPLICATE_PENDING,
        RECRUITING_CLOSED,
        NOT_FOUND,
        EXPIRED,
        NAME_DUPLICATE,
        INVALID_NAME,
        PROFESSION_REQUIRED,
        COOLDOWN,
        LEADER_CANNOT_LEAVE,
        INVALID_TARGET,
        INVALID_TIER,
        STORAGE_ERROR
    }

    public boolean success() {
        return status == Status.SUCCESS;
    }

    public static TeamActionResult success(UUID teamId) {
        return new TeamActionResult(Status.SUCCESS, teamId, null);
    }

    public static TeamActionResult failure(Status status) {
        return new TeamActionResult(status, null, null);
    }
}
