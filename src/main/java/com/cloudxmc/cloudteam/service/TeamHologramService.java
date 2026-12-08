package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;

public final class TeamHologramService {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final CloudTeamPlugin plugin;
    private final TeamService teamService;
    private final NamespacedKey markerKey;
    private SchedulerUtil.Cancelable updateTask;
    private UUID displayUuid;

    public TeamHologramService(CloudTeamPlugin plugin, TeamService teamService) {
        this.plugin = plugin;
        this.teamService = teamService;
        this.markerKey = new NamespacedKey(plugin, "team_leaderboard");
    }

    public void start() {
        stop();
        if (!plugin.getConfig().getBoolean("hologram.enabled", false)) return;
        if (plugin.getConfig().getBoolean("hologram.only-maintenance-server", true)
                && !plugin.config().maintenanceServer()) {
            return;
        }
        String rawUuid = plugin.getConfig().getString("hologram.entity-uuid", "");
        try {
            displayUuid = rawUuid == null || rawUuid.isBlank()
                    ? null : UUID.fromString(rawUuid);
        } catch (IllegalArgumentException exception) {
            displayUuid = null;
        }
        long interval = Math.max(10L,
                plugin.getConfig().getLong("hologram.update-interval-seconds", 60L));
        updateTask = SchedulerUtil.runAsyncTimer(
                this::refreshAsync, 20L, interval * 20L);
    }

    public void stop() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
    }

    public void remove() {
        stop();
        Location location = configuredLocation();
        if (location != null) {
            SchedulerUtil.runAtRegion(location, () -> {
                TextDisplay display = findDisplay();
                if (display != null) display.remove();
            });
        }
        displayUuid = null;
        plugin.getConfig().set("hologram.entity-uuid", null);
        SchedulerUtil.runAsync(plugin::saveConfig);
    }

    public void setLocation(Location location) {
        plugin.getConfig().set("hologram.enabled", true);
        plugin.getConfig().set("hologram.world",
                location.getWorld() == null ? "world" : location.getWorld().getName());
        plugin.getConfig().set("hologram.x", location.getX());
        plugin.getConfig().set("hologram.y", location.getY());
        plugin.getConfig().set("hologram.z", location.getZ());
        plugin.getConfig().set("hologram.entity-uuid", null);
        SchedulerUtil.runAsync(() -> {
            plugin.saveConfig();
            start();
            refreshAsync();
        });
    }

    public void refreshNow() {
        refreshAsync();
    }

    private void refreshAsync() {
        int topSize = Math.clamp(plugin.getConfig().getInt("hologram.top-size", 3), 1, 10);
        teamService.listTeams(topSize, 0).whenComplete((teams, throwable) -> {
            if (throwable != null) return;
            // 世界与实体均属于服务端在线状态，先回全局线程取位置，再进入目标区域。
            SchedulerUtil.runGlobal(() -> {
                Location location = configuredLocation();
                if (location == null) return;
                SchedulerUtil.runAtRegion(location, () -> {
                    TextDisplay display = ensureDisplay(location);
                    if (display == null) return;
                    display.text(render(teams));
                    display.setBillboard(Display.Billboard.CENTER);
                    display.setAlignment(TextDisplay.TextAlignment.CENTER);
                    display.setDefaultBackground(false);
                    display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                    display.setShadowed(true);
                    float viewRange = Math.max(1.0F,
                            plugin.getConfig().getInt("hologram.view-range", 20));
                    display.setViewRange(viewRange);
                });
            });
        });
    }

    private TextDisplay ensureDisplay(Location location) {
        TextDisplay existing = findDisplay();
        if (existing != null && !existing.isDead()) return existing;
        World world = location.getWorld();
        if (world == null) return null;
        TextDisplay display = world.spawn(location, TextDisplay.class, entity -> {
            entity.setPersistent(true);
            entity.setInvulnerable(true);
            entity.setGravity(false);
            entity.getPersistentDataContainer().set(
                    markerKey, PersistentDataType.BYTE, (byte) 1);
        });
        displayUuid = display.getUniqueId();
        plugin.getConfig().set("hologram.entity-uuid", displayUuid.toString());
        SchedulerUtil.runAsync(plugin::saveConfig);
        return display;
    }

    private TextDisplay findDisplay() {
        if (displayUuid == null) return null;
        var entity = Bukkit.getEntity(displayUuid);
        return entity instanceof TextDisplay display
                && display.getPersistentDataContainer().has(
                markerKey, PersistentDataType.BYTE)
                ? display : null;
    }

    private Location configuredLocation() {
        String worldName = plugin.getConfig().getString("hologram.world", "world");
        World world = Bukkit.getWorld(worldName == null ? "world" : worldName);
        if (world == null) return null;
        return new Location(
                world,
                plugin.getConfig().getDouble("hologram.x", 0.5D),
                plugin.getConfig().getDouble("hologram.y", 66.0D),
                plugin.getConfig().getDouble("hologram.z", 0.5D));
    }

    private Component render(List<TeamRecord> teams) {
        StringBuilder text = new StringBuilder(
                "<gradient:#8DEBFF:#B9A7FF><bold>云朵小队 · 团队榜</bold></gradient>");
        if (teams.isEmpty()) {
            text.append("\n<gray>暂无团队</gray>");
        } else {
            int rank = 1;
            for (TeamRecord team : teams) {
                text.append("\n")
                        .append("<yellow>#").append(rank++).append("</yellow> ")
                        .append("<white>").append(MINI_MESSAGE.escapeTags(team.name()))
                        .append("</white> <gray>Lv.</gray><aqua>")
                        .append(team.level()).append("</aqua>")
                        .append(" <dark_gray>|</dark_gray> <gray>成员</gray> <white>")
                        .append(team.memberCount()).append("/").append(team.memberLimit())
                        .append("</white>");
            }
        }
        return MINI_MESSAGE.deserialize(text.toString());
    }
}
