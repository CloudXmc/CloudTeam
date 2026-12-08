package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityEvent;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;

/** 可选 GSit 适配：通过 GSit 的可取消前置事件阻止比赛人员坐下。 */
public final class GSitCompetitionListener implements Listener {
    private static final List<String> SIT_EVENTS = List.of(
            "dev.geco.gsit.api.event.PreEntitySitEvent",
            "dev.geco.gsit.api.event.PrePlayerPlayerSitEvent"
    );

    private final CloudTeamPlugin plugin;

    private GSitCompetitionListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    public static boolean registerIfPresent(CloudTeamPlugin plugin) {
        Plugin gsit = plugin.getServer().getPluginManager().getPlugin("GSit");
        if (gsit == null || !gsit.isEnabled()) return false;

        var listener = new GSitCompetitionListener(plugin);
        var manager = plugin.getServer().getPluginManager();
        int registered = 0;
        try {
            for (String className : SIT_EVENTS) {
                Class<?> rawType = Class.forName(className, false, gsit.getClass().getClassLoader());
                if (!Event.class.isAssignableFrom(rawType)) continue;
                @SuppressWarnings("unchecked")
                Class<? extends Event> eventType = (Class<? extends Event>) rawType;
                manager.registerEvent(eventType, listener, EventPriority.HIGHEST,
                        (ignored, event) -> listener.cancelIfRestricted(event), plugin, true);
                registered++;
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            HandlerList.unregisterAll(listener);
            plugin.getLogger().warning("GSit 坐下限制注册失败，比赛仍可运行，但坐下限制未生效：" + error.getMessage());
            return false;
        }

        if (registered == 0) {
            HandlerList.unregisterAll(listener);
            plugin.getLogger().warning("检测到 GSit，但没有找到兼容的坐下事件；比赛坐下限制未启用。");
            return false;
        }
        plugin.getLogger().info("已启用 GSit 比赛坐下限制（包含观战玩家）。");
        return true;
    }

    private void cancelIfRestricted(Event event) {
        if (!(event instanceof Cancellable cancellable)) return;
        Player player = event instanceof PlayerEvent playerEvent ? playerEvent.getPlayer()
                : event instanceof EntityEvent entityEvent && entityEvent.getEntity() instanceof Player target ? target
                : null;
        var service = plugin.competitionService();
        if (player != null && service != null && service.sittingBlocked(player.getUniqueId()))
            cancellable.setCancelled(true);
    }
}
