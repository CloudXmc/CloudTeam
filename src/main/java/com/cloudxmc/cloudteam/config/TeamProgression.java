package com.cloudxmc.cloudteam.config;

public record TeamProgression(
        int level,
        long experience,
        long requiredExperience,
        long remainingExperience,
        int percent,
        long totalExperience
) {
}
