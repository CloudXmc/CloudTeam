package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

/** 邀请列表只传 UUID/名称快照；不把跨 Region 的实时玩家对象交给渲染器。 */
public record OnlineMenuPlayer(UUID uuid, String name) {
    public static CompletableFuture<List<OnlineMenuPlayer>> capture() {
        var snapshots = new ConcurrentLinkedQueue<OnlineMenuPlayer>();
        var futures = Bukkit.getOnlinePlayers().stream()
                .map(player -> SchedulerUtil.runAtEntityCompletion(player, () -> {
                    if (player.isOnline()) snapshots.add(new OnlineMenuPlayer(player.getUniqueId(), player.getName()));
                })).toArray(CompletableFuture<?>[]::new);
        return CompletableFuture.allOf(futures).thenApply(ignored -> snapshots.stream()
                .sorted(Comparator.comparing(OnlineMenuPlayer::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(OnlineMenuPlayer::uuid)).toList());
    }
}
