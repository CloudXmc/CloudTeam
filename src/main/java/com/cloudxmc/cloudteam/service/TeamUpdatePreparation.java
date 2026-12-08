package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.gui.TeamMenuIdentity;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;

/** 在插件仍启用时完成 Entity 清理；不让强制卸载后的跨 Region 操作成为隐患。 */
public final class TeamUpdatePreparation {
    private final CloudTeamPlugin plugin;
    private CompletableFuture<Void> pending;
    public TeamUpdatePreparation(CloudTeamPlugin plugin) { this.plugin = plugin; }
    public synchronized CompletableFuture<Void> prepare() {
        if (pending != null) return pending;
        plugin.prepareUpdate();
        if (plugin.menuService() != null) plugin.menuService().stop();
        var completions = new ArrayList<CompletableFuture<?>>();
        if (plugin.competitionService() != null) completions.add(plugin.competitionService().stop());
        if (plugin.professionChangeService() != null) completions.add(plugin.professionChangeService().stop());
        if (plugin.teamTaskService() != null) completions.add(plugin.teamTaskService().stop());
        for (var player : Bukkit.getOnlinePlayers()) completions.add(SchedulerUtil.runAtEntityCompletion(player, () -> {
            if (!player.isOnline()) return;
            if (TeamMenuIdentity.isTeamMenu(player.getOpenInventory().getTopInventory())) player.closeInventory();
        }));
        // 侧栏 close 的清理任务在以上 Entity 屏障之前入队，完成后才提示可以卸载。
        pending = CompletableFuture.allOf(completions.toArray(CompletableFuture[]::new));
        return pending;
    }
}
