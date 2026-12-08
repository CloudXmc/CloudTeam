package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.TeamTaskRepository;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class TeamTaskService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final CloudTeamPlugin plugin;
    private final TeamService teamService;
    private final TeamTaskRepository repository;
    private final ConcurrentHashMap<UUID, TeamTaskRecord> activeTasks =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Scoreboard> scoreboards =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Scoreboard> previousScoreboards =
            new ConcurrentHashMap<>();
    private final AtomicLong lastValidation = new AtomicLong();
    private SchedulerUtil.Cancelable ticker;

    public TeamTaskService(
            CloudTeamPlugin plugin,
            TeamService teamService,
            TeamTaskRepository repository
    ) {
        this.plugin = plugin;
        this.teamService = teamService;
        this.repository = repository;
    }

    public void start() {
        stop();
        ticker = SchedulerUtil.runAsyncTimer(this::tick, 20L, 20L);
        for (Player player : Bukkit.getOnlinePlayers()) {
            restore(player);
        }
    }

    public void stop() {
        if (ticker != null) {
            ticker.cancel();
            ticker = null;
        }
        for (UUID playerUuid : scoreboards.keySet()) {
            Player player = Bukkit.getPlayer(playerUuid);
            if (player != null) {
                SchedulerUtil.runAtEntity(player, () -> clearBoard(player));
            } else {
                scoreboards.remove(playerUuid);
                previousScoreboards.remove(playerUuid);
            }
        }
        activeTasks.clear();
    }

    public TeamTaskRecord activeTask(UUID playerUuid) {
        return activeTasks.get(playerUuid);
    }

    public void showTask(Player player, TeamTaskRecord task) {
        SchedulerUtil.runAtEntity(player, () -> showBoard(player, task));
    }

    public CompletableFuture<AcceptResult> accept(
            Player player,
            TeamTaskType type
    ) {
        UUID playerUuid = player.getUniqueId();
        String playerName = player.getName();
        return teamService.findTeam(playerUuid).thenCompose(team ->
                SchedulerUtil.supplyAsync(() -> {
                    if (team.isEmpty()) {
                        return new AcceptResult(
                                AcceptStatus.NOT_IN_TEAM, null);
                    }
                    try {
                        var created = repository.create(
                                playerUuid, team.get().id(), type,
                                System.currentTimeMillis());
                        if (created.isEmpty()) {
                            return new AcceptResult(
                                    AcceptStatus.ALREADY_ACTIVE, null);
                        }
                        activeTasks.put(playerUuid, created.get());
                        return new AcceptResult(AcceptStatus.SUCCESS, created.get());
                    } catch (SQLException exception) {
                        plugin.getLogger().warning("接受团队任务失败："
                                + exception.getMessage());
                        return new AcceptResult(AcceptStatus.STORAGE_ERROR, null);
                    }
                }));
    }

    public void restore(Player player) {
        UUID playerUuid = player.getUniqueId();
        SchedulerUtil.runAsync(() -> {
            try {
                long now = System.currentTimeMillis();
                var active = repository.findActive(playerUuid, now);
                if (active.isEmpty()) {
                    activeTasks.remove(playerUuid);
                    return;
                }
                TeamTaskRecord task = active.get();
                if (task.expired(now)) {
                    repository.failExpired(playerUuid, now);
                    activeTasks.remove(playerUuid);
                    return;
                }
                activeTasks.put(playerUuid, task);
                SchedulerUtil.runAtEntity(player, () -> showBoard(player, task));
            } catch (SQLException exception) {
                plugin.getLogger().warning("恢复团队任务失败："
                        + exception.getMessage());
            }
        });
    }

    public void playerQuit(Player player) {
        activeTasks.remove(player.getUniqueId());
        scoreboards.remove(player.getUniqueId());
        previousScoreboards.remove(player.getUniqueId());
    }

    public void addProgress(UUID playerUuid, TeamTaskType type, long amount) {
        if (amount <= 0L || !activeTasks.containsKey(playerUuid)) return;
        SchedulerUtil.runAsync(() -> {
            try {
                var result = repository.addProgress(
                        playerUuid, type, amount, System.currentTimeMillis());
                if (result.status() == TeamTaskRepository.ProgressStatus.NONE) return;
                Player player = Bukkit.getPlayer(playerUuid);
                if (result.status() == TeamTaskRepository.ProgressStatus.EXPIRED) {
                    activeTasks.remove(playerUuid);
                    if (player != null) SchedulerUtil.runAtEntity(player,
                            () -> clearBoard(player));
                    return;
                }
                if (result.completed()) {
                    activeTasks.remove(playerUuid);
                    if (player != null) SchedulerUtil.runAtEntity(player, () -> {
                        Scoreboard completedBoard = showCompletedBoard(player, result.task());
                        player.sendActionBar(Component.text("团队任务完成：")
                                .append(Component.text(result.task().type().displayName())));
                        SchedulerUtil.runAtEntityDelayed(player, () -> {
                            if (scoreboards.get(playerUuid) == completedBoard) {
                                clearBoard(player);
                            }
                        }, 200L);
                    });
                } else {
                    activeTasks.put(playerUuid, result.task());
                }
            } catch (SQLException exception) {
                plugin.getLogger().warning("更新团队任务失败："
                        + exception.getMessage());
            }
        });
    }

    public void cancelForPlayer(UUID playerUuid) {
        TeamTaskRecord removed = activeTasks.remove(playerUuid);
        Player player = Bukkit.getPlayer(playerUuid);
        if (player != null) {
            SchedulerUtil.runAtEntity(player, () -> clearBoard(player));
        }
        if (removed != null) {
            SchedulerUtil.runAsync(() -> {
                try {
                    repository.deleteForPlayer(playerUuid);
                } catch (SQLException exception) {
                    plugin.getLogger().warning("清理团队任务失败："
                            + exception.getMessage());
                }
            });
        }
    }

    public void cancelForTeam(UUID teamId) {
        activeTasks.entrySet().removeIf(entry -> {
            if (!entry.getValue().teamId().equals(teamId)) return false;
            UUID playerUuid = entry.getKey();
            Player player = Bukkit.getPlayer(playerUuid);
            if (player != null) {
                SchedulerUtil.runAtEntity(player, () -> clearBoard(player));
            }
            return true;
        });
        SchedulerUtil.runAsync(() -> {
            try {
                repository.deleteForTeam(teamId);
            } catch (SQLException exception) {
                plugin.getLogger().warning("清理团队任务失败："
                        + exception.getMessage());
            }
        });
    }

    public CompletableFuture<Boolean> abandonActive(UUID playerUuid) {
        TeamTaskRecord removed = activeTasks.remove(playerUuid);
        Player player = Bukkit.getPlayer(playerUuid);
        if (player != null) {
            SchedulerUtil.runAtEntity(player, () -> clearBoard(player));
        }
        return SchedulerUtil.supplyAsync(() -> {
            try {
                return repository.deleteActiveForPlayer(playerUuid) || removed != null;
            } catch (SQLException exception) {
                throw new IllegalStateException("放弃团队任务失败", exception);
            }
        });
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (now - lastValidation.get() >= 30_000L) {
            lastValidation.set(now);
            validateCachedTasks(now);
        }
        for (Map.Entry<UUID, TeamTaskRecord> entry : activeTasks.entrySet()) {
            TeamTaskRecord task = entry.getValue();
            if (task.expired(now)) {
                activeTasks.remove(entry.getKey());
                SchedulerUtil.runAsync(() -> {
                    try {
                        repository.failExpired(entry.getKey(), now);
                    } catch (SQLException exception) {
                        plugin.getLogger().warning("标记团队任务过期失败："
                                + exception.getMessage());
                    }
                });
                Player player = Bukkit.getPlayer(entry.getKey());
                if (player != null) SchedulerUtil.runAtEntity(player,
                        () -> clearBoard(player));
                continue;
            }
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) {
                SchedulerUtil.runAtEntity(player, () -> showBoard(player, task));
            }
        }
    }

    private void validateCachedTasks(long now) {
        for (Map.Entry<UUID, TeamTaskRecord> entry : activeTasks.entrySet()) {
            try {
                var active = repository.findActive(entry.getKey(), now);
                if (active.isPresent()
                        && active.get().id().equals(entry.getValue().id())) {
                    continue;
                }
                activeTasks.remove(entry.getKey(), entry.getValue());
                Player player = Bukkit.getPlayer(entry.getKey());
                if (player != null) {
                    SchedulerUtil.runAtEntity(player, () -> clearBoard(player));
                }
            } catch (SQLException exception) {
                plugin.getLogger().warning("校验团队任务状态失败："
                        + exception.getMessage());
            }
        }
    }

    private void showBoard(Player player, TeamTaskRecord task) {
        UUID playerUuid = player.getUniqueId();
        Scoreboard board = scoreboards.get(playerUuid);
        if (board == null) {
            board = newBoard();
            rememberScoreboard(player, null);
            scoreboards.put(playerUuid, board);
        }
        Objective objective = board.getObjective("cloudteam_task");
        if (objective == null) return;
        for (String entry : board.getEntries()) board.resetScores(entry);
        long now = System.currentTimeMillis();
        long remaining = Math.max(0L, task.deadlineAt() - now);
        score(board, objective, "§8────────────────", 8);
        score(board, objective, "§6任务 §f" + task.type().displayName(), 7);
        score(board, objective, "§7目标 §f" + task.type().description(), 6);
        score(board, objective, "§7进度 §a"
                + task.progress() + "§8/§a" + task.target(), 5);
        score(board, objective, progressBar(task.progressPercent()), 4);
        score(board, objective, "§7剩余 §e" + formatRemaining(remaining), 3);
        score(board, objective, "§7开始 §f" + formatTime(task.acceptedAt()), 2);
        score(board, objective, "§7截止 §c" + formatTime(task.deadlineAt()), 1);
        score(board, objective, "§8────────────────", 0);
        if (player.getScoreboard() != board) player.setScoreboard(board);
    }

    private Scoreboard showCompletedBoard(Player player, TeamTaskRecord task) {
        Scoreboard board = newBoard();
        rememberScoreboard(player, scoreboards.get(player.getUniqueId()));
        scoreboards.put(player.getUniqueId(), board);
        Objective objective = board.getObjective("cloudteam_task");
        if (objective == null) return board;
        score(board, objective, "§8────────────────", 6);
        score(board, objective, "§a✔ 任务完成", 5);
        score(board, objective, "§7任务 §f" + task.type().displayName(), 4);
        score(board, objective, "§7完成进度 §a"
                + task.progress() + "§8/§a" + task.target(), 3);
        score(board, objective, "§7完成时间 §f"
                + formatTime(task.completedAt() == null
                ? System.currentTimeMillis() : task.completedAt()), 2);
        score(board, objective, "§8────────────────", 1);
        player.setScoreboard(board);
        return board;
    }

    private Scoreboard newBoard() {
        Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective objective = board.registerNewObjective(
                "cloudteam_task",
                Criteria.DUMMY,
                Component.text("团队任务"));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        return board;
    }

    private void clearBoard(Player player) {
        UUID playerUuid = player.getUniqueId();
        Scoreboard owned = scoreboards.remove(playerUuid);
        Scoreboard previous = previousScoreboards.remove(playerUuid);
        if (owned != null && player.getScoreboard() == owned) {
            player.setScoreboard(previous == null
                    ? Bukkit.getScoreboardManager().getMainScoreboard()
                    : previous);
        }
    }

    private void rememberScoreboard(Player player, Scoreboard currentTaskBoard) {
        Scoreboard current = player.getScoreboard();
        if (current != null
                && current != currentTaskBoard
                && current != Bukkit.getScoreboardManager().getMainScoreboard()) {
            previousScoreboards.putIfAbsent(player.getUniqueId(), current);
        }
    }

    private void score(Scoreboard board, Objective objective, String text, int score) {
        String entry = text;
        int suffix = 0;
        while (board.getEntries().contains(entry) && suffix++ < 10) {
            entry = text + " ".repeat(suffix);
        }
        objective.getScore(entry).setScore(score);
    }

    private String formatRemaining(long millis) {
        long seconds = Math.max(0L, (millis + 999L) / 1000L);
        return String.format("%02d:%02d", seconds / 60L, seconds % 60L);
    }

    private String formatTime(long epochMillis) {
        return TIME.format(Instant.ofEpochMilli(epochMillis).atZone(ZONE));
    }

    private String progressBar(int percent) {
        int filled = Math.max(0, Math.min(10, Math.round(percent / 10.0F)));
        return "§a" + "■".repeat(filled) + "§8"
                + "■".repeat(10 - filled);
    }

    public enum AcceptStatus {
        SUCCESS,
        ALREADY_ACTIVE,
        NOT_IN_TEAM,
        STORAGE_ERROR
    }

    public record AcceptResult(AcceptStatus status, TeamTaskRecord task) {
    }
}
