package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CompetitionSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.entity.Player;
import java.util.*;
import java.util.concurrent.*;

/** 只负责场地配置、备份和还原；比赛占用状态由比赛服务控制。 */
public final class CompetitionArenaManager {
    private final CloudTeamPlugin plugin;
    private final ArenaStorage storage;
    private final CompetitionLoot loot;
    private volatile CompetitionSettings settings;
    private final Map<UUID, Map<String, ArenaPoint>> selections = new ConcurrentHashMap<>();
    private final Map<UUID, Double> voidHeights = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> buildHeights = new ConcurrentHashMap<>();
    private final Set<UUID> mapEditors = ConcurrentHashMap.newKeySet();
    private volatile ArenaStorage.Saved saved;
    private volatile ArenaDefinition pendingArena;
    private volatile boolean busy = true;
    private volatile boolean closed;
    private volatile boolean reserved;
    private volatile boolean operationBusy = true;

    public CompetitionArenaManager(CloudTeamPlugin plugin, CompetitionSettings settings) {
        this.plugin = plugin; this.settings = settings;
        storage = new ArenaStorage(plugin.getDataFolder().toPath().resolve("competition"));
        loot = new CompetitionLoot(plugin, settings);
    }
    public CompletableFuture<Void> load() {
        return loot.load().thenCompose(v -> storage.load()).thenCompose(loaded -> {
            if (closed) return CompletableFuture.failedFuture(new CancellationException());
            saved = loaded;
            // 每次进程启动都先还原，处理崩溃遗留比赛；失败时保持 busy 锁定。
            return loaded == null ? CompletableFuture.completedFuture(null)
                    : storage.reset(loaded, () -> !closed).thenCompose(v -> loot.refill(loaded.arena(), () -> !closed));
        }).thenRun(() -> busy = false).whenComplete((v, error) -> operationBusy = false);
    }
    public ArenaDefinition arena() { return pendingArena != null ? pendingArena : saved == null ? null : saved.arena(); }
    public synchronized boolean available() { return !closed && !busy && saved != null && !reserved && selections.isEmpty(); }
    public synchronized boolean reserve() { if (!available()) return false; reserved = true; return true; }
    public synchronized void release() { reserved = false; }
    public void configure(CompetitionSettings settings) { this.settings = settings; loot.configure(settings); }
    public CompetitionLoot loot() { return loot; }
    public synchronized boolean canEditSupplies() { return !closed && !busy && !reserved && saved != null; }
    public synchronized boolean canReset() { return !closed && !operationBusy && saved != null; }
    public synchronized CompletableFuture<Void> editSupplies(CompetitionLoot.State updated) {
        if (!canEditSupplies()) return CompletableFuture.failedFuture(new IllegalStateException("赛场正在使用"));
        busy = true;
        operationBusy = true;
        return loot.save(updated).whenComplete((v, error) -> { operationBusy = false; busy = false; });
    }
    public boolean editing(UUID id) {
        return !busy && !reserved && (selections.containsKey(id)
                || mapEditors.contains(id) && !plugin.competitionService().occupied());
    }

    /** 管理员编辑模式关闭时刷新还原快照，确保赛后重置保留已编辑地图。 */
    public synchronized void mapEditMode(Player player, boolean enabled) {
        UUID id = player.getUniqueId();
        if (enabled) {
            if (closed || busy || reserved || saved == null || plugin.competitionService().occupied()) {
                message(player, "busy"); return;
            }
            mapEditors.add(id);
            message(player, "map-edit-enabled");
            return;
        }
        if (!mapEditors.remove(id)) { message(player, "map-edit-disabled"); return; }
        if (busy || reserved || saved == null || plugin.competitionService().occupied()) {
            message(player, "map-edit-save-failed"); return;
        }
        busy = true;
        operationBusy = true;
        ArenaDefinition definition = saved.arena();
        storage.capture(definition, () -> !closed && !plugin.competitionService().occupied())
                .whenComplete((snapshot, error) -> {
                    if (error == null) saved = snapshot;
                    else plugin.getLogger().warning("管理员地图编辑快照更新失败：" + error.getMessage());
                    operationBusy = false;
                    busy = false;
                    SchedulerUtil.runAtEntity(player, () -> {
                        if (player.isOnline()) message(player, error == null
                                ? "map-edit-disabled" : "map-edit-save-failed");
                    });
                });
    }

    public void stopMapEditing(UUID id) { mapEditors.remove(id); }
    public synchronized void select(Player player, String key) {
        if (busy || reserved || plugin.competitionService().occupied()) { message(player, "busy"); return; }
        ArenaPoint point = Set.of("a", "b", "inner-a", "inner-b").contains(key)
                ? ArenaBlockSelection.target(player) : ArenaPoint.of(player.getLocation());
        if (point == null) { message(player, "target-block-required"); return; }
        selections.computeIfAbsent(player.getUniqueId(), ignored -> new ConcurrentHashMap<>()).put(key, point);
        plugin.messages().send(player, "competition.point-set", Map.of("point", CompetitionPointLabels.selection(plugin.messages(),key)));
    }
    public synchronized void save(Player player, String name) {
        if (busy || reserved || plugin.competitionService().occupied()) { message(player, "busy"); return; }
        var s = selections.getOrDefault(player.getUniqueId(), Map.of());
        List<String> required = new ArrayList<>(List.of("a", "b", "inner-a", "inner-b", "wait", "spectator"));
        if (!s.keySet().containsAll(required)) { message(player, "points-missing"); return; }
        var a = s.get("a"); var b = s.get("b");
        if (s.values().stream().anyMatch(p -> !p.world().equals(a.world()))) { message(player, "invalid-region"); return; }
        var red = new ArrayList<ArenaPoint>(); var blue = new ArrayList<ArenaPoint>();
        boolean hasInnerA = s.containsKey("inner-a"), hasInnerB = s.containsKey("inner-b");
        if (hasInnerA != hasInnerB) { message(player, "inner-invalid"); return; }
        var ia = s.getOrDefault("inner-a", a); var ib = s.getOrDefault("inner-b", b);
        var boundary = new ArenaBoundary((int) Math.floor(Math.min(ia.x(), ib.x())), (int) Math.floor(Math.min(ia.y(), ib.y())),
                (int) Math.floor(Math.min(ia.z(), ib.z())), (int) Math.floor(Math.max(ia.x(), ib.x())), (int) Math.floor(Math.max(ia.y(), ib.y())),
                (int) Math.floor(Math.max(ia.z(), ib.z())));
        // 兼容旧命令；新场地无需在保存圈地前设置队伍出生点。
        if (s.containsKey("red1")) red.add(s.get("red1"));
        if (s.containsKey("blue1")) blue.add(s.get("blue1"));
        var arena = new ArenaDefinition(name, a.world(), (int) Math.floor(Math.min(a.x(), b.x())),
                (int) Math.floor(Math.min(a.y(), b.y())), (int) Math.floor(Math.min(a.z(), b.z())),
                (int) Math.floor(Math.max(a.x(), b.x())), (int) Math.floor(Math.max(a.y(), b.y())),
                (int) Math.floor(Math.max(a.z(), b.z())), voidHeights.getOrDefault(player.getUniqueId(), settings.voidY()),
                buildHeights.getOrDefault(player.getUniqueId(), settings.buildMaxY()),
                boundary,
                s.get("wait"), s.get("spectator"), red, blue);
        boolean inside = required.stream().filter(k -> !Set.of("a", "b", "inner-a", "inner-b").contains(k)).allMatch(k -> {
            var p = s.get(k); return arena.contains(p.world(), p.x(), p.y(), p.z()) && p.y() > arena.voidY();
        });
        if (boundary.minY() < arena.minY() || boundary.maxY() > arena.maxY() || boundary.minX() < arena.minX() || boundary.minZ() < arena.minZ()
                || boundary.maxX() > arena.maxX() || boundary.maxZ() > arena.maxZ()
                || java.util.stream.Stream.concat(red.stream(), blue.stream()).anyMatch(p -> !boundary.contains(p.x(), p.z())
                || p.y() < boundary.minY() || p.y() >= boundary.maxY() + 1)) {
            message(player, "inner-invalid"); return;
        }
        long volume = arena.resetVolume();
        long limit = settings.maxBlocks();
        if (!inside || volume < 1
                || arena.minY() < player.getWorld().getMinHeight()
                || arena.maxY() >= player.getWorld().getMaxHeight()) { message(player, "invalid-region"); return; }
        if (volume > limit) {
            plugin.messages().send(player, "competition.arena-volume-limit",
                    Map.of("volume", String.valueOf(volume), "limit", String.valueOf(limit)));
            return;
        }
        // 体积通过之后才计算分片，避免写出读入端会拒绝的超长选区。
        if (ArenaStorage.sliceCount(boundary) > ArenaStorage.MAX_SLICES) {
            message(player, "arena-slice-limit"); return;
        }
        busy = true; operationBusy = true; pendingArena = arena;
        message(player, "saving");
        storage.capture(arena, () -> !closed).whenComplete((result, error) -> {
            if (closed) return;
            if (error == null) { saved = result; clearSelection(player.getUniqueId()); }
            pendingArena = null; operationBusy = false; busy = false;
            SchedulerUtil.runAtEntity(player, () -> {
                if (player.isOnline()) message(player, error == null ? "saved" : "save-failed");
            });
            if (error != null) plugin.getLogger().warning("比赛场地保存失败：" + error.getMessage());
        });
    }
    public synchronized CompletableFuture<Void> reset() {
        if (saved == null || closed || operationBusy) return CompletableFuture.failedFuture(new IllegalStateException("没有场地快照或正在处理其他操作"));
        operationBusy = true;
        busy = true;
        return storage.reset(saved, () -> !closed).thenCompose(v -> loot.refill(saved.arena(), () -> !closed))
                .whenComplete((v, error) -> { operationBusy = false; if (error == null) busy = false; });
    }
    public CompletableFuture<Void> prepareSupplies() {
        return loot.refill(saved.arena(), () -> !closed && reserved);
    }
    public void voidHeight(Player player, double y) {
        if (busy || reserved || plugin.competitionService().occupied() || !Double.isFinite(y) || y < -2048 || y > 2048) {
            message(player, "invalid-region"); return;
        }
        voidHeights.put(player.getUniqueId(), y);
        plugin.messages().send(player, "competition.void-height", Map.of("y", String.valueOf(y)));
    }
    public void buildHeight(Player player, int y) {
        if (busy || reserved || plugin.competitionService().occupied() || y < -2048 || y > 2048) { message(player, "invalid-region"); return; }
        buildHeights.put(player.getUniqueId(), y);
        plugin.messages().send(player, "competition.build-height-set", Map.of("y", String.valueOf(y)));
    }
    public void clearSelection(UUID id) { selections.remove(id); voidHeights.remove(id); buildHeights.remove(id); }
    public void close() { closed = true; loot.close(); selections.clear(); voidHeights.clear(); buildHeights.clear(); mapEditors.clear(); }
    private void message(Player p, String key) { plugin.messages().send(p, "competition." + key, Map.of()); }
}
