package com.cloudxmc.cloudteam.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * 团队大厅的筛选条件。
 */
public enum TeamBrowseFilter {
    ALL("all", "全部团队"),
    RECRUITING("recruiting", "正在招募"),
    THREE("three", "3 人团队"),
    FOUR("four", "4 人团队"),
    FIVE("five", "5 人团队"),
    SEVEN("seven", "7 人团队"),
    TEN("ten", "10 人团队"),
    FULL("full", "已满员团队");

    private final String id;
    private final String displayName;
    private final int capacity;

    TeamBrowseFilter(String id, String displayName) {
        this(id, displayName, capacityForId(id));
    }

    TeamBrowseFilter(String id, String displayName, int capacity) {
        this.id = id;
        this.displayName = displayName;
        this.capacity = capacity;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public int capacity() {
        return capacity;
    }

    public TeamBrowseFilter next(Collection<Integer> enabledCapacities) {
        List<TeamBrowseFilter> filters = filters(enabledCapacities);
        int index = filters.indexOf(this);
        return filters.get((index + 1) % filters.size());
    }

    public static TeamBrowseFilter byId(String id, Collection<Integer> enabledCapacities) {
        if (id == null || id.isBlank()) return ALL;
        String normalized = id.trim().toLowerCase(java.util.Locale.ROOT);
        return filters(enabledCapacities).stream()
                .filter(value -> value.id.equals(normalized)
                        || value.name().equalsIgnoreCase(normalized))
                .findFirst().orElse(ALL);
    }

    private static List<TeamBrowseFilter> filters(Collection<Integer> enabledCapacities) {
        List<TeamBrowseFilter> result = new ArrayList<>(List.of(ALL, RECRUITING));
        if (enabledCapacities != null) {
            enabledCapacities.stream().distinct().sorted(Comparator.naturalOrder())
                    .map(TeamBrowseFilter::forCapacity).filter(filter -> filter != null)
                    .forEach(result::add);
        }
        result.add(FULL);
        return List.copyOf(result);
    }

    private static TeamBrowseFilter forCapacity(int capacity) {
        for (TeamBrowseFilter filter : values()) {
            if (filter.capacity == capacity) return filter;
        }
        return null;
    }

    private static int capacityForId(String id) {
        return switch (id) {
            case "three" -> 3;
            case "four" -> 4;
            case "five" -> 5;
            case "seven" -> 7;
            case "ten" -> 10;
            default -> 0;
        };
    }
}
