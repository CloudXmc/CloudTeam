package com.cloudxmc.cloudteam.model;

public record TeamSettingsSnapshot(
        JoinMode joinMode,
        boolean friendlyFire,
        boolean teamChat
) {
    public enum JoinMode {
        APPLICATION,
        INVITE
    }
}
