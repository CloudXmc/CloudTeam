package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.TeamRecord;

public record PlayerSnapshot(PlayerProfile profile, TeamRecord team) {
}
