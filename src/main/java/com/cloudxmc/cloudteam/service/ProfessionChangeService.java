package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.ProfessionChangeSettings;
import com.cloudxmc.cloudteam.economy.TeamEconomy;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.ProfessionChangeRepository;
import org.bukkit.entity.Player;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** SQL 阶段异步、经济阶段在玩家 Entity；没有跨 Region 或数据库的同步等待。 */
public final class ProfessionChangeService {
    private final CloudTeamPlugin plugin;
    private final ProfessionChangeRepository repository;
    private final TeamEconomy economy;
    private final ProfessionChangeSettings settings;
    private final java.util.Set<CompletableFuture<String>> inFlight = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile boolean stopped;

    public ProfessionChangeService(CloudTeamPlugin plugin, ProfessionChangeRepository repository,
                                   TeamEconomy economy, ProfessionChangeSettings settings) {
        this.plugin = plugin; this.repository = repository; this.economy = economy; this.settings = settings;
    }
    public ProfessionChangeSettings settings() { return settings; }
    public synchronized CompletableFuture<Void> stop() {
        stopped = true;
        return CompletableFuture.allOf(inFlight.toArray(CompletableFuture[]::new));
    }
    private boolean active() { return !stopped && plugin.isEnabled() && !plugin.updatePrepared(); }

    public synchronized CompletableFuture<String> change(Player player, ProfessionType profession) {
        if (!active() || !settings.enabled()) return CompletableFuture.completedFuture("disabled");
        if (!economy.available()) return CompletableFuture.completedFuture("no-economy");
        var uuid = player.getUniqueId();
        String name = player.getName();
        CompletableFuture<String> pending = sql(() -> repository.reserve(uuid, profession, settings.cost())).thenCompose(reservation -> {
            if (reservation.request() == null) return CompletableFuture.completedFuture(reservation.status());
            var request = reservation.request();
            return sql(() -> repository.transition(request, "PREPARED", "DEBITING"))
                    .thenCompose(marked -> {
                        if (!marked) return CompletableFuture.completedFuture("review");
                        return atPlayer(player, () -> {
                            if (!active() || !player.isOnline()) return "cancelled";
                            var result = economy.withdraw(player, request.cost());
                            return switch (result.status()) {
                                case SUCCESS -> "paid";
                                case INSUFFICIENT_FUNDS -> "insufficient";
                                case UNAVAILABLE -> "no-economy";
                                // 提供者抛错或返回失败时不能假定未扣款，不自动重复扣/退款。
                                case FAILED -> "review";
                            };
                        }, "cancelled");
                    }).thenCompose(payment -> {
                        if (payment.equals("review")) return CompletableFuture.completedFuture("review");
                        if (!payment.equals("paid")) return sql(() -> {
                            if (!repository.transition(request, "DEBITING", "CANCELLED")) return "review";
                            return payment;
                        });
                        return sql(() -> {
                            if (!repository.transition(request, "DEBITING", "DEBITED")) throw new IllegalStateException("支付状态更新失败");
                            return repository.commit(request, name);
                        }).thenCompose(committed -> {
                            if (committed) return CompletableFuture.completedFuture("success");
                            // 只有明确事务未提交的资格失效可以补偿；未知提交结果保留支付锁。
                            return sql(() -> repository.transition(request, "DEBITED", "REFUNDING"))
                                    .thenCompose(marked -> marked
                                            ? atPlayer(player, () -> plugin.isEnabled() && economy.deposit(player, request.cost()), false)
                                            : CompletableFuture.completedFuture(false))
                                    .thenCompose(refunded -> refunded ? sql(() ->
                                            repository.transition(request, "REFUNDING", "REFUNDED") ? "refunded" : "review")
                                            : CompletableFuture.completedFuture("review"));
                        });
                    });
        }).exceptionally(error -> {
            plugin.getLogger().warning("更换职业记录需核查，玩家 UUID=" + uuid + "，原因=" + error.getMessage());
            return "review";
        });
        inFlight.add(pending);
        pending.whenComplete((result, error) -> inFlight.remove(pending));
        return pending;
    }

    private static <T> CompletableFuture<T> atPlayer(Player player, Supplier<T> action, T retired) {
        var result = new java.util.concurrent.atomic.AtomicReference<T>(retired);
        return SchedulerUtil.runAtEntityCompletion(player, () -> result.set(action.get()))
                .thenApply(ignored -> result.get());
    }
    private static <T> CompletableFuture<T> sql(SqlSupplier<T> action) {
        return SchedulerUtil.supplyAsync(() -> {
            try { return action.get(); }
            catch (Exception error) { throw new IllegalStateException(error); }
        });
    }
    private interface SqlSupplier<T> { T get() throws Exception; }
}
