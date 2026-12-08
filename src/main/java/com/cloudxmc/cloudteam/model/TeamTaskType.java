package com.cloudxmc.cloudteam.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum TeamTaskType {
    // 保留旧签到任务用于兼容数据库中可能存在的历史记录，新菜单不再提供该任务。
    CHECKIN("checkin", "签到打卡", "完成一次团队签到", 1L, 3600L),
    CHAT("chat", "团队协作", "发送 20 条团队消息", 20L, 7200L),
    PROFESSION("profession", "职业锻炼", "获得 100 点职业经验", 100L, 7200L),
    ONLINE("online", "在线陪伴", "在线累计 10 分钟", 600L, 3600L);

    private final String id;
    private final String displayName;
    private final String description;
    private final long target;
    private final long durationSeconds;

    TeamTaskType(
            String id,
            String displayName,
            String description,
            long target,
            long durationSeconds
    ) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.target = target;
        this.durationSeconds = durationSeconds;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public long target() {
        return target;
    }

    public long durationSeconds() {
        return durationSeconds;
    }

    public static Optional<TeamTaskType> byId(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(value -> value.id.equals(normalized)
                        || value.name().equalsIgnoreCase(normalized))
                .findFirst();
    }
}
