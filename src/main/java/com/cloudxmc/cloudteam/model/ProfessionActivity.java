package com.cloudxmc.cloudteam.model;

/** 事件所有者上下文捕获的不可变快照，不保存任何 Bukkit 活对象。 */
public record ProfessionActivity(String source, String key, int level, String environment) {
    public static ProfessionActivity of(String source, String key) {
        return new ProfessionActivity(source, key, 0, "");
    }
    public static ProfessionActivity unspecified() { return of("", ""); }
}
