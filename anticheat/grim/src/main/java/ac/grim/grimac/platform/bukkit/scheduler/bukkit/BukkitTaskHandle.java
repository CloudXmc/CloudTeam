package ac.grim.grimac.platform.bukkit.scheduler.bukkit;

import ac.grim.grimac.platform.api.scheduler.TaskHandle;
import org.bukkit.scheduler.BukkitTask;
import ac.grim.grimac.shaded.jetbrains.annotations.Contract;
import ac.grim.grimac.shaded.jetbrains.annotations.NotNull;

import java.util.Objects;

public class BukkitTaskHandle implements TaskHandle {

    private final @NotNull BukkitTask task;

    @Contract(pure = true)
    public BukkitTaskHandle(@NotNull BukkitTask task) {
        this.task = Objects.requireNonNull(task, "task");
        ac.grim.grimac.cloudteam.ModuleTasks.track(this, () -> task.isCancelled()
                || (!org.bukkit.Bukkit.getScheduler().isQueued(task.getTaskId())
                && !org.bukkit.Bukkit.getScheduler().isCurrentlyRunning(task.getTaskId())));
    }

    @Override
    public boolean isSync() {
        return task.isSync();
    }

    @Override
    public boolean isCancelled() {
        return task.isCancelled();
    }

    @Override
    public void cancel() {
        task.cancel();
    }
}
