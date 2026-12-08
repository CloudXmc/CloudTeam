package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.integration.TaskSidebar;
import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.ProfessionActivity;
import com.cloudxmc.cloudteam.model.TaskDailyStatus;
import com.cloudxmc.cloudteam.storage.TaskEligibilityException;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.TeamTaskRepository;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** 任务只属于本次在线会话；数据库操作排队，Entity 回写必须再次校验会话。 */
public final class TeamTaskService {
    private final CloudTeamPlugin plugin;
    private final TeamService teamService;
    private final TeamTaskRepository repository;
    private final TaskSidebar sidebar;
    private final ConcurrentHashMap<UUID, TaskSession> sessions = new ConcurrentHashMap<>();
    private volatile boolean stopped = true;
    private SchedulerUtil.Cancelable ticker;
    private CompletableFuture<Void> stopCompletion;

    public TeamTaskService(CloudTeamPlugin plugin, TeamService teamService,
                           TeamTaskRepository repository, TaskSidebar sidebar) {
        this.plugin = plugin;
        this.teamService = teamService;
        this.repository = repository;
        this.sidebar = sidebar;
    }

    public void start() {
        stopped = false;
        ticker = SchedulerUtil.runAsyncTimer(this::tick, 20L, 20L);
        for (Player player : Bukkit.getOnlinePlayers()) {
            SchedulerUtil.runAtEntity(player, () -> restore(player));
        }
    }

    public synchronized CompletableFuture<Void> stop() {
        if (stopCompletion != null) return stopCompletion;
        stopped = true;
        if (ticker != null) { ticker.cancel(); ticker = null; }
        long cutoff = System.currentTimeMillis();
        var pending = new java.util.ArrayList<CompletableFuture<?>>();
        // 关会话后排队结束本服任务；先前 SQL 完成后才能清理，绝不取消其他子服的任务。
        if (plugin.isEnabled()) sessions.forEach((uuid, session) -> pending.add(session.close(() -> sql(() -> {
            repository.abandonActiveBefore(uuid, cutoff);
            session.task(null);
            return null;
        }))));
        else sessions.values().forEach(TaskSession::invalidate);
        sessions.clear();
        sidebar.close();
        stopCompletion = CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new));
        // 外部强制停用时调度器已拒绝新任务；下次启用为本服在线会话清理遗留记录，不恢复任务。
        return stopCompletion;
    }

    public TeamTaskRecord activeTask(UUID uuid) {
        TaskSession session = sessions.get(uuid);
        return current(uuid, session) ? session.task() : null;
    }

    private boolean current(UUID uuid, TaskSession session) {
        return !stopped && session != null && session.open() && sessions.get(uuid) == session;
    }

    public void showTask(Player player, TeamTaskRecord task) {
        if (task == null || stopped) return;
        UUID uuid = player.getUniqueId();
        TaskSession session = sessions.get(uuid);
        SchedulerUtil.runAtEntity(player, () -> {
            if (current(uuid, session) && session.task() != null
                    && session.task().id().equals(task.id())) sidebar.show(player, session.task());
        });
    }

    /** 方法名保留兼容监听器；重新上线只清理遗留记录，不恢复任务。 */
    public void restore(Player player) {
        if (stopped || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        long joinedAt = System.currentTimeMillis();
        TaskSession previous = sessions.get(uuid);
        if (current(uuid, previous)) return;
        TaskSession session = new TaskSession(SchedulerUtil::runAsync,
                previous == null ? CompletableFuture.completedFuture(null) : previous.tail());
        sessions.put(uuid, session);
        sidebar.track(uuid);
        session.submit(() -> sql(() -> {
            if (current(uuid, session)) repository.abandonActiveBefore(uuid, joinedAt);
            return null;
        })).exceptionally(error -> { log(error); return null; });
    }

    public void playerQuit(Player player) {
        UUID uuid = player.getUniqueId();
        TaskSession session = sessions.get(uuid);
        sidebar.clear(player);
        sidebar.forget(uuid);
        if (session == null) return;
        long quitAt = System.currentTimeMillis();
        // close 立即拒绝新进度，终结 SQL 排在已接收的操作之后。
        session.close(() -> sql(() -> {
            repository.abandonActiveBefore(uuid, quitAt);
            session.task(null);
            return null;
        })).whenComplete((ignored, error) -> {
            sessions.remove(uuid, session);
            if (error != null) log(error);
        });
    }

    public CompletableFuture<AcceptResult> accept(Player player, TeamTaskType type) {
        if (plugin.updatePrepared()) return result(AcceptStatus.SESSION_CLOSED);
        UUID uuid = player.getUniqueId();
        TaskSession session = sessions.get(uuid);
        if (!current(uuid, session)) return result(AcceptStatus.SESSION_CLOSED);
        if (!type.professional()) return result(AcceptStatus.WRONG_PROFESSION);
        if (!plugin.config().professions().progressionEnabled()) return result(AcceptStatus.DISABLED);
        if (!sidebar.available()) return result(AcceptStatus.SIDEBAR_UNAVAILABLE);
        return teamService.findTeam(uuid).thenCompose(team -> {
            if (!current(uuid, session)) return result(AcceptStatus.SESSION_CLOSED);
            return session.submit(() -> sql(() -> {
                if (!current(uuid, session)) return new AcceptResult(AcceptStatus.SESSION_CLOSED, null);
                if (team.isEmpty()) return new AcceptResult(AcceptStatus.NOT_IN_TEAM, null);
                var definition = plugin.professionTasks().definition(type);
                java.util.Optional<TeamTaskRecord> created;
                try {
                    created = repository.createProfessionTask(uuid, team.get().id(), type,
                            definition.target(), definition.durationSeconds(), System.currentTimeMillis());
                } catch (TaskEligibilityException rejected) {
                    return new AcceptResult(switch (rejected.reason()) {
                        case NOT_IN_TEAM -> AcceptStatus.NOT_IN_TEAM;
                        case WRONG_PROFESSION -> AcceptStatus.WRONG_PROFESSION;
                        case DAILY_COMPLETED -> AcceptStatus.DAILY_COMPLETED;
                    }, null);
                }
                if (created.isEmpty()) return new AcceptResult(AcceptStatus.ALREADY_ACTIVE, null);
                TeamTaskRecord task = created.get();
                if (!current(uuid, session)) {
                    repository.abandonTask(task.id(), uuid, System.currentTimeMillis());
                    return new AcceptResult(AcceptStatus.SESSION_CLOSED, null);
                }
                session.task(task);
                return new AcceptResult(AcceptStatus.SUCCESS, task);
            }));
        }).exceptionally(error -> {
            if (!current(uuid, session)) return new AcceptResult(AcceptStatus.SESSION_CLOSED, null);
            log(error);
            return new AcceptResult(AcceptStatus.STORAGE_ERROR, null);
        });
    }

    private CompletableFuture<AcceptResult> result(AcceptStatus status) {
        return CompletableFuture.completedFuture(new AcceptResult(status, null));
    }

    public CompletableFuture<TaskDailyStatus> dailyStatus(UUID uuid) {
        return SchedulerUtil.supplyAsync(() -> sql(() ->
                repository.dailyStatus(uuid, System.currentTimeMillis())));
    }

    /** 在行为入口捕获任务身份，异步探索/延时事件不能把旧行为计入新接受的任务。 */
    public UUID activityTaskId(UUID uuid, ProfessionType profession) {
        TeamTaskRecord task = activeTask(uuid);
        return task != null && task.type().profession() == profession ? task.id() : null;
    }

    public void recordProfessionActivity(UUID uuid, UUID expectedId, ProfessionType profession,
                                         long occurredAt, long amount) {
        recordProfessionActivity(uuid, expectedId, profession, occurredAt, amount,
                ProfessionActivity.unspecified());
    }

    public void recordProfessionActivity(UUID uuid, UUID expectedId, ProfessionType profession,
                                         long occurredAt, long amount, ProfessionActivity activity) {
        TeamTaskRecord expected = activeTask(uuid);
        if (expectedId == null || expected == null || !expected.id().equals(expectedId)
                || expected.type().profession() != profession || occurredAt < expected.acceptedAt()
                || !plugin.config().professions().progressionEnabled()) return;
        var rule = plugin.professionTasks().definition(expected.type()).rule();
        if (!rule.matches(activity)) return;
        addProgress(uuid, expectedId, expected.type(), amount,
                rule.distinct() ? activity.key() : null);
    }

    public void addProgress(UUID uuid, TeamTaskType type, long amount) {
        TeamTaskRecord task = activeTask(uuid);
        addProgress(uuid, task == null ? null : task.id(), type, amount);
    }

    private void addProgress(UUID uuid, UUID expectedId, TeamTaskType type, long amount) {
        addProgress(uuid, expectedId, type, amount, null);
    }

    private void addProgress(UUID uuid, UUID expectedId, TeamTaskType type, long amount, String distinctKey) {
        if (plugin.competitionService() != null && plugin.competitionService().restricted(uuid)) return;
        TaskSession session = sessions.get(uuid);
        TeamTaskRecord expected = current(uuid, session) ? session.task() : null;
        if (amount <= 0L || expected == null || !expected.id().equals(expectedId)
                || expected.type() != type) return;
        session.submit(() -> sql(() -> {
            if (!sameTask(uuid, session, expected.id())) return null;
            if (distinctKey != null && !session.markActivity(expected.id(), distinctKey)) return null;
            try {
                updateProgress(uuid, session, expected.id(), type, amount);
            } catch (SQLException | RuntimeException error) {
                if (distinctKey != null) session.unmarkActivity(expected.id(), distinctKey);
                throw error;
            }
            return null;
        })).exceptionally(error -> { if (current(uuid, session)) log(error); return null; });
    }

    private boolean sameTask(UUID uuid, TaskSession session, UUID taskId) {
        return current(uuid, session) && session.task() != null && session.task().id().equals(taskId);
    }

    private void updateProgress(UUID uuid, TaskSession session, UUID taskId,
                                TeamTaskType type, long amount) throws SQLException {
        var result = repository.addProgress(uuid, taskId, type, amount, System.currentTimeMillis());
        if (!current(uuid, session) || result.status() == TeamTaskRepository.ProgressStatus.NONE) return;
        if (result.completed() || result.status() == TeamTaskRepository.ProgressStatus.EXPIRED) {
            session.task(null);
            display(uuid, session, () -> {
                if (session.task() == null) clearFor(uuid);
                Player player = Bukkit.getPlayer(uuid);
                if (player != null) plugin.messages().send(player,
                        result.completed() ? "team-task.completed" : "team-task.expired",
                        Map.of("task", plugin.professionTasks().definition(result.task().type()).name()));
            });
        } else session.task(result.task());
    }

    public CompletableFuture<Boolean> abandonActive(UUID uuid) {
        TeamTaskRecord task = activeTask(uuid);
        return abandonActive(uuid, task == null ? null : task.id());
    }

    public CompletableFuture<Boolean> abandonActive(UUID uuid, UUID expectedTaskId) {
        TaskSession session = sessions.get(uuid);
        TeamTaskRecord expected = current(uuid, session) ? session.task() : null;
        if (expected == null || !expected.id().equals(expectedTaskId)) return CompletableFuture.completedFuture(false);
        return session.submit(() -> sql(() -> {
            if (!sameTask(uuid, session, expected.id())) return false;
            boolean changed = repository.abandonTask(expected.id(), uuid, System.currentTimeMillis());
            session.task(null);
            display(uuid, session, () -> { if (session.task() == null) clearFor(uuid); });
            return changed;
        }));
    }

    public void cancelForPlayer(UUID uuid) {
        abandonActive(uuid).exceptionally(error -> { log(error); return false; });
    }

    public void cancelForTeam(UUID teamId) {
        sessions.forEach((uuid, session) -> {
            TeamTaskRecord task = session.task();
            if (task != null && task.teamId().equals(teamId)) cancelForPlayer(uuid);
        });
    }

    private void tick() {
        if (stopped) return;
        sessions.forEach((uuid, session) -> {
            TeamTaskRecord expected = session.task();
            if (!current(uuid, session) || expected == null || !session.beginInspection()) return;
            session.submit(() -> sql(() -> {
                if (!sameTask(uuid, session, expected.id())) return null;
                long now = System.currentTimeMillis();
                var active = repository.findActive(uuid, now);
                if (active.isEmpty() || !active.get().id().equals(expected.id()) || active.get().expired(now)) {
                    if (active.isPresent() && active.get().id().equals(expected.id())) repository.failExpired(uuid, now);
                    if (!current(uuid, session)) return null;
                    session.task(null);
                    display(uuid, session, () -> {
                        if (session.task() == null) clearFor(uuid);
                        if (expected.expired(now)) {
                            Player player = Bukkit.getPlayer(uuid);
                            if (player != null) plugin.messages().send(player, "team-task.expired", Map.of());
                        }
                    });
                    return null;
                }
                session.task(active.get());
                if (expected.type() == TeamTaskType.ONLINE) {
                    // 只按接受任务之后实际经过的整秒累计，不能在整分钟定时器提前领取一分钟。
                    long elapsed = Math.max(0, (now - expected.acceptedAt()) / 1000L);
                    long delta = elapsed - session.task().progress();
                    if (delta > 0) updateProgress(uuid, session, expected.id(), TeamTaskType.ONLINE, delta);
                }
                display(uuid, session, () -> {
                    TeamTaskRecord task = session.task();
                    if (task != null) {
                        Player player = Bukkit.getPlayer(uuid);
                        if (player != null) sidebar.show(player, task);
                    }
                });
                return null;
            })).whenComplete((ignored, error) -> {
                session.endInspection();
                if (error != null && current(uuid, session)) log(error);
            });
        });
    }

    private void display(UUID uuid, TaskSession session, Runnable action) {
        if (!current(uuid, session) || !plugin.isEnabled()) return;
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) SchedulerUtil.runAtEntity(player, () -> {
            if (current(uuid, session) && player.isOnline()) action.run();
        });
    }

    private void clearFor(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) sidebar.clear(player);
    }

    private <T> T sql(SqlOperation<T> operation) {
        try { return operation.get(); }
        catch (SQLException error) { throw new IllegalStateException(error); }
    }

    private void log(Throwable error) {
        if (!stopped) plugin.getLogger().warning("团队任务操作失败：" + error.getMessage());
    }

    @FunctionalInterface
    private interface SqlOperation<T> { T get() throws SQLException; }

    public enum AcceptStatus {
        SUCCESS, ALREADY_ACTIVE, NOT_IN_TEAM, STORAGE_ERROR, SIDEBAR_UNAVAILABLE, SESSION_CLOSED,
        WRONG_PROFESSION, DAILY_COMPLETED, DISABLED
    }
    public record AcceptResult(AcceptStatus status, TeamTaskRecord task) { }
}
