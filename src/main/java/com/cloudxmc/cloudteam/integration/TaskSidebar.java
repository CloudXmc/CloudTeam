package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import org.bukkit.entity.Player;

import java.util.UUID;

/** Bukkit 玩家上下文中的任务侧栏接口，数据包实现与任务业务分离。 */
public interface TaskSidebar extends AutoCloseable {
    boolean available();
    void track(UUID playerUuid);
    void show(Player player, TeamTaskRecord task);
    void clear(Player player);
    void forget(UUID playerUuid);
    void close();
}
