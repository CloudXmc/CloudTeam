package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamExperienceResult;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * 团队全服公告。只广播真实业务事件，不参与玩家个人动作栏提示。
 */
public final class TeamBroadcastService {

    private final CloudTeamPlugin plugin;
    private final CreationSettings creationSettings;

    public TeamBroadcastService(
            CloudTeamPlugin plugin,
            CreationSettings creationSettings
    ) {
        this.plugin = plugin;
        this.creationSettings = creationSettings;
    }

    public void announceCreated(TeamRecord team, String creatorName) {
        if (team == null || !active() || !creationSettings.broadcastOnCreate()) return;
        Component message = plugin.messages().componentWithoutPrefix(
                "create.broadcast",
                Map.of(
                        "team", team.name(),
                        "player", MiniMessage.miniMessage().escapeTags(creatorName),
                        "capacity", String.valueOf(team.memberLimit()),
                        "capacity_name", capacityName(team.memberLimit())));
        broadcast(message);
    }

    /** 只接收事务已提交的升级结果，不按缓存推算，不在菜单点击处重复发布。 */
    public void announceLevelUp(TeamExperienceResult result) {
        if (result == null || !result.leveledUp() || !active() || !creationSettings.broadcastOnLevelUp()) return;
        broadcast(plugin.messages().componentWithoutPrefix("team.level-up-broadcast", Map.of(
                "team", result.teamName(), "old_level", String.valueOf(result.oldLevel()),
                "level", String.valueOf(result.newLevel()))));
    }

    private boolean active() {
        return plugin.isEnabled() && plugin.teamBroadcastService() == this && !plugin.updatePrepared();
    }

    private void broadcast(Component message) {
        SchedulerUtil.runGlobal(() -> {
            if (!active()) return;
            for (Player player : Bukkit.getOnlinePlayers()) {
                SchedulerUtil.runAtEntity(player, () -> {
                    if (active() && player.isOnline()) player.sendMessage(message);
                });
            }
        });
    }

    private String capacityName(int capacity) {
        return switch (capacity) {
            case 3 -> "三人";
            case 4 -> "四人";
            case 5 -> "五人";
            default -> capacity + "人";
        };
    }
}
