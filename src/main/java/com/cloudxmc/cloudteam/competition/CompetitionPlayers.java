package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.integration.McMmoCompetitionBridge;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.*;

/** 个人进退场：Entity 处理活体状态，Async 只接收已序列化的恢复快照。 */
public final class CompetitionPlayers {
    private final CloudTeamPlugin plugin;
    private final CompetitionPlayerStore store;
    private final CompetitionFlightRecovery flightRecovery;
    private final McMmoCompetitionBridge mcMmo;
    private final NamespacedKey restoredMarker;
    private final NamespacedKey exitBedMarker;
    private final Map<UUID, CompetitionPlayerStore.State> states = new ConcurrentHashMap<>();
    private final Map<UUID, CompletableFuture<Void>> restorations = new ConcurrentHashMap<>();
    private final Set<UUID> entering = ConcurrentHashMap.newKeySet();
    private final Map<UUID, ArenaPoint> permittedTeleports = new ConcurrentHashMap<>();
    private final Map<UUID, SchedulerUtil.Cancelable> deathWatches = new ConcurrentHashMap<>();
    private volatile boolean closed;
    public CompetitionPlayers(CloudTeamPlugin plugin, McMmoCompetitionBridge bridge) {
        this.plugin = plugin; mcMmo = bridge;
        restoredMarker = new NamespacedKey(plugin, "competition-restored");
        exitBedMarker = new NamespacedKey(plugin, "competition-exit-bed");
        store = new CompetitionPlayerStore(plugin.getDataFolder().toPath().resolve("competition"));
        flightRecovery = new CompetitionFlightRecovery(plugin);
    }
    public CompletableFuture<Void> load() { return store.loadIndex(); }
    public boolean pending(UUID id) { return store.pending(id) || states.containsKey(id) || entering.contains(id); }
    public boolean restoring(UUID id) { return restorations.containsKey(id); }
    public void joined(UUID id) { store.joined(id); }

    public CompletableFuture<Boolean> enter(Player player, ArenaPoint waiting) {
        UUID id = player.getUniqueId();
        return SchedulerUtil.supplyAtEntity(player, () -> {
            if (closed || !player.isOnline() || pending(id) || player.isDead()
                    || player.getGameMode() == GameMode.SPECTATOR || !player.getItemOnCursor().getType().isAir()
                    || player.isInsideVehicle()) return null;
            player.closeInventory();
            var snapshot = store.capture(player);
            entering.add(id); states.put(id, snapshot);
            return snapshot;
        }).thenCompose(snapshot -> {
            if (snapshot == null) return CompletableFuture.completedFuture(false);
            return store.save(id, snapshot).thenCompose(ignored -> SchedulerUtil.supplyAtEntity(player, () -> {
                if (closed || !player.isOnline() || !plugin.competitionService().participant(id)) return CompletableFuture.completedFuture(false);
                if (mcMmo != null) mcMmo.enter(player);
                CompetitionFlightState.participant(player,plugin);
                player.getInventory().clear(); player.setItemOnCursor(null);
                CompetitionPlayerAttributes.enter(player);
                player.getInventory().setItem(8, exitBed(true));
                var entrant = plugin.competitionService().entrant(id);
                if (entrant != null) {
                    player.getInventory().setHelmet(CompetitionArmor.create(Material.LEATHER_HELMET, entrant.side()));
                    player.getInventory().setChestplate(CompetitionArmor.create(Material.LEATHER_CHESTPLATE, entrant.side()));
                }
                player.setGameMode(GameMode.ADVENTURE); player.setAllowFlight(false);
                player.setHealth(Math.min(20, player.getAttribute(Attribute.MAX_HEALTH).getValue()));
                player.setFoodLevel(20); player.setSaturation(5); player.setFireTicks(0); player.setFallDistance(0);
                clearPotionEffects(player);
                return move(player, waiting);
            }).thenCompose(future -> future));
        }).orTimeout(30, TimeUnit.SECONDS).whenComplete((ok, error) -> entering.remove(id));
    }

    void clearPreparationEffects(Player player, CompetitionService service, UUID ticket) {
        SchedulerUtil.runAtEntityDelayed(player, () -> {
            UUID id = player.getUniqueId();
            // 延迟执行时重新确认比赛和参赛状态，避免清除退场后还原的效果。
            if (closed || !service.current(ticket) || service.phase() != CompetitionService.Phase.PREPARING
                    || !service.participant(id) || !states.containsKey(id) || restoring(id)
                    || !player.isOnline() || player.isDead()) return;
            clearPotionEffects(player);
        }, 1L);
    }

    private static void clearPotionEffects(Player player) {
        for (var effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
    }

    public CompletableFuture<Boolean> start(Player player, ArenaPoint spawn, boolean red) {
        return start(player,spawn,red ? 0 : 1);
    }
    public CompletableFuture<Boolean> start(Player player, ArenaPoint spawn, int side) {
        var service = plugin.competitionService();
        UUID ticket = service.matchId();
        return SchedulerUtil.supplyAtEntity(player, () -> {
            var entrant = service.entrant(player.getUniqueId());
            var round = service.bedwars().round();
            if (closed || !player.isOnline() || !states.containsKey(player.getUniqueId())
                    || !service.current(ticket) || !(service.phase() == CompetitionService.Phase.STARTING
                    || service.phase() == CompetitionService.Phase.RUNNING && round != null && round.waiting(player.getUniqueId()))
                    || entrant == null || entrant.side() != side || restoring(player.getUniqueId())
                    || round == null || !round.open() || !round.id().equals(ticket))
                return CompletableFuture.completedFuture(false);
            player.getInventory().clear(); player.setGameMode(GameMode.SURVIVAL);
            CompetitionFlightState.participant(player,plugin);
            CompetitionPlayerAttributes.enforce(player);
            BedWarsRuntime.resetVitals(player);
            BedWarsEquipment.spawn(plugin,player,round,side);
            player.setFlying(false); player.setAllowFlight(false);
            return move(player, spawn);
        }).thenCompose(future -> future).orTimeout(30, TimeUnit.SECONDS);
    }
    public void spectate(Player player, ArenaPoint point) {
        var service = plugin.competitionService();
        if (service == null || point == null) return;
        UUID ticket = service.matchId();
        SchedulerUtil.runAtEntity(player, () -> {
            // 排队期间可能已经退场、重载或开始恢复，不能再清空已归还的背包和修改飞行。
            if (closed || plugin.competitionService() != service || ticket == null || !service.current(ticket)
                    || (service.phase() != CompetitionService.Phase.RUNNING && service.phase() != CompetitionService.Phase.CELEBRATING)
                    || !service.spectating(player.getUniqueId())
                    || restoring(player.getUniqueId()) || !player.isOnline() || player.isDead()) return;
            player.getInventory().clear(); player.setGameMode(GameMode.SURVIVAL);
            player.setInvisible(true); player.setInvulnerable(true); player.setCollidable(false); player.setCanPickupItems(false);
            CompetitionFlightState.spectator(player,plugin);
            player.setAllowFlight(true); player.setFlying(true); player.setFireTicks(0); player.setFallDistance(0);
            player.getInventory().setItem(8, exitBed(true));
            player.getInventory().setHeldItemSlot(0);
            move(player, point);
        });
    }
    public CompletableFuture<Boolean> move(Player player, ArenaPoint point) {
        UUID id = player.getUniqueId();
        permittedTeleports.put(id, point);
        try {
            return SchedulerUtil.teleport(player, point.location()).whenComplete((ok, error) -> permittedTeleports.remove(id, point));
        } catch (Throwable error) {
            permittedTeleports.remove(id, point);
            return CompletableFuture.failedFuture(error);
        }
    }
    public boolean allowedTeleport(UUID id, Location target) {
        ArenaPoint point = permittedTeleports.get(id);
        return point != null && target != null && target.getWorld() != null
                && point.world().equals(target.getWorld().getUID())
                && Math.abs(point.x() - target.getX()) < 0.05 && Math.abs(point.y() - target.getY()) < 0.05
                && Math.abs(point.z() - target.getZ()) < 0.05;
    }
    public CompletableFuture<Void> restore(Player player) {
        UUID id = player.getUniqueId();
        if (!pending(id)) return CompletableFuture.completedFuture(null);
        var promise = new CompletableFuture<Void>();
        var existing = restorations.putIfAbsent(id, promise);
        if (existing != null) return existing;
        store.read(id).thenCompose(saved -> SchedulerUtil.supplyAtEntity(player, () -> restoreOnEntity(player, saved))
                .thenCompose(future -> future)).orTimeout(40, TimeUnit.SECONDS).whenComplete((v, error) -> {
            restorations.remove(id, promise);
            if (error == null) promise.complete(null); else promise.completeExceptionally(error);
        });
        return promise;
    }
    private CompletableFuture<Void> restoreOnEntity(Player player, CompetitionPlayerStore.State saved) {
        UUID id = player.getUniqueId();
        if (closed) return CompletableFuture.failedFuture(new CancellationException("比赛管理器已关闭"));
        if (!player.isOnline()) return CompletableFuture.completedFuture(null);
        if (player.isDead()) { afterDeath(player); return CompletableFuture.completedFuture(null); }
        CompetitionFlightState.clear(player,plugin);
        var state = saved != null ? saved : states.get(id);
        if (state == null) { store.complete(id); states.remove(id); return CompletableFuture.completedFuture(null); }
        if (mcMmo != null) mcMmo.leave(player);
        // 核心保存时会把背包和 PDC 一同保存；登录读到相同恢复标记后才删除磁盘恢复日志。
        if (state.transaction().toString().equals(player.getPersistentDataContainer().get(restoredMarker, PersistentDataType.STRING))) {
            return store.acknowledge(id).thenRun(() -> {
                states.remove(id);
                flightRecovery.restore(player, state.flight(), state.flying());
            });
        }
        store.restore(player, state);
        return move(player, state.returnPoint()).thenCompose(ok -> SchedulerUtil.supplyAtEntity(player, () -> {
            if (!Boolean.TRUE.equals(ok) || !player.isOnline()) throw new IllegalStateException("比赛返回传送未完成");
            player.getPersistentDataContainer().set(restoredMarker, PersistentDataType.STRING, state.transaction().toString());
            store.complete(id); states.remove(id);
            flightRecovery.restore(player, state.flight(), state.flying());
            if (plugin.teamHealthService() != null) plugin.teamHealthService().refresh(id);
            return null;
        }));
    }
    public void quit(Player player) {
        CompetitionFlightState.clear(player,plugin);
        flightRecovery.cancel(player.getUniqueId());
        if (mcMmo != null) mcMmo.leave(player);
        permittedTeleports.remove(player.getUniqueId());
        var watch = deathWatches.remove(player.getUniqueId()); if (watch != null) watch.cancel();
        if (!entering.contains(player.getUniqueId())) states.remove(player.getUniqueId());
    }
    /** Folia 1.21.11 respawn 的异步放回流程不发 PlayerRespawnEvent；在实体所有权内检查存活。 */
    public void afterDeath(Player player) {
        UUID id = player.getUniqueId();
        var previous = deathWatches.remove(id); if (previous != null) previous.cancel();
        watchRespawn(player);
    }
    private void watchRespawn(Player player) {
        if (closed) { deathWatches.remove(player.getUniqueId()); return; }
        deathWatches.put(player.getUniqueId(), SchedulerUtil.runAtEntityDelayedTask(player, () -> {
            UUID id = player.getUniqueId(); deathWatches.remove(id);
            if (closed || !player.isOnline()) return;
            if (player.isDead()) { watchRespawn(player); return; }
            var service = plugin.competitionService();
            if(service!=null&&service.participant(id)&&service.phase()==CompetitionService.Phase.CELEBRATING){
                if(service.spectating(id))spectate(player,service.spectator());
                return;
            }
            if (service != null && service.participant(id) && service.phase() == CompetitionService.Phase.RUNNING)
                service.bedwars().revived(player);
            else if (pending(id)) restore(player);
        }, 5));
    }
    public void close() {
        closed = true; flightRecovery.close(); deathWatches.values().forEach(SchedulerUtil.Cancelable::cancel); deathWatches.clear();
        permittedTeleports.clear(); states.clear(); entering.clear();
    }

    public NamespacedKey exitBedMarker() { return exitBedMarker; }
    private ItemStack exitBed(boolean red) {
        return CompetitionExitBed.create(exitBedMarker, red,
                plugin.messages().plain("competition.exit-bed.name", Map.of()),
                plugin.messages().list("competition.exit-bed.lore"));
    }
}
