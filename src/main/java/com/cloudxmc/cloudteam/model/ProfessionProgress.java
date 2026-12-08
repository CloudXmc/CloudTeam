package com.cloudxmc.cloudteam.model;

public record ProfessionProgress(
        ProfessionType profession,
        int level,
        long experience,
        long dailyExperience
) {
}
