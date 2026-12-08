package com.cloudxmc.cloudteam.service;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** 有界放置记录，按插入顺序每次最多清理 64 项；容量饱和时保守拒发采集成长。 */
public final class PlacedBlockTracker<K> {
    private final int capacity;
    private final long lifetimeMillis;
    private final LinkedHashMap<K, Long> placed = new LinkedHashMap<>();
    private long uncertainUntil;

    public PlacedBlockTracker(int capacity, long lifetimeMillis) {
        if (capacity < 1 || lifetimeMillis < 1) throw new IllegalArgumentException();
        this.capacity = capacity;
        this.lifetimeMillis = lifetimeMillis;
    }

    public synchronized void mark(K key, long now) {
        expire(now);
        placed.remove(key);
        if (placed.size() >= capacity) {
            uncertainUntil = Math.max(uncertainUntil, now + lifetimeMillis);
            return;
        }
        placed.put(key, now);
    }

    public synchronized boolean consume(K key, long now) {
        expire(now);
        Long timestamp = placed.remove(key);
        return now < uncertainUntil || timestamp != null && now - timestamp < lifetimeMillis;
    }

    private void expire(long now) {
        Iterator<Map.Entry<K, Long>> iterator = placed.entrySet().iterator();
        int budget = 64;
        while (budget-- > 0 && iterator.hasNext()) {
            if (now - iterator.next().getValue() < lifetimeMillis) break;
            iterator.remove();
        }
    }

    public synchronized int size() { return placed.size(); }
    public synchronized void clear() { placed.clear(); uncertainUntil = 0; }
}
