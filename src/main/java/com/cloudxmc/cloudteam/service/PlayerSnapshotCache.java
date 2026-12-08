package com.cloudxmc.cloudteam.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** 玩家快照缓存：锁内只有内存操作；新读取、直接更新、退出或关闭使旧票据失效。 */
public final class PlayerSnapshotCache<T> {
    private final Map<UUID, Entry<T>> entries = new HashMap<>();
    private boolean closed;

    public synchronized Object begin(UUID uuid) {
        if (closed) return null;
        Object ticket = new Object();
        Entry<T> previous = entries.get(uuid);
        entries.put(uuid, new Entry<>(ticket, previous == null ? null : previous.value()));
        return ticket;
    }

    public synchronized boolean publish(UUID uuid, Object ticket, T value) {
        Entry<T> current = entries.get(uuid);
        if (closed || ticket == null || current == null || current.ticket() != ticket) return false;
        entries.put(uuid, new Entry<>(ticket, value));
        return true;
    }

    public synchronized void put(UUID uuid, T value) {
        if (!closed) entries.put(uuid, new Entry<>(new Object(), value));
    }

    public synchronized T get(UUID uuid) {
        Entry<T> entry = entries.get(uuid);
        return entry == null ? null : entry.value();
    }

    public synchronized List<T> values() {
        return entries.values().stream().map(Entry::value).filter(Objects::nonNull).toList();
    }

    public synchronized void remove(UUID uuid) { entries.remove(uuid); }
    public synchronized void close() { closed = true; entries.clear(); }
    public synchronized int size() { return entries.size(); }
    private record Entry<T>(Object ticket, T value) { }
}
