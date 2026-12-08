package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.model.TeamTaskRecord;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

/** 单次在线会话的有界 SQL 队列；锁内只连接 Future，绝不执行 IO。 */
public final class TaskSession {
    private final Executor executor;
    private CompletableFuture<?> tail = CompletableFuture.completedFuture(null);
    private volatile boolean open = true;
    private volatile TeamTaskRecord task;
    // 仅持有当前任务的去重字符串，单任务最多 1024 项；绝不保存群系/世界活对象。
    private final java.util.Set<String> distinctActivities = new java.util.HashSet<>();
    private int pending;
    private CompletableFuture<Void> closing;
    private final java.util.concurrent.atomic.AtomicBoolean inspection = new java.util.concurrent.atomic.AtomicBoolean();

    public boolean beginInspection() { return open && inspection.compareAndSet(false, true); }
    public void endInspection() { inspection.set(false); }

    public TaskSession(Executor executor) {
        this(executor, CompletableFuture.completedFuture(null));
    }

    public TaskSession(Executor executor, CompletableFuture<?> predecessor) {
        this.executor = executor;
        this.tail = predecessor;
    }

    public boolean open() { return open; }
    public TeamTaskRecord task() { return task; }
    public synchronized void task(TeamTaskRecord task) {
        if (task == null || this.task == null || !task.id().equals(this.task.id())) distinctActivities.clear();
        this.task = task;
    }

    public synchronized boolean markActivity(java.util.UUID taskId, String key) {
        return open && task != null && task.id().equals(taskId)
                && distinctActivities.size() < 1024 && distinctActivities.add(key);
    }
    public synchronized void unmarkActivity(java.util.UUID taskId, String key) {
        if (task != null && task.id().equals(taskId)) distinctActivities.remove(key);
    }

    public synchronized <T> CompletableFuture<T> submit(Supplier<T> operation) {
        if (!open || pending >= 64) {
            return CompletableFuture.failedFuture(
                    new RejectedExecutionException("任务会话已结束或队列已满"));
        }
        pending++;
        CompletableFuture<T> result = tail.handle((ignored, error) -> null)
                .thenApplyAsync(ignored -> operation.get(), executor);
        tail = result;
        result.whenComplete((ignored, error) -> finished());
        return result;
    }

    private synchronized void finished() { pending--; }

    /** 退出清理排在本会话已有 SQL 之后，不受普通队列容量限制。 */
    public synchronized CompletableFuture<Void> close(Runnable cleanup) {
        if (closing != null) return closing;
        open = false;
        distinctActivities.clear();
        CompletableFuture<Void> result = tail.handle((ignored, error) -> null)
                .thenRunAsync(cleanup, executor);
        tail = result;
        closing = result;
        return result;
    }

    public synchronized CompletableFuture<?> tail() { return tail; }

    public synchronized void invalidate() { open = false; distinctActivities.clear(); }
}
