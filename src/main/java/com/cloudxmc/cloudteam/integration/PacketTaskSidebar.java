package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.score.ScoreFormat;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDisplayScoreboard;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerScoreboardObjective;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateScore;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 仅发送玩家私有侧栏数据包，不调用 Folia 已禁用的 Bukkit Scoreboard API。 */
public final class PacketTaskSidebar implements TaskSidebar {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private final CloudTeamPlugin plugin;
    private final String objectiveName = "ct_" + UUID.randomUUID().toString().substring(0, 8);
    private final Map<UUID, List<Component>> visible = new ConcurrentHashMap<>();
    private final Map<UUID, String> previous = new ConcurrentHashMap<>();
    private final Map<UUID, String> displayed = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> tracked = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    private final PacketListenerAbstract listener = new PacketListenerAbstract() {
        @Override
        public void onPacketSend(PacketSendEvent event) {
            if (closed || event.getUser() == null
                    || event.getPacketType() != PacketType.Play.Server.DISPLAY_SCOREBOARD) return;
            var packet = new WrapperPlayServerDisplayScoreboard(event);
            UUID uuid = event.getUser().getUUID();
            if (uuid == null || !tracked.contains(uuid) || packet.getPosition() != 1) return;
            String name = packet.getScoreName();
            displayed.put(uuid, name);
            if (!name.startsWith("ct_")) previous.put(uuid, name);
        }
    };

    public PacketTaskSidebar(CloudTeamPlugin plugin) {
        this.plugin = plugin;
        PacketEvents.getAPI().getEventManager().registerListener(listener);
    }

    public boolean available() { return !closed && PacketEvents.getAPI().isInitialized(); }

    public void track(UUID uuid) { if (!closed) tracked.add(uuid); }

    public void show(Player player, TeamTaskRecord task) {
        if (!available() || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        Map<String, String> values = Map.of(
                "task", task.type().displayName(), "target", task.type().description(),
                "progress", String.valueOf(task.progress()), "goal", String.valueOf(task.target()),
                "percent", String.valueOf(task.progressPercent()),
                "bar", progressBar(task.progressPercent()),
                "remaining", remaining(task.deadlineAt() - System.currentTimeMillis()),
                "started", TIME.format(Instant.ofEpochMilli(task.acceptedAt())),
                "deadline", TIME.format(Instant.ofEpochMilli(task.deadlineAt())));
        List<Component> lines = List.of("rule", "task", "target", "progress", "bar",
                        "remaining", "started", "deadline", "quit-rule")
                .stream().map(key -> plugin.messages().componentWithoutPrefix(
                        "team-task.sidebar." + key, values)).toList();
        List<Component> old = visible.put(uuid, lines);
        var manager = PacketEvents.getAPI().getPlayerManager();
        if (old == null) {
            manager.sendPacket(player, new WrapperPlayServerScoreboardObjective(
                    objectiveName, WrapperPlayServerScoreboardObjective.ObjectiveMode.CREATE,
                    plugin.messages().componentWithoutPrefix("team-task.sidebar.title", Map.of()),
                    WrapperPlayServerScoreboardObjective.RenderType.INTEGER, ScoreFormat.blankScore()));
        }
        // 固定行 ID，只更新变化的内容，倒计时刷新不重建整个计分板。
        for (int index = 0; index < lines.size(); index++) {
            if (old != null && old.get(index).equals(lines.get(index))) continue;
            manager.sendPacket(player, new WrapperPlayServerUpdateScore(
                    objectiveName + index,
                    WrapperPlayServerUpdateScore.Action.CREATE_OR_UPDATE_ITEM,
                    objectiveName, lines.size() - index, lines.get(index), ScoreFormat.blankScore()));
        }
        if (!objectiveName.equals(displayed.get(uuid))) {
            manager.sendPacket(player, new WrapperPlayServerDisplayScoreboard(1, objectiveName));
        }
    }

    public void clear(Player player) {
        UUID uuid = player.getUniqueId();
        if (visible.remove(uuid) == null) return;
        removePackets(player, previous.getOrDefault(uuid, ""), displayed.get(uuid));
    }

    private void removePackets(Player player, String restore, String current) {
        if (!player.isOnline()) return;
        var manager = PacketEvents.getAPI().getPlayerManager();
        if (objectiveName.equals(current)) {
            manager.sendPacket(player, new WrapperPlayServerDisplayScoreboard(1, restore));
        }
        manager.sendPacket(player, new WrapperPlayServerScoreboardObjective(
                objectiveName, WrapperPlayServerScoreboardObjective.ObjectiveMode.REMOVE,
                Component.empty(), WrapperPlayServerScoreboardObjective.RenderType.INTEGER));
    }

    public void forget(UUID uuid) {
        tracked.remove(uuid);
        visible.remove(uuid);
        previous.remove(uuid);
        displayed.remove(uuid);
    }

    public void close() {
        if (closed) return;
        closed = true;
        PacketEvents.getAPI().getEventManager().unregisterListener(listener);
        for (UUID uuid : visible.keySet()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && plugin.isEnabled()) {
                // 重载后的新任务可能已经接管显示槽；只删除旧 objective，不回写旧槽快照。
                SchedulerUtil.runAtEntity(player, () -> removePackets(player, "", ""));
            }
        }
        visible.clear();
        previous.clear();
        displayed.clear();
        tracked.clear();
    }

    private static String remaining(long millis) {
        long seconds = Math.max(0L, (millis + 999L) / 1000L);
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    private static String progressBar(int percent) {
        int count = Math.clamp(Math.round(percent / 10F), 0, 10);
        return "<green>" + "▰".repeat(count) + "</green><dark_gray>"
                + "▱".repeat(10 - count) + "</dark_gray>";
    }
}
