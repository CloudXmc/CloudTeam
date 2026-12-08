package com.cloudxmc.cloudteam.config;

public record CheckinSettings(
        long defaultProgress,
        double vipMultiplier,
        double svipMultiplier,
        String defaultGroup,
        String vipGroup,
        String svipGroup
) {
}
