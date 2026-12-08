package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.HologramSettings;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicBoolean;

/** 全息榜：异步只查询不可变数据，所有实体操作回到配置坐标所属 Region。 */
public final class TeamHologramService {
    private final CloudTeamPlugin plugin;
    private final TeamService teamService;
    private final NamespacedKey markerKey;
    private final AtomicLong revision = new AtomicLong();
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private volatile boolean running;
    private volatile UUID displayUuid;
    private SchedulerUtil.Cancelable updateTask;

    public TeamHologramService(CloudTeamPlugin plugin, TeamService teamService) {
        this.plugin = plugin; this.teamService = teamService;
        markerKey = new NamespacedKey(plugin, "team_leaderboard");
    }
    public void start() {
        stop();
        var settings = plugin.config().hologram();
        displayUuid = settings.entityId();
        if (!settings.enabled() || settings.onlyMaintenance() && !plugin.config().maintenanceServer()) return;
        running = true;
        updateTask = SchedulerUtil.runAsyncTimer(this::refreshAsync, 20L, settings.intervalSeconds() * 20L);
    }
    public void stop() {
        running = false; revision.incrementAndGet();
        if (updateTask != null) { updateTask.cancel(); updateTask = null; }
    }
    public void remove() {
        var previous = plugin.config().hologram(); UUID previousId = displayUuid;
        stop(); removeDisplay(previous, previousId); displayUuid = null;
        plugin.config().updateHologram(Map.of("enabled", false, "entity-uuid", ""));
    }
    public void setLocation(Location location) {
        var previous = plugin.config().hologram(); UUID previousId = displayUuid;
        stop(); removeDisplay(previous, previousId);
        plugin.config().updateHologram(Map.of("enabled", true, "world", location.getWorld().getName(),
                "x", location.getX(), "y", location.getY(), "z", location.getZ(), "entity-uuid", ""));
        start(); refreshAsync();
    }
    public void refreshNow() { refreshAsync(); }
    private boolean active(long ticket) { return running && plugin.isEnabled() && revision.get() == ticket; }
    private void refreshAsync() {
        long ticket = revision.get();
        if (!active(ticket) || !refreshing.compareAndSet(false, true)) return;
        HologramSettings settings = plugin.config().hologram();
        teamService.listTeams(settings.topSize(), 0).whenComplete((teams, error) -> {
            if (error != null || !active(ticket)) { refreshing.set(false); return; }
            SchedulerUtil.runGlobal(() -> {
                if (!active(ticket)) { refreshing.set(false); return; }
                Location location = configuredLocation(settings);
                if (location == null) { refreshing.set(false); return; }
                SchedulerUtil.runAtRegion(location, () -> {
                    try {
                        if (!active(ticket)) return;
                        TextDisplay display = ensureDisplay(location);
                        if (display == null) return;
                        display.text(render(teams));
                        display.setBillboard(Display.Billboard.CENTER);
                        display.setAlignment(TextDisplay.TextAlignment.CENTER);
                        display.setDefaultBackground(false);
                        display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                        display.setShadowed(true);
                        // 1.21.11 Display.viewRange 是 64 方块的倍率，而配置单位为方块。
                        display.setViewRange(settings.viewRange() / 64.0F);
                    } finally { refreshing.set(false); }
                });
            });
        });
    }
    private TextDisplay ensureDisplay(Location location) {
        TextDisplay existing = findDisplay(displayUuid);
        if (existing != null && !existing.isDead()) return existing;
        var display = location.getWorld().spawn(location, TextDisplay.class, entity -> {
            entity.setPersistent(true); entity.setInvulnerable(true); entity.setGravity(false);
            entity.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
        });
        displayUuid = display.getUniqueId();
        plugin.config().updateHologram(Map.of("entity-uuid", displayUuid.toString()));
        return display;
    }
    private void removeDisplay(HologramSettings settings, UUID id) {
        SchedulerUtil.runGlobal(() -> {
            var location = configuredLocation(settings);
            if (location != null) SchedulerUtil.runAtRegion(location, () -> {
                TextDisplay display = findDisplay(id); if (display != null) display.remove();
            });
        });
    }
    private TextDisplay findDisplay(UUID id) {
        if (id == null) return null;
        var entity = Bukkit.getEntity(id);
        if (entity == null || SchedulerUtil.isFolia() && !Bukkit.isOwnedByCurrentRegion(entity)) return null;
        return entity instanceof TextDisplay display && display.getPersistentDataContainer()
                .has(markerKey, PersistentDataType.BYTE) ? display : null;
    }
    private Location configuredLocation(HologramSettings settings) {
        var world = Bukkit.getWorld(settings.world());
        return world == null ? null : new Location(world, settings.x(), settings.y(), settings.z());
    }
    private Component render(List<TeamRecord> teams) {
        StringBuilder text = new StringBuilder(plugin.messages().plain("hologram.title", Map.of()));
        if (teams.isEmpty()) text.append('\n').append(plugin.messages().plain("hologram.empty", Map.of()));
        int rank = 1;
        for (var team : teams) text.append('\n').append(plugin.messages().plain("hologram.entry", Map.of(
                "rank", String.valueOf(rank++), "team", MiniMessage.miniMessage().escapeTags(team.name()),
                "level", String.valueOf(team.level()), "members", String.valueOf(team.memberCount()),
                "capacity", String.valueOf(team.memberLimit()))));
        return plugin.messages().miniMessage().deserialize(text.toString());
    }
}
