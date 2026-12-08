package com.cloudxmc.cloudteam.scheduler;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class SchedulerUtil {

    private static Plugin plugin;
    private static boolean folia;

    private SchedulerUtil() {
    }

    public static void initialize(Plugin plugin) {
        if (SchedulerUtil.plugin != null) return;
        SchedulerUtil.plugin = plugin;
        SchedulerUtil.folia = detectFolia();
    }

    public static boolean isFolia() {
        return folia;
    }

    public static void runGlobal(Runnable task) {
        if (folia) {
            Bukkit.getGlobalRegionScheduler().run(plugin, ignored -> task.run());
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public static void runGlobalDelayed(Runnable task, long ticks) {
        long delay = Math.max(1L, ticks);
        if (folia) {
            Bukkit.getGlobalRegionScheduler().runDelayed(plugin, ignored -> task.run(), delay);
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, task, delay);
        }
    }

    public static void runAtRegion(Location location, Runnable task) {
        if (folia) {
            Bukkit.getRegionScheduler().run(plugin, location, ignored -> task.run());
        } else {
            runGlobal(task);
        }
    }

    public static void runAtRegionDelayed(Location location, Runnable task, long ticks) {
        long delay = Math.max(1L, ticks);
        if (folia) {
            Bukkit.getRegionScheduler().runDelayed(plugin, location, ignored -> task.run(), delay);
        } else {
            runGlobalDelayed(task, delay);
        }
    }

    public static void runAtEntity(Entity entity, Runnable task) {
        if (folia) {
            entity.getScheduler().run(plugin, ignored -> task.run(), null);
        } else {
            runGlobal(task);
        }
    }

    public static void runAtEntityDelayed(Entity entity, Runnable task, long ticks) {
        long delay = Math.max(1L, ticks);
        if (folia) {
            entity.getScheduler().runDelayed(plugin, ignored -> task.run(), null, delay);
        } else {
            runGlobalDelayed(task, delay);
        }
    }

    /** 更新准备流程使用：异步组合清理完成信号，绝不在 Region 阻塞等待。 */
    public static CompletableFuture<Void> runAtEntityCompletion(Entity entity, Runnable action) {
        CompletableFuture<Void> completion = new CompletableFuture<>();
        Runnable invoke = () -> {
            try { action.run(); completion.complete(null); }
            catch (Throwable error) { completion.completeExceptionally(error); }
        };
        try {
            if (folia) {
                var task = entity.getScheduler().runDelayed(plugin, ignored -> invoke.run(),
                        () -> completion.complete(null), 1L);
                if (task == null) completion.complete(null);
            } else Bukkit.getScheduler().runTaskLater(plugin, invoke, 1L);
        } catch (Throwable error) { completion.completeExceptionally(error); }
        return completion;
    }

    /** 可取消的输入超时任务；Folia Entity 调度始终至少延迟一 tick。 */
    public static Cancelable runAtEntityDelayedTask(Entity entity, Runnable task, long ticks) {
        long delay = Math.max(1L, ticks);
        if (folia) {
            var scheduled = entity.getScheduler().runDelayed(plugin, ignored -> task.run(), null, delay);
            return scheduled == null ? () -> { } : scheduled::cancel;
        }
        var scheduled = Bukkit.getScheduler().runTaskLater(plugin, task, delay);
        return scheduled::cancel;
    }

    public static void runAsync(Runnable task) {
        if (folia) {
            Bukkit.getAsyncScheduler().runNow(plugin, ignored -> task.run());
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
        }
    }

    public static Cancelable runAsyncTimer(
            Runnable task,
            long initialDelayTicks,
            long periodTicks
    ) {
        long initial = Math.max(1L, initialDelayTicks);
        long period = Math.max(1L, periodTicks);
        if (folia) {
            var scheduled = Bukkit.getAsyncScheduler().runAtFixedRate(
                    plugin,
                    ignored -> task.run(),
                    initial * 50L,
                    period * 50L,
                    TimeUnit.MILLISECONDS);
            return scheduled::cancel;
        }
        var scheduled = Bukkit.getScheduler().runTaskTimerAsynchronously(
                plugin, task, initial, period);
        return scheduled::cancel;
    }

    public static <T> CompletableFuture<T> supplyAsync(java.util.function.Supplier<T> supplier) {
        CompletableFuture<T> future = new CompletableFuture<>();
        runAsync(() -> {
            try {
                future.complete(supplier.get());
            } catch (Throwable throwable) {
                future.completeExceptionally(throwable);
            }
        });
        return future;
    }

    public static CompletableFuture<Boolean> teleport(Entity entity, Location location) {
        return entity.teleportAsync(location);
    }

    private static boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }

    @FunctionalInterface
    public interface Cancelable {
        void cancel();
    }
}
