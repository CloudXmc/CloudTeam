package ac.grim.grimac.cloudteam;
import ac.grim.grimac.platform.api.scheduler.TaskHandle;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
/** 只取消本模块句柄，不取消同名宿主插件的其他业务任务。 */
public final class ModuleTasks {
    private static final ConcurrentHashMap<TaskHandle, BooleanSupplier> handles = new ConcurrentHashMap<>();
    private static final AtomicInteger changes = new AtomicInteger();
    private static volatile boolean closed;
    public static void track(TaskHandle handle, BooleanSupplier done) {
        if (closed) { handle.cancel(); return; }
        handles.put(handle, done);
        if (closed) { handles.remove(handle); handle.cancel(); return; }
        if ((changes.incrementAndGet() & 127) == 0) handles.entrySet().removeIf(e -> e.getValue().getAsBoolean());
    }
    public static void cancelAll() { handles.keySet().forEach(TaskHandle::cancel); handles.clear(); }
    public static void close() { closed = true; cancelAll(); }
}
