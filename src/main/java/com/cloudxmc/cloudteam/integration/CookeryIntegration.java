package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.listener.CookeryEventListener;
import org.bukkit.Bukkit;
import org.bukkit.event.Listener;

public final class CookeryIntegration {

    private CookeryIntegration() {
    }

    public static Listener registerIfAvailable(CloudTeamPlugin plugin) {
        if (Bukkit.getPluginManager().getPlugin("KaleidoscopeCookeryPlugin") == null) {
            return null;
        }
        try {
            Listener listener = new CookeryEventListener(plugin);
            Bukkit.getPluginManager().registerEvents(listener, plugin);
            plugin.getLogger().info("已接入森罗物语厨房专用事件");
            return listener;
        } catch (LinkageError | RuntimeException exception) {
            plugin.getLogger().warning("森罗厨房联动加载失败：" + exception.getMessage());
            return null;
        }
    }
}
