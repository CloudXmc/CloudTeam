package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.TeamLogSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.TeamLogCleanupRepository;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** 日志维护只接触数据库快照，禁止在 Region 上执行 SQL 或等待清理结果。 */
public final class TeamLogCleanupService implements AutoCloseable {
    private final CloudTeamPlugin plugin;
    private final TeamLogCleanupRepository repository;
    private final TeamLogSettings settings;
    private final boolean maintenanceServer;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean stopped;
    private volatile SchedulerUtil.Cancelable timer;
    public TeamLogCleanupService(CloudTeamPlugin plugin, TeamLogCleanupRepository repository,
                                 TeamLogSettings settings, boolean maintenanceServer) {
        this.plugin = plugin; this.repository = repository; this.settings = settings; this.maintenanceServer = maintenanceServer;
    }
    public void start() {
        if (timer == null && enabled()) timer = SchedulerUtil.runAsyncTimer(
                () -> cleanNow().exceptionally(error -> {
                    if (!stopped) plugin.getLogger().warning("团队日志自动清理失败：" + error.getMessage());
                    return 0;
                }), 20L, settings.intervalSeconds() * 20L);
    }
    private boolean enabled() {
        return !stopped && settings.enabled() && (!settings.onlyMaintenanceServer() || maintenanceServer);
    }
    public CompletableFuture<Integer> cleanNow() {
        if (!enabled() || !running.compareAndSet(false, true)) return CompletableFuture.completedFuture(0);
        try {
            return SchedulerUtil.supplyAsync(() -> {
                try {
                    int total = 0;
                    long cutoff = settings.cutoff(System.currentTimeMillis());
                    for (int batch = 0; batch < settings.maxBatches() && !stopped; batch++) {
                        int deleted = repository.deleteExpiredBatch(cutoff, settings.batchSize());
                        total += deleted;
                        if (deleted < settings.batchSize()) break;
                    }
                    return total;
                } catch (java.sql.SQLException error) {
                    throw new IllegalStateException("删除过期团队日志失败", error);
                } finally { running.set(false); }
            });
        } catch (RuntimeException error) { running.set(false); throw error; }
    }
    @Override public void close() {
        stopped = true;
        if (timer != null) { timer.cancel(); timer = null; }
    }
}
