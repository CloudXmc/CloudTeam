package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.TeamRecord;

import java.util.Map;
import java.util.UUID;

public record MenuContext(
        UUID playerUuid,
        String playerName,
        PlayerProfile profile,
        TeamRecord team,
        int selectedCapacity,
        String teamNameInput,
        double playerBalance,
        String lpGroup,
        String confirmTitle,
        String confirmDescription,
        String confirmWarning,
        Map<String, String> extra
) {
}
