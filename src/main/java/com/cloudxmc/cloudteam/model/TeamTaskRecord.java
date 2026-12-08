package com.cloudxmc.cloudteam.model;

import java.util.UUID;

public record TeamTaskRecord(
        UUID id,
        UUID playerUuid,
        UUID teamId,
        TeamTaskType type,
        String status,
        long progress,
        long target,
        long acceptedAt,
        long deadlineAt,
        Long completedAt
) {
    public boolean active() {
        return "ACTIVE".equals(status);
    }

    public boolean expired(long now) {
        return active() && deadlineAt <= now;
    }

    public int progressPercent() {
        return target <= 0L ? 100
                : (int) Math.min(100D, Math.floor(Math.max(0L, progress) * 100.0D / target));
    }
}
