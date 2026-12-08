package com.cloudxmc.cloudteam.util;

/** 邀请时长的中文单位格式化；无状态，可在不同玩家的 Entity 上下文并发调用。 */
public final class DurationText {
    private DurationText() { }

    /** 至多显示相邻的两级单位，不向上取整；负值视为已经到期。 */
    public static String seconds(long seconds) {
        long value = Math.max(0L, seconds);
        if (value >= 86400L) return units(value / 86400L, "天", value % 86400L / 3600L, "小时");
        if (value >= 3600L) return units(value / 3600L, "小时", value % 3600L / 60L, "分钟");
        if (value >= 60L) return units(value / 60L, "分钟", value % 60L, "秒");
        return value + " 秒";
    }

    private static String units(long major, String majorUnit, long minor, String minorUnit) {
        return major + " " + majorUnit + (minor > 0L ? " " + minor + " " + minorUnit : "");
    }
}
