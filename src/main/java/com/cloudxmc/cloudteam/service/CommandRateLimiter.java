package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.config.CommandLimitSettings;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/** 只保存在线命令使用者的 UUID 与单调时间，不保存 Player 或菜单对象。 */
public final class CommandRateLimiter implements AutoCloseable {
    private final ConcurrentHashMap<UUID, Window> windows = new ConcurrentHashMap<>();
    private volatile CommandLimitSettings settings;
    private volatile boolean closed;
    public CommandRateLimiter(CommandLimitSettings settings) { this.settings = settings; }
    public void configure(CommandLimitSettings value) { settings = value; windows.clear(); }

    public Decision accept(UUID uuid, long nowMillis, boolean admin) {
        var snapshot = settings;
        if (closed) return new Decision(false, false, 0);
        if (!snapshot.enabled() || snapshot.intervalMillis() <= 0 || admin && snapshot.bypassAdmin())
            return new Decision(true, false, 0);
        var result = new AtomicReference<Decision>();
        windows.compute(uuid, (ignored, old) -> {
            if (closed) { result.set(new Decision(false, false, 0)); return null; }
            if (old == null || nowMillis >= old.nextAllowed()) {
                result.set(new Decision(true, false, 0));
                return new Window(nowMillis + snapshot.intervalMillis(), old == null ? nowMillis : old.nextNotice());
            }
            boolean notify = nowMillis >= old.nextNotice();
            result.set(new Decision(false, notify, old.nextAllowed() - nowMillis));
            return new Window(old.nextAllowed(), notify ? nowMillis + 1000L : old.nextNotice());
        });
        return result.get();
    }
    public void clear(UUID uuid) { windows.remove(uuid); }
    @Override public void close() { closed = true; windows.clear(); }
    public record Decision(boolean allowed, boolean notifyPlayer, long waitMillis) { }
    private record Window(long nextAllowed, long nextNotice) { }
}
