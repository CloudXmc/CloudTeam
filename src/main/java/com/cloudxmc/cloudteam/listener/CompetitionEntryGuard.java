package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.competition.ArenaPoint;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** 大圈权限守卫；传送后的实体巡检不依赖 Folia 1.21.11 不触发的 PlayerTeleportEvent。 */
public final class CompetitionEntryGuard implements Listener, AutoCloseable {
    /** 除取消句柄外，字段只在对应玩家 Entity 上下文中读写。 */
    private static final class Watch {
        private ArenaPoint outside;
        private boolean returning;
        private Long warnedAt;
        private volatile SchedulerUtil.Cancelable task;
    }

    private final CloudTeamPlugin plugin;
    private final Map<UUID, Watch> watches = new ConcurrentHashMap<>();
    private volatile boolean closed;

    public CompetitionEntryGuard(CloudTeamPlugin plugin) {
        this.plugin = plugin;
        SchedulerUtil.runGlobal(() -> {
            if (!closed) for (Player player : Bukkit.getOnlinePlayers()) track(player);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void join(PlayerJoinEvent event) { track(event.getPlayer()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void quit(PlayerQuitEvent event) {
        Watch watch = watches.remove(event.getPlayer().getUniqueId());
        if (watch != null && watch.task != null) watch.task.cancel();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void rememberMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        Watch watch = watches.get(event.getPlayer().getUniqueId());
        var service = plugin.competitionService();
        var arena = service == null ? null : service.arenas().arena();
        if (watch != null && !watch.returning && (arena == null || !arena.containsXZ(event.getTo())))
            watch.outside = ArenaPoint.of(event.getTo());
    }

    private Watch track(Player player) {
        if (closed) return null;
        Watch watch = new Watch();
        Watch previous = watches.putIfAbsent(player.getUniqueId(), watch);
        if (previous != null) return previous;
        if (closed) { watches.remove(player.getUniqueId(), watch); return null; }
        schedule(player, watch);
        return watch;
    }

    /** 移动和传送巡检都在该玩家的 Entity 上，拒绝动作不受提示限速影响。 */
    public void warnBlocked(Player player) {
        Watch watch = watches.get(player.getUniqueId());
        if (watch == null) watch = track(player);
        if (watch == null || closed) return;
        long now = System.nanoTime();
        if (watch.warnedAt != null && now - watch.warnedAt < TimeUnit.SECONDS.toNanos(1)) return;
        watch.warnedAt = now;
        plugin.messages().send(player, "competition.entry-blocked", Map.of());
    }

    private boolean current(Player player, Watch watch) {
        return !closed && watches.get(player.getUniqueId()) == watch && player.isOnline();
    }

    private void schedule(Player player, Watch watch) {
        if (closed) return;
        watch.task = SchedulerUtil.runAtEntityDelayedTask(player, () -> {
            if (!current(player, watch)) return;
            inspect(player, watch);
            if (current(player, watch)) schedule(player, watch);
        }, 2);
        // 停用可能与注册调度同时发生，不能留下仍持有旧插件的任务。
        if (closed || watches.get(player.getUniqueId()) != watch) watch.task.cancel();
    }

    private void inspect(Player player, Watch watch) {
        var service = plugin.competitionService();
        var arena = service == null ? null : service.arenas().arena();
        var location = player.getLocation();
        if (arena == null || !arena.containsXZ(location)) {
            if (!watch.returning) watch.outside = ArenaPoint.of(location);
            return;
        }
        if (watch.returning || service.players().restoring(player.getUniqueId())
                || service.players().pending(player.getUniqueId()) && !service.participant(player.getUniqueId())
                || service.authorized(player.getUniqueId()) || PermissionUtil.isAdmin(player)) return;
        ArenaPoint destination = watch.outside;
        if (destination == null || arena.containsXZ(destination.world(), destination.x(), destination.z())
                || Bukkit.getWorld(destination.world()) == null) {
            var spawn = player.getRespawnLocation();
            if (spawn == null || arena.containsXZ(spawn)) spawn = player.getWorld().getSpawnLocation();
            if (arena.containsXZ(spawn)) {
                // 初次登录就在圈内且没有场外出生点时，不把玩家送进虚空或死循环传送。
                player.kick(plugin.messages().component("competition.entry-no-safe-return", Map.of()));
                return;
            }
            destination = ArenaPoint.of(spawn);
        }
        watch.returning = true;
        warnBlocked(player);
        try {
            SchedulerUtil.teleport(player, destination.location()).whenComplete((ok, error) ->
                    SchedulerUtil.runAtEntity(player, () -> {
                        if (current(player, watch)) watch.returning = false;
                    }));
        } catch (RuntimeException error) { watch.returning = false; }
    }

    @Override public void close() {
        closed = true;
        watches.values().forEach(watch -> { if (watch.task != null) watch.task.cancel(); });
        watches.clear();
    }
}
