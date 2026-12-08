package com.cloudxmc.cloudteam.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum TeamTaskType {
    // 保留旧签到任务用于兼容数据库中可能存在的历史记录，新菜单不再提供该任务。
    CHECKIN("checkin", "签到打卡", "完成一次团队签到", 1L, 3600L),
    CHAT("chat", "团队协作", "发送 20 条团队消息", 20L, 7200L),
    PROFESSION("profession", "职业锻炼", "获得 100 点职业经验", 100L, 7200L),
    ONLINE("online", "在线陪伴", "在线累计 10 分钟", 600L, 3600L),

    ARCHITECT_DAILY(ProfessionType.ARCHITECT, 1),
    ARCHITECT_ADVANCED(ProfessionType.ARCHITECT, 2),
    ARCHITECT_CHALLENGE(ProfessionType.ARCHITECT, 3),
    FISHER_DAILY(ProfessionType.FISHER, 1),
    FISHER_ADVANCED(ProfessionType.FISHER, 2),
    FISHER_CHALLENGE(ProfessionType.FISHER, 3),
    MINER_DAILY(ProfessionType.MINER, 1),
    MINER_ADVANCED(ProfessionType.MINER, 2),
    MINER_CHALLENGE(ProfessionType.MINER, 3),
    FARMER_DAILY(ProfessionType.FARMER, 1),
    FARMER_ADVANCED(ProfessionType.FARMER, 2),
    FARMER_CHALLENGE(ProfessionType.FARMER, 3),
    HUNTER_DAILY(ProfessionType.HUNTER, 1),
    HUNTER_ADVANCED(ProfessionType.HUNTER, 2),
    HUNTER_CHALLENGE(ProfessionType.HUNTER, 3),
    CHEF_DAILY(ProfessionType.CHEF, 1),
    CHEF_ADVANCED(ProfessionType.CHEF, 2),
    CHEF_CHALLENGE(ProfessionType.CHEF, 3),
    BLACKSMITH_DAILY(ProfessionType.BLACKSMITH, 1),
    BLACKSMITH_ADVANCED(ProfessionType.BLACKSMITH, 2),
    BLACKSMITH_CHALLENGE(ProfessionType.BLACKSMITH, 3),
    ENCHANTER_DAILY(ProfessionType.ENCHANTER, 1),
    ENCHANTER_ADVANCED(ProfessionType.ENCHANTER, 2),
    ENCHANTER_CHALLENGE(ProfessionType.ENCHANTER, 3),
    MERCHANT_DAILY(ProfessionType.MERCHANT, 1),
    MERCHANT_ADVANCED(ProfessionType.MERCHANT, 2),
    MERCHANT_CHALLENGE(ProfessionType.MERCHANT, 3),
    EXPLORER_DAILY(ProfessionType.EXPLORER, 1),
    EXPLORER_ADVANCED(ProfessionType.EXPLORER, 2),
    EXPLORER_CHALLENGE(ProfessionType.EXPLORER, 3);

    private final String id;
    private final String displayName;
    private final String description;
    private final long target;
    private final long durationSeconds;
    private final ProfessionType profession;
    private final int tier;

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
        this.profession = null;
        this.tier = 0;
    }

    TeamTaskType(ProfessionType profession, int tier) {
        this.id = profession.id() + "_" + tier;
        this.displayName = profession.displayName();
        this.description = profession.progressionMetric();
        // 兼容旧 API；新职业委托由独立配置提供实际目标与时限。
        this.target = 1L;
        this.durationSeconds = 3600L;
        this.profession = profession;
        this.tier = tier;
    }

    public ProfessionType profession() { return profession; }
    public int tier() { return tier; }
    public boolean professional() { return profession != null; }

    public static java.util.List<TeamTaskType> forProfession(ProfessionType profession) {
        if (profession == null) return java.util.List.of();
        return Arrays.stream(values()).filter(type -> type.profession == profession).toList();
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
