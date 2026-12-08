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
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerResetScore;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 仅发送玩家私有侧栏数据包，不调用 Folia 已禁用的 Bukkit Scoreboard API。 */
public final class PacketTaskSidebar implements TaskSidebar {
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

    public synchronized void show(Player player, TeamTaskRecord task) {
        if (!available() || !player.isOnline()) return;
        var competition = plugin.competitionService();
        if (competition != null && competition.scoreboard().visible(player.getUniqueId())) return;
        Map<String, String> values = TaskSidebarPresentation.values(task,
                plugin.professionTasks().definition(task.type()), System.currentTimeMillis(), plugin.messages());
        List<Component> lines = TaskSidebarPresentation.lineKeys(plugin.messages().list("team-task.sidebar.lines"))
                .stream().map(key -> plugin.messages().componentWithoutPrefix(
                        "team-task.sidebar." + key, values)).toList();
        showLines(player, plugin.messages().componentWithoutPrefix("team-task.sidebar.title", Map.of()), lines);
    }

    /** 通用私有侧栏入口；调用者必须在玩家 Entity 上下文，最多显示 15 行。 */
    public synchronized void showLines(Player player, Component title, List<Component> content) {
        if (!available() || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        List<Component> lines = List.copyOf(content.subList(0, Math.min(15, content.size())));
        List<Component> old = visible.put(uuid, lines);
        var manager = PacketEvents.getAPI().getPlayerManager();
        if (old == null) {
            manager.sendPacket(player, new WrapperPlayServerScoreboardObjective(
                    objectiveName, WrapperPlayServerScoreboardObjective.ObjectiveMode.CREATE,
                    title,
                    WrapperPlayServerScoreboardObjective.RenderType.INTEGER, ScoreFormat.blankScore()));
        }
        // 配置缩短时只移除已不存在的行；保留固定行 ID 和原有 objective，避免残留与整板重建。
        if (old != null) for (int index = lines.size(); index < old.size(); index++) {
            manager.sendPacket(player, new WrapperPlayServerResetScore(objectiveName + index, objectiveName));
        }
        // 固定行 ID，只更新变化的内容，倒计时刷新不重建整个计分板。
        for (int index = 0; index < lines.size(); index++) {
            if (old != null && old.size() == lines.size() && old.get(index).equals(lines.get(index))) continue;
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

    public synchronized void close() {
        if (closed) return;
        closed = true;
        PacketEvents.getAPI().getEventManager().unregisterListener(listener);
        var protocol = PacketEvents.getAPI().getProtocolManager();
        for (UUID uuid : visible.keySet()) {
            Object channel = protocol.getChannel(uuid);
            if (channel != null) {
                // 只操作网络 Channel，不读写 Bukkit Player；禁用期间也能移除旧 objective。
                // 不回写显示槽，避免覆盖其他插件刚显示的计分板。
                protocol.sendPacket(channel, new WrapperPlayServerScoreboardObjective(
                        objectiveName, WrapperPlayServerScoreboardObjective.ObjectiveMode.REMOVE,
                        Component.empty(), WrapperPlayServerScoreboardObjective.RenderType.INTEGER));
            }
        }
        visible.clear();
        previous.clear();
        displayed.clear();
        tracked.clear();
    }

}
