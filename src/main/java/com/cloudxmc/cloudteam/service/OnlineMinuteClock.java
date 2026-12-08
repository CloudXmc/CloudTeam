package com.cloudxmc.cloudteam.service;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** 仅保存在线会话的单调时间；异步发放期间不重复领取相同分钟。 */
public final class OnlineMinuteClock {
    private static final long MINUTE = TimeUnit.MINUTES.toNanos(1);
    private long lastNanos;
    private long accumulated;
    private UUID team;
    private long revision;
    private Reservation pending;
    private long joinedBefore;

    public OnlineMinuteClock(long now) { lastNanos = now; }

    public synchronized Reservation reserve(long now, UUID currentTeam, boolean enabled) {
        long elapsed = Math.max(0, now - lastNanos);
        lastNanos = now;
        if (!enabled || currentTeam == null || !Objects.equals(team, currentTeam)) {
            team = currentTeam;
            accumulated = 0;
            pending = null;
            revision++;
            joinedBefore = System.currentTimeMillis();
            return null;
        }
        // 最多保留五分钟待结算时间，数据库持续失败不会无限堆积补发。
        accumulated = Math.min(MINUTE * 5, accumulated + elapsed);
        if (pending != null || accumulated < MINUTE) return null;
        pending = new Reservation(++revision, (int) (accumulated / MINUTE), joinedBefore);
        return pending;
    }

    public synchronized void finish(Reservation reservation, boolean consumed) {
        if (pending != reservation) return;
        if (consumed) accumulated = Math.max(0, accumulated - reservation.minutes() * MINUTE);
        pending = null;
    }

    /** 数据库确认成员身份已改变：丢弃旧时间，不能给重新加入的成员补发。 */
    public synchronized void membershipChanged(Reservation reservation, long now) {
        if (pending != reservation) return;
        pending = null;
        accumulated = 0;
        team = null;
        lastNanos = now;
        revision++;
    }

    public record Reservation(long revision, int minutes, long joinedBefore) { }
}
