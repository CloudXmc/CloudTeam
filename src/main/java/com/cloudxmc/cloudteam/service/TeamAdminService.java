package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.TeamAdminRepository;
import com.cloudxmc.cloudteam.storage.TeamRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 所有管理员查询与写入都在 Async；只返回不可变数据。 */
public final class TeamAdminService {
    private final TeamRepository teams;
    private final TeamAdminRepository admin;
    private final TeamNameValidator validator;
    public TeamAdminService(TeamRepository teams, TeamAdminRepository admin, TeamNameValidator validator) {
        this.teams = teams;
        this.admin = admin;
        this.validator = validator;
    }
    public CompletableFuture<List<TeamRecord>> list(int page) {
        return SchedulerUtil.supplyAsync(() -> {
            try { return teams.listActiveTeams(10, page * 10, TeamBrowseFilter.ALL); }
            catch (java.sql.SQLException error) { throw new IllegalStateException(error); }
        });
    }
    public CompletableFuture<Optional<TeamRecord>> find(String identifier) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                try { return teams.findTeamById(UUID.fromString(identifier)); }
                catch (IllegalArgumentException ignored) { }
                var team = teams.findTeamByNameKey(validator.lookupKey(identifier));
                return team.isEmpty() ? team : teams.findTeamById(team.get().id());
            } catch (java.sql.SQLException error) { throw new IllegalStateException(error); }
        });
    }
    public CompletableFuture<TeamActionResult> change(UUID id, TeamAdminAction action, long value, UUID actor, String name) {
        return SchedulerUtil.supplyAsync(() -> {
            try { return admin.change(id, action, value, actor, name); }
            catch (java.sql.SQLException error) { throw new IllegalStateException(error); }
        });
    }
}
