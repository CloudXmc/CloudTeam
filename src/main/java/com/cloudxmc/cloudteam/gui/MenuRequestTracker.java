package com.cloudxmc.cloudteam.gui;

import java.util.concurrent.atomic.AtomicLong;

/** 菜单异步查询的代次，只接受最新结果；不持有玩家或背包。 */
public final class MenuRequestTracker {
    private final AtomicLong sequence = new AtomicLong();
    private volatile boolean replacing;

    public long begin() { return sequence.incrementAndGet(); }
    public long current() { return sequence.get(); }
    public boolean accepts(long ticket) { return sequence.get() == ticket; }
    public void invalidate() { sequence.incrementAndGet(); }
    public void replacing(boolean value) { replacing = value; }
    public void closed() { if (!replacing) invalidate(); }
}
