package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.model.TeamApplication;
import com.cloudxmc.cloudteam.model.TeamInvitation;
import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamLogEntry;

import java.util.List;

public record TeamViewData(
        PlayerSnapshot snapshot,
        List<TeamRecord> teams,
        List<TeamMember> members,
        List<TeamInvitation> invitations,
        List<TeamApplication> applications,
        List<TeamLogEntry> logs
) {
    public static TeamViewData onlySnapshot(PlayerSnapshot snapshot) {
        return new TeamViewData(
                snapshot, List.of(), List.of(), List.of(), List.of(), List.of());
    }
}
