package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.config.SkinLookupSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.*;

/** 按名称查询正版纹理；有界队列、全服限速，不持有玩家/背包对象。 */
public final class OfflineSkinResolver {
    private record Request(UUID owner, String name, CompletableFuture<PlayerSkinStore.Skin> result) { }
    private final PlayerSkinStore store;
    private final SkinLookupSettings settings;
    private final Set<CompletableFuture<?>> requests = ConcurrentHashMap.newKeySet();
    private final Map<UUID, CompletableFuture<PlayerSkinStore.Skin>> results = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Request> queue = new ConcurrentLinkedQueue<>();
    private final SchedulerUtil.Cancelable ticker;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private volatile boolean closed;

    public OfflineSkinResolver(PlayerSkinStore store, SkinLookupSettings settings) {
        this.store = store; this.settings = settings;
        ticker = settings.enabled() ? SchedulerUtil.runAsyncTimer(this::drain, 1, 40) : () -> { };
    }

    public synchronized CompletableFuture<PlayerSkinStore.Skin> resolve(UUID owner, String name) {
        var existing = results.get(owner);
        if (existing != null) return existing;
        if (closed || !settings.enabled() || name == null || !name.matches("[a-zA-Z0-9_]{3,16}")
                || !store.mayLookup(owner) || results.size() >= 128)
            return CompletableFuture.completedFuture(null);
        var result = new CompletableFuture<PlayerSkinStore.Skin>();
        var request = new Request(owner, name, result);
        results.put(owner, result); queue.add(request);
        // 排队最多一分钟；多人查看同一头像共享结果，超时后移除所有订阅引用。
        result.orTimeout(60, TimeUnit.SECONDS).whenComplete((v, error) -> {
            results.remove(owner, result); queue.remove(request);
        });
        return result;
    }

    private synchronized void drain() {
        if (closed || requests.size() >= 2) return;
        Request request = queue.poll();
        if (request == null || request.result().isDone()) return;
        // Folia 1.21.11 离线核心的名字缓存会返回离线 UUID，因此先异步取得正版 UUID。
        // 只把此 UUID 用于纹理查询，数据库、比赛和封禁继续使用原离线 UUID。
        var nameLookup = http.sendAsync(HttpRequest.newBuilder(
                        URI.create("https://api.mojang.com/users/profiles/minecraft/" + request.name()))
                        .timeout(Duration.ofSeconds(8)).GET().build(), HttpResponse.BodyHandlers.ofString());
        var lookup = nameLookup.thenApply(response -> {
                    if (response.statusCode() != 200) throw new IllegalStateException("皮肤名字查询未成功：" + response.statusCode());
                    String id = JsonParser.parseString(response.body()).getAsJsonObject().get("id").getAsString();
                    if (!id.matches("[a-fA-F0-9]{32}")) throw new IllegalStateException("正版 UUID 格式无效");
                    return UUID.fromString(id.substring(0,8) + "-" + id.substring(8,12) + "-" + id.substring(12,16)
                            + "-" + id.substring(16,20) + "-" + id.substring(20));
                }).thenCompose(id -> {
                    if (closed) return CompletableFuture.failedFuture(new CancellationException());
                    // 无 Region 所有权的 detached profile；update 为官方异步网络 API。
                    return SchedulerUtil.supplyGlobal(() -> Bukkit.createPlayerProfile(id));
                })
                .thenCompose(profile -> profile.update());
        requests.add(lookup);
        lookup.whenComplete((v, error) -> requests.remove(lookup));
        // 原请求未终止前仍占并发槽，不能通过超时不断新建网络请求。
        lookup.thenApply(profile -> {
            var textures = profile.getTextures();
            return textures.getSkin() == null ? null : new PlayerSkinStore.Skin(textures.getSkin().toExternalForm(),
                    textures.getSkinModel() == org.bukkit.profile.PlayerTextures.SkinModel.SLIM);
        }).orTimeout(12, TimeUnit.SECONDS).handle((skin, error) -> error == null ? skin : null)
                .thenCompose(skin -> {
                    if (closed) return CompletableFuture.completedFuture(null);
                    return SchedulerUtil.supplyAsync(() -> {
                        if (closed) return null;
                        // 在线服务器刚采到的真实纹理优先，不被同名正版账户覆盖。
                        synchronized (store) {
                            var existing = store.cached(request.owner());
                            if (existing != null) return existing;
                            if (skin != null) store.remember(request.owner(), skin);
                            else store.suppressLookup(request.owner(), System.currentTimeMillis() + settings.failedMinutes() * 60_000L);
                        }
                        try { store.save(request.owner()); }
                        catch (Exception error) { java.util.logging.Logger.getLogger("CloudTeam").warning("头像查询结果缓存保存失败：" + request.owner()); }
                        return skin;
                    });
                }).whenComplete((skin, error) -> {
                    if (error == null) request.result().complete(skin);
                    else request.result().completeExceptionally(error);
                });
    }

    public synchronized void close() {
        closed = true; ticker.cancel();
        http.shutdownNow();
        for (var request : requests) request.cancel(false);
        requests.clear(); queue.clear();
        for (var result : results.values()) result.complete(null);
        results.clear();
    }
}
