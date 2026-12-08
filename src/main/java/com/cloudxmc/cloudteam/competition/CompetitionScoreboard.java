package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.integration.PacketTaskSidebar;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** 仅在大圈内显示；位置在每位玩家 Entity 上下文判断，不使用 Folia 禁用的 Scoreboard API。 */
public final class CompetitionScoreboard {
    private final CloudTeamPlugin plugin;
    private final PacketTaskSidebar display;
    private final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    private volatile Object ticket = new Object();
    public CompetitionScoreboard(CloudTeamPlugin plugin) {
        this.plugin = plugin;
        PacketTaskSidebar found = null;
        if (Bukkit.getPluginManager().isPluginEnabled("packetevents")) try { found = new PacketTaskSidebar(plugin); }
        catch (LinkageError | RuntimeException error) { plugin.getLogger().warning("比赛计分板加载失败：" + error.getMessage()); }
        display = found;
    }
    public boolean available() { return !closed && display != null && display.available(); }
    public boolean visible(UUID id) { return viewers.contains(id); }
    public void update(ArenaDefinition arena, Map<String, String> values) {
        update(arena, values, Map.of());
    }
    public void update(ArenaDefinition arena, Map<String, String> values, Map<UUID, CompetitionService.Entrant> entrants) {
        if (!available()) return;
        Object expected = ticket;
        var title = plugin.messages().componentWithoutPrefix("bedwars.sidebar.title", values);
        var messages = plugin.messages();
        var templates = messages.list("bedwars.sidebar.lines").stream().limit(15).map(line -> {
            for (var entry : values.entrySet()) line = line.replace("{" + entry.getKey() + "}", entry.getValue());
            return line;
        }).toList();
        var board = new HashMap<Integer, List<net.kyori.adventure.text.Component>>();
        for (int side = -1; side < BedWarsSide.values().length; side++) {
            String label = side < 0 ? messages.plain("bedwars.sidebar.no-side", Map.of())
                    : messages.plain("bedwars.sides." + BedWarsSide.values()[side].id(), Map.of());
            var lines = new ArrayList<net.kyori.adventure.text.Component>();
            for (String template : templates) {
                String line = template.replace("{viewer_side}", label);
                if (side >= 0) {
                    var teamLine = values.get("side" + side);
                    if (teamLine != null) line = line.replace("{side" + side + "}", "<yellow>➤ </yellow>" + teamLine);
                }
                lines.add(messages.miniMessage().deserialize(line));
            }
            board.put(side, List.copyOf(lines));
        }
        var boards = Map.copyOf(board);
        for (Player player : Bukkit.getOnlinePlayers()) SchedulerUtil.runAtEntity(player, () -> {
            if (closed || ticket != expected || !player.isOnline()) return;
            UUID id = player.getUniqueId();
            if (arena != null && arena.contains(player.getLocation())) {
                var entrant = entrants.get(id);
                viewers.add(id); display.track(id); display.showLines(player, title, boards.get(entrant == null ? -1 : entrant.side()));
            } else hide(player);
        });
    }
    public void hide(Player player) {
        viewers.remove(player.getUniqueId());
        if (display != null) { display.clear(player); display.forget(player.getUniqueId()); }
    }
    public void clear() {
        ticket = new Object();
        Object expected = ticket;
        for (Player player : Bukkit.getOnlinePlayers()) SchedulerUtil.runAtEntity(player, () -> {
            if (!closed && ticket == expected) hide(player);
        });
    }
    public void close() {
        closed = true; ticket = new Object();
        if (display != null) display.close(); viewers.clear();
    }
}
