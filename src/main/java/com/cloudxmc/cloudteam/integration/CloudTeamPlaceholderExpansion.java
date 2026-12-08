package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.java.JavaPlugin;

public final class CloudTeamPlaceholderExpansion extends PlaceholderExpansion {

    private final CloudTeamPlugin plugin;

    public CloudTeamPlaceholderExpansion(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "cloudteam";
    }

    @Override
    public String getAuthor() {
        return "xWtree / CloudXmc";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (player == null) return "";
        return plugin.placeholderCacheService().get(player.getUniqueId(), params);
    }
}
