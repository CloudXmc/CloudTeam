package com.cloudxmc.cloudteam.competition;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;

/** 同局、单次生命的最后命中记录；只保存标识和单调时间，不持有玩家或实体。 */
final class CompetitionDamageTracker {
    private static final long CREDIT_WINDOW_NANOS = TimeUnit.SECONDS.toNanos(15);
    private record Hit(UUID match, UUID attacker, long atNanos) { }
    private final ConcurrentMap<UUID, Hit> hits = new ConcurrentHashMap<>();

    void remember(UUID match, UUID victim, UUID attacker, long atNanos) {
        if (match == null || victim == null || attacker == null || victim.equals(attacker)) return;
        hits.put(victim, new Hit(match, attacker, atNanos));
    }

    /** 死亡结算取走本局记录，包含过期记录；同一条命中不能用于下一次复活。 */
    UUID consume(UUID match, UUID victim, long diedAtNanos) {
        if (match == null || victim == null) return null;
        Hit hit = hits.get(victim);
        if (hit == null || !match.equals(hit.match()) || !hits.remove(victim, hit)) return null;
        long elapsed = diedAtNanos - hit.atNanos();
        return elapsed >= 0 && elapsed <= CREDIT_WINDOW_NANOS ? hit.attacker() : null;
    }

    void forget(UUID victim) { if (victim != null) hits.remove(victim); }
    void clear() { hits.clear(); }
}
