package com.cloudxmc.cloudteam.model;

/** 不可变委托定义；已接受任务的数量与截止时间以数据库快照为准。 */
public record ProfessionTaskDefinition(TeamTaskType type, String name, String objective,
                                       String unit, String tierName, long target,
                                       long durationSeconds, String material, ProfessionTaskRule rule) {
    public ProfessionTaskDefinition(TeamTaskType type, String name, String objective,
                                    String unit, String tierName, long target,
                                    long durationSeconds, String material) {
        this(type, name, objective, unit, tierName, target, durationSeconds, material,
                ProfessionTaskRule.any());
    }
    public String description(long goal) { return objective.replace("{goal}", String.valueOf(goal)); }
}
