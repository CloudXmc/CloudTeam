package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.model.TeamRecord;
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
        if (team == null || !creationSettings.broadcastOnCreate()) return;
        Component message = plugin.messages().componentWithoutPrefix(
                "create.broadcast",
                Map.of(
                        "team", team.name(),
                        "player", MiniMessage.miniMessage().escapeTags(creatorName),
                        "capacity", String.valueOf(team.memberLimit()),
                        "capacity_name", capacityName(team.memberLimit())));
        for (Player player : Bukkit.getOnlinePlayers()) {
            SchedulerUtil.runAtEntity(player, () -> player.sendMessage(message));
        }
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
