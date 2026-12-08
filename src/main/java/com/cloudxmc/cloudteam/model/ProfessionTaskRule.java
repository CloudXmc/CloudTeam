package com.cloudxmc.cloudteam.model;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** 纯数据筛选规则；空集合表示不限，distinct 用于任务内群系去重。 */
public record ProfessionTaskRule(Set<String> sources, Set<String> keys,
                                 int minimumLevel, String environment, boolean distinct) {
    public ProfessionTaskRule {
        sources = normalized(sources);
        keys = normalized(keys);
        environment = normalize(environment);
    }
    public static ProfessionTaskRule any() {
        return new ProfessionTaskRule(Set.of(), Set.of(), 0, "", false);
    }
    public boolean matches(ProfessionActivity activity) {
        return activity != null
                && (sources.isEmpty() || sources.contains(normalize(activity.source())))
                && (keys.isEmpty() || keys.contains(normalize(activity.key())))
                && activity.level() >= minimumLevel
                && (environment.isEmpty() || environment.equals(normalize(activity.environment())))
                && (!distinct || activity.key() != null && !activity.key().isBlank());
    }
    private static Set<String> normalized(Set<String> values) {
        return values.stream().map(ProfessionTaskRule::normalize).collect(Collectors.toUnmodifiableSet());
    }
    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
