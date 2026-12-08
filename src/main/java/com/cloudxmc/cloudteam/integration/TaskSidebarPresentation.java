package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.config.MessageService;
import com.cloudxmc.cloudteam.model.ProfessionTaskDefinition;
import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** 纯数据排版：不读取玩家/世界，不调度、不缓存 Bukkit 对象。 */
public final class TaskSidebarPresentation {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private TaskSidebarPresentation() { }

    public static Map<String, String> values(TeamTaskRecord task, ProfessionTaskDefinition definition,
                                             long now, MessageService messages) {
        return values(task, definition, now, messages::plain);
    }

    public static Map<String, String> values(TeamTaskRecord task, ProfessionTaskDefinition definition,
            long now, java.util.function.BiFunction<String, Map<String, String>, String> text) {
        long seconds = Math.max(0L, (task.deadlineAt() - now + 999L) / 1000L);
        String time = String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
        String tone = seconds <= 60 ? "time-urgent" : seconds <= 300 ? "time-warning" : "time-normal";
        int cells = Math.clamp((int) Math.floor(task.progressPercent() * 12 / 100.0), 0, 12);
        String filled = text.apply("team-task.sidebar.bar-filled", Map.of());
        String empty = text.apply("team-task.sidebar.bar-empty", Map.of());
        return Map.ofEntries(
                Map.entry("task", definition.name()),
                Map.entry("profession", task.type().profession() == null
                        ? text.apply("team-task.sidebar.legacy-profession", Map.of())
                        : task.type().profession().displayName()),
                Map.entry("tier", definition.tierName()),
                Map.entry("target", definition.description(task.target())),
                Map.entry("progress", String.valueOf(task.progress())),
                Map.entry("goal", String.valueOf(task.target())),
                Map.entry("percent", String.valueOf(task.progressPercent())),
                Map.entry("unit", definition.unit()),
                Map.entry("bar", filled.repeat(cells) + empty.repeat(12 - cells)),
                Map.entry("remaining", text.apply("team-task.sidebar." + tone, Map.of("time", time))),
                Map.entry("started", TIME.format(Instant.ofEpochMilli(task.acceptedAt()))),
                Map.entry("deadline", TIME.format(Instant.ofEpochMilli(task.deadlineAt()))));
    }
}
