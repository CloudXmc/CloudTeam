package com.cloudxmc.cloudteam.model;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Set;

/** 北京时间当天已完成档位；与职业及团队身份无关，不因离队而清除。 */
public record TaskDailyStatus(Set<Integer> completedTiers, long dayStart, long nextReset) {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    public TaskDailyStatus { completedTiers = Set.copyOf(completedTiers); }
    public boolean completed(TeamTaskType type) { return completedTiers.contains(type.tier()); }
    public static TaskDailyStatus window(long now) {
        var date = Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate();
        return new TaskDailyStatus(Set.of(), date.atStartOfDay(ZONE).toInstant().toEpochMilli(),
                date.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli());
    }
}
