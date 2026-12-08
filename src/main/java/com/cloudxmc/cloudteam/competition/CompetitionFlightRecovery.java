package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 比赛状态归还后等待安全离圈；只在玩家实体上下文恢复飞行，等待最多600tick。 */
final class CompetitionFlightRecovery implements AutoCloseable {
    private static final int MAX_WAIT_TICKS = 600;
    private final CloudTeamPlugin plugin;
    private final Map<UUID, Attempt> pending = new ConcurrentHashMap<>();
    private volatile boolean closed;

    /** 除调度句柄外，可变字段仅在本次玩家的实体上下文访问。 */
    private static final class Attempt {
        final CompetitionService service;
        final UUID match;
        final boolean allowFlight, flying, enableAfterExit;
        int waited, outsideTicks;
        volatile SchedulerUtil.Cancelable task;

        Attempt(CompetitionService service, boolean allowFlight, boolean flying) {
            this.service = service;
            match = service.matchId();
            this.allowFlight = allowFlight;
            this.flying = flying;
            enableAfterExit = service.settings().finishEnableFlight();
        }
    }

    CompetitionFlightRecovery(CloudTeamPlugin plugin) { this.plugin = plugin; }

    void restore(Player player, boolean allowFlight, boolean flying) {
        if (closed) return;
        var service = plugin.competitionService();
        if (service == null) return;
        UUID id = player.getUniqueId();
        var attempt = new Attempt(service, allowFlight, flying);
        var previous = pending.put(id, attempt);
        if (previous != null && previous.task != null) previous.task.cancel();
        if (closed) { discard(id, attempt); return; }
        schedule(player, id, attempt);
    }

    private void schedule(Player player, UUID id, Attempt attempt) {
        if (closed || pending.get(id) != attempt) { discard(id, attempt); return; }
        try {
            attempt.task = SchedulerUtil.runAtEntityDelayedTask(player, () -> poll(player, id, attempt),
                    () -> pending.remove(id, attempt), 1L);
        } catch (RuntimeException error) {
            discard(id, attempt);
            if (!closed && plugin.isEnabled()) plugin.getLogger().warning("离场飞行恢复调度失败：" + id + " / " + error.getMessage());
            return;
        }
        if (closed || pending.get(id) != attempt) discard(id, attempt);
    }

    private void poll(Player player, UUID id, Attempt attempt) {
        boolean retry = false;
        try {
            var service = attempt.service;
            if (closed || pending.get(id) != attempt || !player.isOnline()
                    || plugin.competitionService() != service
                    || !Objects.equals(service.matchId(), attempt.match) && service.participant(id)) return;
            if (++attempt.waited >= MAX_WAIT_TICKS) return;
            var arena = service.arenas().arena();
            if (player.isDead() || service.participant(id) || service.players().pending(id)
                    || service.players().restoring(id) || arena != null && arena.contains(player.getLocation())) {
                attempt.outsideTicks = 0;
                retry = true;
                return;
            }
            // 给离场传送与其他插件的首tick回调留下落地时间，不需要产生大幅位移。
            if (++attempt.outsideTicks < 2) { retry = true; return; }
            if (player.getGameMode() == GameMode.SPECTATOR) return;
            boolean allow = attempt.enableAfterExit || attempt.allowFlight;
            boolean flying = allow && (attempt.enableAfterExit || attempt.flying);
            if (!flying && player.isFlying()) player.setFlying(false);
            player.setAllowFlight(allow);
            if (flying) { player.setFlying(true); player.setFallDistance(0); }
        } finally {
            if (retry) schedule(player, id, attempt);
            else pending.remove(id, attempt);
        }
    }

    private void discard(UUID id, Attempt attempt) {
        pending.remove(id, attempt);
        var task = attempt.task;
        if (task != null) task.cancel();
    }

    void cancel(UUID id) {
        var attempt = pending.remove(id);
        if (attempt != null && attempt.task != null) attempt.task.cancel();
    }

    @Override public void close() {
        closed = true;
        pending.keySet().forEach(this::cancel);
    }
}
