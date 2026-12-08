package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.config.MessageService;
import com.cloudxmc.cloudteam.model.ProfessionTaskDefinition;
import com.cloudxmc.cloudteam.model.TeamTaskRecord;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** 纯数据排版：不读取玩家/世界，不调度、不缓存 Bukkit 对象。 */
public final class TaskSidebarPresentation {
    private static final List<String> DEFAULT_LINES = List.of("spacer-top", "task", "profession", "spacer-progress",
            "progress", "bar", "spacer-time", "remaining", "deadline", "spacer-footer", "quit-rule", "spacer-bottom");
    private static final Set<String> SUPPORTED_LINES = Set.of("rule", "task", "profession", "target",
            "spacer-progress", "progress", "bar", "spacer-time", "remaining", "started", "deadline", "quit-rule",
            "spacer-top", "spacer-footer", "spacer-bottom");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private TaskSidebarPresentation() { }

    /** 只允许已定义行，最多 15 条；避免无效配置制造缺失消息和协议越界。 */
    public static List<String> lineKeys(List<String> configured) {
        List<String> valid = configured.stream().filter(SUPPORTED_LINES::contains).limit(15).toList();
        return valid.isEmpty() ? DEFAULT_LINES : valid;
    }

    public static Map<String, String> values(TeamTaskRecord task, ProfessionTaskDefinition definition,
                                             long now, MessageService messages) {
        return values(task, definition, now, messages::plain);
    }

    public static Map<String, String> values(TeamTaskRecord task, ProfessionTaskDefinition definition,
            long now, java.util.function.BiFunction<String, Map<String, String>, String> text) {
        long seconds = Math.max(0L, (task.deadlineAt() - now + 999L) / 1000L);
        String time = String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
        String tone = seconds <= 60 ? "time-urgent" : seconds <= 300 ? "time-warning" : "time-normal";
        int segments = barSegments(text.apply("team-task.sidebar.bar-segments", Map.of()));
        int cells = Math.clamp(task.progressPercent() * segments / 100, 0, segments);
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
                Map.entry("bar", filled.repeat(cells) + empty.repeat(segments - cells)),
                Map.entry("remaining", text.apply("team-task.sidebar." + tone, Map.of("time", time))),
                Map.entry("started", TIME.format(Instant.ofEpochMilli(task.acceptedAt()))),
                Map.entry("deadline", TIME.format(Instant.ofEpochMilli(task.deadlineAt()))));
    }

    private static int barSegments(String configured) {
        try { return Math.clamp(Integer.parseInt(configured.trim()), 5, 40); }
        catch (NumberFormatException | NullPointerException ignored) { return 10; }
    }
}
