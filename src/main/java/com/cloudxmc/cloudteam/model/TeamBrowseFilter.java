package com.cloudxmc.cloudteam.model;

import java.util.Arrays;

/**
 * 团队大厅的筛选条件。
 */
public enum TeamBrowseFilter {
    ALL("all", "全部团队"),
    RECRUITING("recruiting", "有空位团队"),
    THREE("three", "3 人团队"),
    FOUR("four", "4 人团队"),
    FIVE("five", "5 人团队"),
    FULL("full", "已满员团队");

    private final String id;
    private final String displayName;

    TeamBrowseFilter(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public TeamBrowseFilter next() {
        TeamBrowseFilter[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static TeamBrowseFilter byId(String id) {
        if (id == null || id.isBlank()) return ALL;
        String normalized = id.trim().toLowerCase(java.util.Locale.ROOT);
        return Arrays.stream(values())
                .filter(value -> value.id.equals(normalized)
                        || value.name().equalsIgnoreCase(normalized))
                .findFirst()
                .orElse(ALL);
    }
}
