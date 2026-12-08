package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.config.CheckinSettings;
import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.economy.TeamEconomy;
import com.cloudxmc.cloudteam.model.CheckinResult;
import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamOperationResult;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.TeamRepository;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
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
    private final ConcurrentHashMap<UUID, Boolean> creationLocks = new ConcurrentHashMap<>();

    public TeamService(
            CloudTeamConfig config,
            CreationSettings creationSettings,
            TeamNameValidator nameValidator,
            TeamRepository repository,
            TeamEconomy economy,
            LuckPermsService luckPerms
    ) {
        this.config = config;
        this.creationSettings = creationSettings;
        this.nameValidator = nameValidator;
        this.repository = repository;
        this.economy = economy;
        this.luckPerms = luckPerms;
        this.checkinSettings = config.checkin();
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
                return repository.checkIn(
                        playerUuid,
                        team.get().id(),
                        LocalDate.now(CHECKIN_ZONE),
                        progress,
                        group);
            } catch (SQLException exception) {
                throw new IllegalStateException("团队签到失败", exception);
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
                    Math.max(0L, Math.round(balance)));
        }

        TeamRepository.ReservationResult reservation = null;
        boolean withdrawn = false;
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
                            Math.max(0L, Math.round(withdraw.balance())));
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
                    playerName);
            TeamRecord team = repository.findTeamByPlayer(playerUuid)
                    .orElseThrow(() -> new SQLException("团队激活后未找到记录"));
            return new TeamOperationResult(
                    TeamOperationResult.Status.SUCCESS,
                    team,
                    tier.cost(),
                    Math.max(0L, Math.round(balance - tier.cost())));
        } catch (SQLException | RuntimeException exception) {
            if (reservation != null) {
                if (withdrawn && creationSettings.refundOnCreateFailure()) {
                    economy.deposit(offlinePlayer, tier.cost());
                    try {
                        repository.markPaymentRefunded(reservation.paymentId());
                    } catch (SQLException ignored) {
                    }
                }
                repository.cancelReservation(reservation.teamId(), reservation.paymentId());
            }
            return TeamOperationResult.failure(TeamOperationResult.Status.STORAGE_ERROR);
        }
    }
}
