package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.config.TeamChatSettings;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 纯数据限流；每个在线发言者最多保存 20 个时间戳和一条限长文本。 */
public final class TeamChatRateLimiter {
    public enum Reason { ALLOWED, EMPTY, TOO_LONG, INTERVAL, BURST, DUPLICATE }
    public record Decision(Reason reason, long waitMillis) { }
    private final TeamChatSettings settings;
    private final ConcurrentHashMap<UUID, Window> windows = new ConcurrentHashMap<>();
    public TeamChatRateLimiter(TeamChatSettings settings) { this.settings = settings; }

    public Decision accept(UUID uuid, String content, long nowMillis, boolean bypass) {
        if (content == null || content.isBlank()) return new Decision(Reason.EMPTY, 0);
        if (content.codePointCount(0, content.length()) > settings.maximumLength()) {
            return new Decision(Reason.TOO_LONG, 0);
        }
        if (!settings.enabled() || bypass) return new Decision(Reason.ALLOWED, 0);
        return windows.computeIfAbsent(uuid, ignored -> new Window()).accept(content, nowMillis);
    }
    public void clear(UUID uuid) { windows.remove(uuid); }
    public void clear() { windows.clear(); }
    public int trackedPlayers() { return windows.size(); }

    private final class Window {
        private final ArrayDeque<Long> timestamps = new ArrayDeque<>();
        private String lastContent = "";
        private long lastAccepted;
        private synchronized Decision accept(String content, long now) {
            while (!timestamps.isEmpty() && now - timestamps.getFirst() >= settings.windowMillis()) {
                timestamps.removeFirst();
            }
            long elapsed = now - lastAccepted;
            if (!lastContent.isEmpty() && elapsed < settings.minimumIntervalMillis()) {
                return new Decision(Reason.INTERVAL, settings.minimumIntervalMillis() - elapsed);
            }
            String normalized = Normalizer.normalize(content, Normalizer.Form.NFKC)
                    .toLowerCase(Locale.ROOT).replaceAll("[\\p{Z}\\s]+", "");
            if (!lastContent.isEmpty() && lastContent.equals(normalized)
                    && elapsed < settings.duplicateMillis()) {
                return new Decision(Reason.DUPLICATE, settings.duplicateMillis() - elapsed);
            }
            if (timestamps.size() >= settings.maximumMessages()) {
                return new Decision(Reason.BURST,
                        settings.windowMillis() - (now - timestamps.getFirst()));
            }
            timestamps.addLast(now);
            lastAccepted = now;
            lastContent = normalized;
            return new Decision(Reason.ALLOWED, 0);
        }
    }
}
