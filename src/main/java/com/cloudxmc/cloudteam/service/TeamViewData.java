package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.model.TeamApplication;
import com.cloudxmc.cloudteam.model.TeamInvitation;
import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamLogEntry;
import com.cloudxmc.cloudteam.model.ProfessionProgress;

import java.util.List;

public record TeamViewData(
        PlayerSnapshot snapshot,
        List<TeamRecord> teams,
        List<TeamMember> members,
        List<TeamInvitation> invitations,
        List<TeamApplication> applications,
        List<TeamLogEntry> logs,
        ProfessionProgress selectedProfession,
        int page,
        int pages,
        int total,
        com.cloudxmc.cloudteam.model.TeamNoticeMetadata noticeMetadata
) {
    public TeamViewData(PlayerSnapshot snapshot, List<TeamRecord> teams, List<TeamMember> members,
            List<TeamInvitation> invitations, List<TeamApplication> applications, List<TeamLogEntry> logs,
            ProfessionProgress selectedProfession, int page, int pages, int total) {
        this(snapshot, teams, members, invitations, applications, logs, selectedProfession, page, pages, total,
                com.cloudxmc.cloudteam.model.TeamNoticeMetadata.empty());
    }
    public static TeamViewData onlySnapshot(PlayerSnapshot snapshot) {
        return new TeamViewData(
                snapshot, List.of(), List.of(), List.of(), List.of(), List.of(),
                null, 0, 1, 0);
    }
}
