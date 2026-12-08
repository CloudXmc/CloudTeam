package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionProgress;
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
        ProfessionProgress detailProfession,
        Map<String, String> extra
) {
}
