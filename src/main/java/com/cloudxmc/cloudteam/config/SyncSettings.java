package com.cloudxmc.cloudteam.config;

public record SyncSettings(
        boolean enabled,
        int pollIntervalSeconds,
        int retentionHours
) {
}
