package ac.grim.grimac.platform.bukkit.scheduler.folia;

import ac.grim.grimac.platform.api.scheduler.TaskHandle;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import ac.grim.grimac.shaded.jetbrains.annotations.Contract;
import ac.grim.grimac.shaded.jetbrains.annotations.NotNull;

import java.util.Objects;

public class FoliaTaskHandle implements TaskHandle {

    private final @NotNull ScheduledTask task;

    @Contract(pure = true)
    public FoliaTaskHandle(@NotNull ScheduledTask task) {
        this.task = Objects.requireNonNull(task, "task");
        ac.grim.grimac.cloudteam.ModuleTasks.track(this, () -> {
            String state = task.getExecutionState().name();
            return state.equals("FINISHED") || state.startsWith("CANCELLED");
        });
    }

    @Override
    public boolean isSync() {
        return false;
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
