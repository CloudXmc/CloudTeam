package com.cloudxmc.cloudteam.competition;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** 单局纯数据；复活期间仍计入未最终淘汰人数，防止床还在却被提前判负。 */
public final class BedWarsRound {
    public enum Upgrade { SHARPNESS, PROTECTION, HASTE, FORGE, HEAL_POOL, TRAP }
    public record Respawn(long deadline, int side) { }
    public record Stun(ArenaPoint point, long deadline) { }
    private final UUID id;
    private final AtomicBoolean open = new AtomicBoolean(true);
    private final Map<Integer, AtomicBoolean> beds = new ConcurrentHashMap<>();
    private final Map<UUID, Respawn> respawns = new ConcurrentHashMap<>();
    private final Map<UUID, Stun> stuns = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> armor = new ConcurrentHashMap<>();
    private final Map<UUID, Long> protectedUntil = new ConcurrentHashMap<>();
    private final Map<Integer, Map<Upgrade, Integer>> upgrades = new ConcurrentHashMap<>();
    private volatile long started;

    public BedWarsRound(UUID id) { this.id = id; for (int i = 0; i < 8; i++) { beds.put(i, new AtomicBoolean(true)); upgrades.put(i, new ConcurrentHashMap<>()); } }
    public UUID id() { return id; }
    public boolean open() { return open.get(); }
    public void start(long now) { started = now; }
    public long elapsed(long now) { return started == 0 ? 0 : Math.max(0, (now - started) / 1000); }
    public boolean bed(int side) { var value=beds.get(side);return value!=null&&value.get(); }
    public boolean bed(boolean red) { return bed(red ? 0 : 1); }
    public synchronized boolean breakBed(int side) { var value=beds.get(side);return open()&&value!=null&&value.compareAndSet(true, false); }
    public boolean breakBed(boolean red) { return breakBed(red ? 0 : 1); }
    public boolean waiting(UUID player) { return respawns.containsKey(player) || stunned(player, System.currentTimeMillis()) != null; }
    public Respawn respawn(UUID player) { return respawns.get(player); }
    public synchronized boolean scheduleRespawn(UUID player, int side, long deadline) {
        return open() && bed(side) && respawns.putIfAbsent(player, new Respawn(deadline, side)) == null;
    }
    public synchronized boolean completeRespawn(UUID player, Respawn expected) { return open() && respawns.remove(player, expected); }
    /** 传送成功才开始锁定；先发布锁定再移除待复活票据，避免短暂解除限制。 */
    public synchronized boolean beginStun(UUID player, Respawn expected, ArenaPoint point, long deadline, long protectionUntil) {
        if (!open() || respawns.get(player) != expected) return false;
        stuns.put(player, new Stun(point, deadline));
        protectedUntil.put(player, protectionUntil);
        respawns.remove(player, expected);
        return true;
    }
    public Stun stunned(UUID player, long now) {
        var value = stuns.get(player);
        return open() && value != null && now < value.deadline() ? value : null;
    }
    public synchronized boolean finishStun(UUID player, long now) {
        var value = stuns.get(player);
        return open() && value != null && now >= value.deadline() && stuns.remove(player, value);
    }
    public synchronized void remove(UUID player) { respawns.remove(player); stuns.remove(player); protectedUntil.remove(player); }
    public synchronized void protect(UUID player, long until) { if (open()) protectedUntil.put(player, until); }
    public boolean protectedNow(UUID player, long now) { return protectedUntil.getOrDefault(player, 0L) > now; }
    public void unprotect(UUID player) { protectedUntil.remove(player); }
    public int armor(UUID player) { return armor.getOrDefault(player, 0); }
    public synchronized boolean buyArmor(UUID player, int tier) {
        if (!open() || tier <= armor(player)) return false;
        armor.put(player, tier); return true;
    }
    public int level(int side, Upgrade upgrade) { return upgrades.getOrDefault(side, Map.of()).getOrDefault(upgrade, 0); }
    public int level(boolean red, Upgrade upgrade) { return level(red ? 0 : 1, upgrade); }
    /** 支付与升级由同一个短临界区组合，绝不在锁内调度、传送或等待其他线程。 */
    public synchronized boolean buyUpgrade(int side, Upgrade upgrade, int expected, Runnable payment) {
        if (!open() || !upgrades.containsKey(side) || level(side, upgrade) != expected) return false;
        payment.run();
        upgrades.get(side).put(upgrade, expected + 1); return true;
    }
    public synchronized boolean consumeTrap(int side) {
        if (!open() || level(side, Upgrade.TRAP) < 1) return false;
        upgrades.get(side).remove(Upgrade.TRAP); return true;
    }
    public synchronized void close() {
        open.set(false); respawns.clear(); stuns.clear(); armor.clear(); protectedUntil.clear(); upgrades.clear(); beds.clear();
    }
}
