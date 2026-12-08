package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.config.CheckinSettings;
import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.economy.TeamEconomy;
import com.cloudxmc.cloudteam.model.CheckinResult;
import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionGainResult;
import com.cloudxmc.cloudteam.model.ProfessionActivityResult;
import com.cloudxmc.cloudteam.model.ProfessionProgress;
import com.cloudxmc.cloudteam.model.MemberGainResult;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamActionResult;
import com.cloudxmc.cloudteam.model.TeamApplication;
import com.cloudxmc.cloudteam.model.TeamInvitation;
import com.cloudxmc.cloudteam.model.TeamLogEntry;
import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamOperationResult;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamExperienceResult;
import com.cloudxmc.cloudteam.model.TeamSettingsSnapshot;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.TeamRepository;
import com.cloudxmc.cloudteam.model.TeamBrowseFilter;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class TeamService {

    private static final ZoneId CHECKIN_ZONE = ZoneId.of("Asia/Shanghai");

    private final CloudTeamConfig config;
    private final CreationSettings creationSettings;
    private final TeamNameValidator nameValidator;
    private final TeamRepository repository;
    private final TeamEconomy economy;
    private final LuckPermsService luckPerms;
    private final CheckinSettings checkinSettings;
    private final java.util.function.Consumer<TeamExperienceResult> levelUpAnnouncement;
    private final ConcurrentHashMap<UUID, Boolean> creationLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Boolean> upgradeLocks = new ConcurrentHashMap<>();

    public TeamService(
            CloudTeamConfig config,
            CreationSettings creationSettings,
            TeamNameValidator nameValidator,
            TeamRepository repository,
            TeamEconomy economy,
            LuckPermsService luckPerms
    ) {
        this(config, creationSettings, nameValidator, repository, economy, luckPerms, ignored -> { });
    }

    public TeamService(CloudTeamConfig config, CreationSettings creationSettings,
                       TeamNameValidator nameValidator, TeamRepository repository,
                       TeamEconomy economy, LuckPermsService luckPerms,
                       java.util.function.Consumer<TeamExperienceResult> levelUpAnnouncement) {
        this.config = config;
        this.creationSettings = creationSettings;
        this.nameValidator = nameValidator;
        this.repository = repository;
        this.economy = economy;
        this.luckPerms = luckPerms;
        this.checkinSettings = config.checkin();
        this.levelUpAnnouncement = levelUpAnnouncement;
    }

    public TeamNameValidator.ValidationResult validateName(String rawName) {
        return nameValidator.validate(rawName);
    }

    public CompletableFuture<Optional<TeamRecord>> findTeam(UUID playerUuid) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.findTeamByPlayer(playerUuid);
            } catch (SQLException exception) {
                throw new IllegalStateException("读取玩家团队失败", exception);
            }
        });
    }

    public CompletableFuture<PlayerSnapshot> loadSnapshot(UUID playerUuid, String playerName) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                PlayerProfile profile = repository.findProfile(playerUuid, playerName);
                Optional<TeamRecord> team = repository.findTeamByPlayer(playerUuid);
                return new PlayerSnapshot(profile, team.orElse(null));
            } catch (SQLException exception) {
                throw new IllegalStateException("读取玩家团队快照失败", exception);
            }
        });
    }

    public CompletableFuture<TeamViewData> loadViewData(
            UUID playerUuid,
            String playerName,
            String pageKey,
            Map<String, String> extra
    ) {
        return loadViewData(playerUuid, playerName, pageKey, extra, 10);
    }

    public CompletableFuture<TeamViewData> loadViewData(UUID playerUuid, String playerName,
            String pageKey, Map<String, String> extra, int requestedPageSize) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                PlayerProfile profile = repository.findProfile(playerUuid, playerName);
                TeamRecord currentTeam = repository.findTeamByPlayer(playerUuid).orElse(null);
                TeamRecord contextTeam = currentTeam;
                List<TeamRecord> teams = List.of();
                List<TeamMember> members = List.of();
                List<TeamInvitation> invitations = List.of();
                List<TeamApplication> applications = List.of();
                List<TeamLogEntry> logs = List.of();
                ProfessionProgress selectedProfession = null;
                int page = 0;
                int pages = 1;
                int total = 0;
                int pageSize = Math.clamp(requestedPageSize, 1, 54);
                int requestedPage = integer(extra.get("page"), 0);

                if ("main".equals(pageKey)) {
                    TeamBrowseFilter filter = TeamBrowseFilter.byId(
                            extra.get("team_filter"), creationSettings.tiers().keySet());
                    total = repository.countActiveTeams(filter);
                    PageWindow window = pageWindow(total, requestedPage, pageSize);
                    page = window.page();
                    pages = window.pages();
                    teams = repository.listActiveTeams(
                            pageSize, window.offset(), filter);
                }
                if ("team-view".equals(pageKey)) {
                    UUID selectedTeamId = uuid(extra.get("team_id"));
                    // 浏览页必须显式选择真实团队，不能用自己的团队填补无效目标。
                    contextTeam = selectedTeamId == null ? null
                            : repository.findTeamById(selectedTeamId).orElse(null);
                }
                if (contextTeam != null && Set.of(
                        "team-details", "members", "team-view",
                        "member-manage", "management", "invite-player"
                ).contains(pageKey)) {
                    members = repository.listMembers(contextTeam.id());
                }
                if ("invitations".equals(pageKey)) {
                    List<TeamInvitation> all = repository.listInvitations(
                            playerUuid, System.currentTimeMillis());
                    PageWindow window = pageWindow(all.size(), requestedPage, pageSize);
                    page = window.page();
                    pages = window.pages();
                    total = all.size();
                    invitations = slice(all, window.offset(), pageSize);
                }
                if (contextTeam != null && Set.of("applications", "management")
                        .contains(pageKey)) {
                    List<TeamApplication> all = repository.listApplications(
                            contextTeam.id(), System.currentTimeMillis());
                    if ("applications".equals(pageKey)) {
                        PageWindow window = pageWindow(all.size(), requestedPage, pageSize);
                        page = window.page();
                        pages = window.pages();
                        total = all.size();
                        applications = slice(all, window.offset(), pageSize);
                    } else {
                        applications = all;
                    }
                }
                if (contextTeam != null && "logs".equals(pageKey)) {
                    total = repository.countLogs(contextTeam.id());
                    PageWindow window = pageWindow(total, requestedPage, pageSize);
                    page = window.page();
                    pages = window.pages();
                    logs = repository.listLogs(
                            contextTeam.id(), pageSize, window.offset());
                }
                if ("profession-detail".equals(pageKey)) {
                    selectedProfession = ProfessionType.byId(extra.get("profession"))
                            .map(profession -> {
                                try {
                                    return repository.findProfessionProgress(
                                            playerUuid, profession);
                                } catch (SQLException exception) {
                                    throw new IllegalStateException(
                                            "读取职业详情失败", exception);
                                }
                            })
                            .orElse(null);
                }
                if ("invite-player".equals(pageKey)) {
                    page = Math.max(0, requestedPage);
                }
                return new TeamViewData(
                        new PlayerSnapshot(profile, contextTeam),
                        teams,
                        members,
                        invitations,
                        applications,
                        logs,
                        selectedProfession,
                        page,
                        pages,
                        total,
                        contextTeam != null && "notice".equals(pageKey) ? repository.noticeMetadata(contextTeam.id())
                                : com.cloudxmc.cloudteam.model.TeamNoticeMetadata.empty());
            } catch (SQLException exception) {
                throw new IllegalStateException("读取菜单动态数据失败", exception);
            }
        });
    }

    private PageWindow pageWindow(int total, int requestedPage, int pageSize) {
        int pages = Math.max(1,
                (Math.max(0, total) + pageSize - 1) / pageSize);
        int page = Math.clamp(requestedPage, 0, pages - 1);
        return new PageWindow(page, pages, total, page * pageSize);
    }

    private <T> List<T> slice(List<T> values, int offset, int size) {
        if (values.isEmpty()) return List.of();
        int from = Math.min(values.size(), Math.max(0, offset));
        int to = Math.min(values.size(), from + Math.max(1, size));
        return List.copyOf(values.subList(from, to));
    }

    private int integer(String value, int fallback) {
        try {
            return Math.max(0, Integer.parseInt(value));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private record PageWindow(int page, int pages, int total, int offset) {
    }

    public CompletableFuture<List<TeamRecord>> listTeams(int limit, int offset) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.listActiveTeams(limit, offset);
            } catch (SQLException exception) {
                throw new IllegalStateException("读取团队列表失败", exception);
            }
        });
    }

    public CompletableFuture<Optional<TeamRecord>> findTeamById(UUID teamId) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.findTeamById(teamId);
            } catch (SQLException exception) {
                throw new IllegalStateException("读取团队失败", exception);
            }
        });
    }

    public CompletableFuture<Optional<TeamRecord>> findTeamByName(String teamName) {
        TeamNameValidator.ValidationResult validation = nameValidator.validate(teamName);
        if (!validation.valid()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.findTeamByNameKey(validation.nameKey());
            } catch (SQLException exception) {
                throw new IllegalStateException("按名称读取团队失败", exception);
            }
        });
    }

    public CompletableFuture<List<TeamMember>> listMembers(UUID teamId) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.listMembers(teamId);
            } catch (SQLException exception) {
                throw new IllegalStateException("读取团队成员失败", exception);
            }
        });
    }

    public CompletableFuture<Optional<TeamMember>> findMember(UUID teamId, UUID playerUuid) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.findMember(teamId, playerUuid);
            } catch (SQLException exception) {
                throw new IllegalStateException("读取团队成员失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> invite(
            UUID teamId,
            UUID inviterUuid,
            String inviterName,
            UUID targetUuid,
            String targetName
    ) {
        long expiresAt = System.currentTimeMillis() + creationSettings.invitationValiditySeconds() * 1000L;
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.createInvitation(
                        teamId, inviterUuid, targetUuid, targetName, expiresAt);
            } catch (SQLException exception) {
                throw new IllegalStateException("创建团队邀请失败", exception);
            }
        });
    }

    public CompletableFuture<List<TeamInvitation>> listInvitations(UUID targetUuid) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.listInvitations(targetUuid, System.currentTimeMillis());
            } catch (SQLException exception) {
                throw new IllegalStateException("读取团队邀请失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> resolveInvitation(
            UUID invitationId,
            UUID targetUuid,
            String targetName,
            boolean accept
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.resolveInvitation(
                        invitationId, targetUuid, targetName, accept,
                        creationSettings.membershipCooldownMillis());
            } catch (SQLException exception) {
                throw new IllegalStateException("处理团队邀请失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> apply(
            UUID teamId,
            UUID playerUuid,
            String playerName,
            String message
    ) {
        long expiresAt = System.currentTimeMillis() + creationSettings.applicationValiditySeconds() * 1000L;
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.createApplication(
                        teamId, playerUuid, playerName, message, expiresAt);
            } catch (SQLException exception) {
                throw new IllegalStateException("提交入队申请失败", exception);
            }
        });
    }

    public CompletableFuture<List<TeamApplication>> listApplications(UUID teamId) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.listApplications(teamId, System.currentTimeMillis());
            } catch (SQLException exception) {
                throw new IllegalStateException("读取入队申请失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> resolveApplication(
            UUID applicationId,
            UUID actorUuid,
            boolean accept
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.resolveApplication(
                        applicationId, actorUuid, accept,
                        creationSettings.membershipCooldownMillis());
            } catch (SQLException exception) {
                throw new IllegalStateException("处理入队申请失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> transferLeader(
            UUID teamId,
            UUID actorUuid,
            UUID targetUuid
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.transferLeader(teamId, actorUuid, targetUuid);
            } catch (SQLException exception) {
                throw new IllegalStateException("转让队长失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> kickMember(
            UUID teamId,
            UUID actorUuid,
            UUID targetUuid
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.kickMember(teamId, actorUuid, targetUuid);
            } catch (SQLException exception) {
                throw new IllegalStateException("移出成员失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> leaveTeam(
            UUID teamId,
            UUID playerUuid,
            String playerName
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.leaveTeam(teamId, playerUuid, playerName);
            } catch (SQLException exception) {
                throw new IllegalStateException("退出团队失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> disbandTeam(UUID teamId, UUID actorUuid) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.disbandTeam(teamId, actorUuid);
            } catch (SQLException exception) {
                throw new IllegalStateException("解散团队失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> updateNotice(
            UUID teamId, UUID actorUuid, String notice
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.updateNotice(teamId, actorUuid, notice);
            } catch (SQLException exception) {
                throw new IllegalStateException("更新团队公告失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> updateDescription(
            UUID teamId, UUID actorUuid, String description
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.updateDescription(teamId, actorUuid, description);
            } catch (SQLException exception) {
                throw new IllegalStateException("更新团队描述失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> updateName(
            UUID teamId,
            UUID actorUuid,
            String rawName
    ) {
        TeamNameValidator.ValidationResult validation = nameValidator.validate(rawName);
        if (!validation.valid()) {
            return CompletableFuture.completedFuture(TeamActionResult.failure(
                    TeamActionResult.Status.INVALID_NAME));
        }
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.updateName(
                        teamId, actorUuid, validation.displayName(), validation.nameKey());
            } catch (SQLException exception) {
                throw new IllegalStateException("更新团队名称失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> updateSettings(
            UUID teamId,
            UUID actorUuid,
            TeamSettingsSnapshot settings
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.updateSettings(teamId, actorUuid, settings);
            } catch (SQLException exception) {
                throw new IllegalStateException("更新团队设置失败", exception);
            }
        });
    }

    public CompletableFuture<TeamActionResult> updateLogo(
            UUID teamId,
            UUID actorUuid,
            String logoData
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.updateLogo(teamId, actorUuid, logoData);
            } catch (SQLException exception) {
                throw new IllegalStateException("更新团队队标失败", exception);
            }
        });
    }

    public CompletableFuture<PlayerProfile> saveProfession(
            UUID playerUuid,
            String playerName,
            ProfessionType profession
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                repository.saveProfession(playerUuid, playerName, profession);
                return repository.findProfile(playerUuid, playerName);
            } catch (SQLException exception) {
                throw new IllegalStateException("保存玩家职业失败", exception);
            }
        });
    }

    public CompletableFuture<TeamOperationResult> createTeam(
            UUID playerUuid,
            String playerName,
            int capacity,
            String rawName
    ) {
        if (creationLocks.putIfAbsent(playerUuid, Boolean.TRUE) != null) {
            return CompletableFuture.completedFuture(
                    TeamOperationResult.failure(TeamOperationResult.Status.CREATION_IN_PROGRESS));
        }
        TeamTier tier = creationSettings.tier(capacity);
        if (tier == null) {
            creationLocks.remove(playerUuid);
            return CompletableFuture.completedFuture(
                    TeamOperationResult.failure(TeamOperationResult.Status.INVALID_TIER));
        }
        TeamNameValidator.ValidationResult name = nameValidator.validate(rawName);
        if (!name.valid()) {
            creationLocks.remove(playerUuid);
            return CompletableFuture.completedFuture(
                    TeamOperationResult.failure(TeamOperationResult.Status.INVALID_NAME));
        }

        CompletableFuture<TeamOperationResult> future = SchedulerUtil.supplyAsync(() ->
                createTeamBlocking(playerUuid, playerName, name, tier));
        future.whenComplete((ignored, throwable) -> creationLocks.remove(playerUuid));
        return future;
    }

    public CompletableFuture<TeamOperationResult> upgradeTier(
            UUID playerUuid,
            int targetCapacity
    ) {
        TeamTier targetTier = creationSettings.tier(targetCapacity);
        if (targetTier == null || targetTier.memberLimit() < 3
                || targetTier.memberLimit() > 10) {
            return CompletableFuture.completedFuture(
                    TeamOperationResult.failure(TeamOperationResult.Status.INVALID_TIER));
        }
        if (upgradeLocks.putIfAbsent(playerUuid, Boolean.TRUE) != null) {
            return CompletableFuture.completedFuture(
                    TeamOperationResult.failure(
                            TeamOperationResult.Status.UPGRADE_IN_PROGRESS));
        }
        CompletableFuture<TeamOperationResult> future = SchedulerUtil.supplyAsync(
                () -> upgradeTierBlocking(playerUuid, targetTier));
        future.whenComplete((ignored, throwable) -> upgradeLocks.remove(playerUuid));
        return future;
    }

    public CompletableFuture<TeamActionResult> updateRecruiting(
            UUID teamId,
            UUID actorUuid,
            boolean recruiting
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.updateRecruiting(teamId, actorUuid, recruiting);
            } catch (SQLException exception) {
                throw new IllegalStateException("更新团队招募状态失败", exception);
            }
        });
    }

    public CompletableFuture<Boolean> checkedInToday(UUID playerUuid) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.hasCheckedIn(playerUuid, LocalDate.now(CHECKIN_ZONE));
            } catch (SQLException exception) {
                throw new IllegalStateException("读取今日签到状态失败", exception);
            }
        });
    }

    public CompletableFuture<CheckinResult> checkIn(UUID playerUuid) {
        if (!config.professionsProgressionEnabled()) {
            return CompletableFuture.completedFuture(
                    new CheckinResult(CheckinResult.Status.PROGRESSION_DISABLED, 0L, 0, 0));
        }
        return SchedulerUtil.supplyAsync(() -> {
            try {
                Optional<TeamRecord> team = repository.findTeamByPlayer(playerUuid);
                if (team.isEmpty()) {
                    return new CheckinResult(CheckinResult.Status.NOT_IN_TEAM, 0L, 0, 0);
                }
                String group = luckPerms.primaryGroup(playerUuid);
                long progress = Math.max(1L, Math.round(
                        checkinSettings.defaultProgress() * luckPerms.multiplier(group)));
                CheckinResult result = repository.checkIn(
                        playerUuid,
                        team.get().id(),
                        LocalDate.now(CHECKIN_ZONE),
                        progress,
                        group);
                if (result.status() == CheckinResult.Status.SUCCESS && result.newLevel() > result.oldLevel()) {
                    levelUpAnnouncement.accept(new TeamExperienceResult(team.get().id(), team.get().name(),
                            result.progress(), result.oldLevel(), result.newLevel()));
                }
                return result;
            } catch (SQLException exception) {
                throw new IllegalStateException("团队签到失败", exception);
            }
        });
    }

    public CompletableFuture<ProfessionActivityResult> gainProfessionExperience(
            UUID playerUuid,
            String playerName,
            ProfessionType profession,
            long amount
    ) {
        return gainProfessionExperience(playerUuid, playerName, profession, amount, System.currentTimeMillis());
    }

    public CompletableFuture<ProfessionActivityResult> gainProfessionExperience(UUID playerUuid,
            String playerName, ProfessionType profession, long amount, long occurredAt) {
        if (!config.professions().progressionEnabled()) {
            return CompletableFuture.completedFuture(new ProfessionActivityResult(
                    new ProfessionGainResult(
                            ProfessionGainResult.Status.DISABLED, 0L, 1, 1, 0L, 0L),
                    null));
        }
        return SchedulerUtil.supplyAsync(() -> {
            try {
                Optional<TeamRecord> team = repository.findTeamByPlayer(playerUuid);
                if (team.isEmpty()) {
                    return new ProfessionActivityResult(
                            new ProfessionGainResult(
                                    ProfessionGainResult.Status.NOT_IN_TEAM,
                                    0L, 1, 1, 0L, 0L),
                            null);
                }
                ProfessionGainResult gained = repository.gainProfessionExperience(
                        playerUuid,
                        playerName,
                        profession,
                        amount,
                        LocalDate.now(CHECKIN_ZONE),
                        config.professions(), occurredAt);
                long ratio = config.teamProfessionExperienceRatioPercent();
                long teamProgress = ratio <= 0L || gained.gainedExperience() <= 0L
                        ? 0L
                        : Math.max(1L, Math.round(
                                gained.gainedExperience() * ratio / 100.0D));
                TeamExperienceResult teamResult = teamProgress <= 0L
                        ? null
                        : repository.addTeamExperience(
                                team.get().id(), teamProgress, config.team())
                                .orElse(null);
                if (teamResult != null && teamResult.leveledUp()) levelUpAnnouncement.accept(teamResult);
                return new ProfessionActivityResult(gained, teamResult);
            } catch (SQLException exception) {
                throw new IllegalStateException("增加职业经验失败", exception);
            }
        });
    }

    public CompletableFuture<Boolean> discoverBiome(UUID playerUuid, String biomeKey) {
        if (!config.professions().progressionEnabled()) {
            return CompletableFuture.completedFuture(false);
        }
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.discoverBiome(playerUuid, biomeKey);
            } catch (SQLException exception) {
                throw new IllegalStateException("记录生物群系发现失败", exception);
            }
        });
    }

    public CompletableFuture<MemberGainResult> addMemberExperience(
            UUID playerUuid,
            long amount
    ) {
        return addMemberExperience(playerUuid, amount, null, Long.MAX_VALUE);
    }

    public CompletableFuture<MemberGainResult> addMemberExperience(
            UUID playerUuid, long amount, UUID expectedTeam, long joinedBefore
    ) {
        if (!config.professions().progressionEnabled()) {
            return CompletableFuture.completedFuture(new MemberGainResult(
                    MemberGainResult.Status.NOT_IN_TEAM, 0L, 1, 1, 0L, 0, ""));
        }
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.addMemberExperience(
                        playerUuid,
                        amount,
                        LocalDate.now(CHECKIN_ZONE),
                        config.members(), expectedTeam, joinedBefore);
            } catch (SQLException exception) {
                throw new IllegalStateException("增加成员经验失败", exception);
            }
        });
    }

    public CompletableFuture<Boolean> claimProfessionMilestone(
            UUID playerUuid,
            ProfessionType profession,
            int level
    ) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.claimProfessionMilestone(playerUuid, profession, level);
            } catch (SQLException exception) {
                throw new IllegalStateException("领取职业等级里程碑失败", exception);
            }
        });
    }

    public int healthBonus(TeamRecord team) {
        return team == null ? 0 : Math.min(
                config.team().maxLevel() * config.team().healthPerLevel(),
                team.level() * config.team().healthPerLevel());
    }

    public int memberLevelCap(TeamRecord team) {
        return team == null ? 0 : Math.min(100, team.level() * 10);
    }

    public long requiredExperience(TeamRecord team) {
        if (team == null || team.level() >= config.team().maxLevel()) return 0L;
        return config.team().requiredExperience(team.level());
    }

    private UUID uuid(String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private TeamOperationResult createTeamBlocking(
            UUID playerUuid,
            String playerName,
            TeamNameValidator.ValidationResult name,
            TeamTier tier
    ) {
        if (!economy.available() && tier.cost() > 0L && config.requireVault()) {
            return TeamOperationResult.failure(
                    TeamOperationResult.Status.ECONOMY_UNAVAILABLE);
        }
        try {
            PlayerProfile profile = repository.findProfile(playerUuid, playerName);
            if (profile.profession() == null) {
                return TeamOperationResult.failure(
                        TeamOperationResult.Status.PROFESSION_REQUIRED);
            }
        } catch (SQLException exception) {
            return TeamOperationResult.failure(TeamOperationResult.Status.STORAGE_ERROR);
        }
        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(playerUuid);
        double balance = economy.available() ? economy.balance(offlinePlayer) : 0.0D;
        if (tier.cost() > 0L && balance < tier.cost()) {
            return new TeamOperationResult(
                    TeamOperationResult.Status.INSUFFICIENT_FUNDS,
                    null,
                    tier.cost(),
                    Math.max(0L, Math.round(balance)),
                    0L);
        }

        TeamRepository.ReservationResult reservation = null;
        boolean withdrawn = false;
        boolean activated = false;
        try {
            reservation = repository.reserveTeam(
                    playerUuid,
                    playerName,
                    name.displayName(),
                    name.nameKey(),
                    tier,
                    tier.cost());
            if (!reservation.success()) {
                if (reservation.alreadyInTeam()) {
                    return TeamOperationResult.failure(
                            TeamOperationResult.Status.ALREADY_IN_TEAM);
                }
                if (reservation.cooldown()) {
                    return TeamOperationResult.cooldown(
                            reservation.cooldownMillis());
                }
                if (reservation.duplicateName()) {
                    return TeamOperationResult.failure(
                            TeamOperationResult.Status.NAME_DUPLICATE);
                }
                return TeamOperationResult.failure(TeamOperationResult.Status.STORAGE_ERROR);
            }

            if (tier.cost() > 0L) {
                TeamEconomy.WithdrawResult withdraw = economy.withdraw(offlinePlayer, tier.cost());
                if (withdraw.status() == TeamEconomy.WithdrawResult.Status.INSUFFICIENT_FUNDS) {
                    repository.cancelReservation(reservation.teamId(), reservation.paymentId());
                    return new TeamOperationResult(
                            TeamOperationResult.Status.INSUFFICIENT_FUNDS,
                            null,
                            tier.cost(),
                            Math.max(0L, Math.round(withdraw.balance())),
                            0L);
                }
                if (!withdraw.success()) {
                    repository.cancelReservation(reservation.teamId(), reservation.paymentId());
                    return TeamOperationResult.failure(
                            TeamOperationResult.Status.ECONOMY_UNAVAILABLE);
                }
                withdrawn = true;
                repository.markPaymentWithdrawn(reservation.paymentId());
            }

            repository.activateReservedTeam(
                    reservation.teamId(),
                    reservation.paymentId(),
                    playerUuid,
                    playerName,
                    creationSettings.membershipCooldownMillis());
            // 激活事务已经提交；后续展示查询失败时不能再退款，否则会形成免费团队。
            activated = true;
            TeamRecord team = repository.findTeamByPlayer(playerUuid)
                    .orElseThrow(() -> new SQLException("团队激活后未找到记录"));
            return new TeamOperationResult(
                    TeamOperationResult.Status.SUCCESS,
                    team,
                    tier.cost(),
                    Math.max(0L, Math.round(balance - tier.cost())),
                    0L);
        } catch (SQLException | RuntimeException exception) {
            if (reservation != null && !activated) {
                if (withdrawn && creationSettings.refundOnCreateFailure()) {
                    economy.deposit(offlinePlayer, tier.cost());
                    try {
                        repository.markPaymentRefunded(reservation.paymentId());
                    } catch (SQLException ignored) {
                    }
                }
                repository.cancelReservation(reservation.teamId(), reservation.paymentId());
            } else if (activated) {
                // 激活成功但展示查询失败只记录异常，保持已扣款与已创建团队一致。
                Bukkit.getLogger().warning("[CloudTeam] 团队已激活但创建结果读取失败，未执行退款："
                        + reservation.teamId());
            }
            return TeamOperationResult.failure(TeamOperationResult.Status.STORAGE_ERROR);
        }
    }

    private TeamOperationResult upgradeTierBlocking(
            UUID playerUuid,
            TeamTier targetTier
    ) {
        boolean withdrawn = false;
        boolean committed = false;
        long upgradeCost = 0L;
        try {
            Optional<TeamRecord> optional = repository.findTeamByPlayer(playerUuid);
            if (optional.isEmpty()) {
                return TeamOperationResult.failure(
                        TeamOperationResult.Status.NOT_IN_TEAM);
            }
            TeamRecord team = optional.get();
            if (!team.leaderUuid().equals(playerUuid)) {
                return TeamOperationResult.failure(
                        TeamOperationResult.Status.NO_PERMISSION);
            }
            if (targetTier.memberLimit() <= team.memberLimit()) {
                return TeamOperationResult.failure(
                        targetTier.memberLimit() == team.memberLimit()
                                ? TeamOperationResult.Status.ALREADY_MAX_TIER
                                : TeamOperationResult.Status.INVALID_TIER);
            }
            TeamTier currentTier = creationSettings.tier(team.memberLimit());
            if (currentTier == null) {
                return TeamOperationResult.failure(
                        TeamOperationResult.Status.INVALID_TIER);
            }
            upgradeCost = creationSettings.upgradeCost(team.memberLimit(), targetTier.memberLimit());
            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(playerUuid);
            if (upgradeCost > 0L
                    && !economy.available()
                    && config.requireVault()) {
                return TeamOperationResult.failure(
                        TeamOperationResult.Status.ECONOMY_UNAVAILABLE);
            }
            double balance = economy.available()
                    ? economy.balance(offlinePlayer) : 0.0D;
            if (upgradeCost > 0L && balance < upgradeCost) {
                return new TeamOperationResult(
                        TeamOperationResult.Status.INSUFFICIENT_FUNDS,
                        team, upgradeCost, Math.max(0L, Math.round(balance)), 0L);
            }
            if (upgradeCost > 0L) {
                TeamEconomy.WithdrawResult withdraw =
                        economy.withdraw(offlinePlayer, upgradeCost);
                if (!withdraw.success()) {
                    TeamOperationResult.Status status =
                            withdraw.status()
                                    == TeamEconomy.WithdrawResult.Status.INSUFFICIENT_FUNDS
                                    ? TeamOperationResult.Status.INSUFFICIENT_FUNDS
                                    : TeamOperationResult.Status.ECONOMY_UNAVAILABLE;
                    return new TeamOperationResult(
                            status, team, upgradeCost,
                            Math.max(0L, Math.round(withdraw.balance())), 0L);
                }
                withdrawn = true;
            }
            TeamActionResult result = repository.upgradeTier(
                    team.id(), playerUuid, team.memberLimit(), targetTier.memberLimit());
            if (!result.success()) {
                if (withdrawn) {
                    // 在退款调用前清除标记，第三方接口抛错时也不能重复退款。
                    withdrawn = false;
                    refundUpgrade(offlinePlayer, upgradeCost);
                }
                return TeamOperationResult.failure(switch (result.status()) {
                    case NO_PERMISSION -> TeamOperationResult.Status.NO_PERMISSION;
                    case INVALID_TIER -> TeamOperationResult.Status.INVALID_TIER;
                    case NOT_FOUND -> TeamOperationResult.Status.NOT_IN_TEAM;
                    default -> TeamOperationResult.Status.STORAGE_ERROR;
                });
            }
            // 提交后不能再因展示快照读取失败而退款，否则会造成免费升级。
            committed = true;
            TeamRecord upgraded = new TeamRecord(
                    team.id(), team.name(), team.nameKey(), team.creatorUuid(),
                    team.creatorName(), team.leaderUuid(), team.leaderName(),
                    targetTier.memberLimit(), team.level(), team.experience(), team.totalExperience(),
                    team.notice(), team.description(), team.logoData(), team.settings(),
                    team.recruiting(), team.memberCount(), team.createdAt(),
                    System.currentTimeMillis());
            return new TeamOperationResult(
                    TeamOperationResult.Status.SUCCESS,
                    upgraded,
                    upgradeCost,
                    Math.max(0L, Math.round(balance - upgradeCost)),
                    0L);
        } catch (SQLException | RuntimeException exception) {
            if (withdrawn && !committed) {
                refundUpgrade(Bukkit.getOfflinePlayer(playerUuid), upgradeCost);
            }
            return TeamOperationResult.failure(
                    TeamOperationResult.Status.STORAGE_ERROR);
        }
    }

    private void refundUpgrade(OfflinePlayer player, long amount) {
        try {
            if (economy.deposit(player, amount)) return;
        } catch (RuntimeException exception) {
            Bukkit.getLogger().warning("[CloudTeam] 档位退款接口异常：" + exception.getMessage());
        }
        Bukkit.getLogger().severe("[CloudTeam] 档位退款失败，请人工核对玩家 "
                + player.getUniqueId() + "，应退金额：" + amount);
    }
}
