package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.config.MenuProgressSettings;

/** 仅根据快照生成 MiniMessage 文本，不访问玩家、背包、调度器或数据库。 */
public final class MenuProgressBar {
    private final MenuProgressSettings settings;

    public MenuProgressBar(MenuProgressSettings settings) {
        this.settings = settings;
    }

    public String render(int percent) {
        int clamped = Math.clamp(percent, 0, 100);
        int filled = clamped * settings.segments() / 100;
        // 两个区段各自携带颜色，外层样式不会将未完成区染成完成色。
        return settings.completedFormat().replace("{bar}", settings.symbol().repeat(filled))
                + settings.remainingFormat().replace("{bar}",
                        settings.symbol().repeat(settings.segments() - filled));
    }

    public static int percent(long current, long required, boolean maxLevel) {
        if (maxLevel) return 100;
        if (required <= 0L || current <= 0L) return 0;
        if (current >= required) return 100;
        // 不用四舍五入；极大long经double转换也不能将未完成显示为100%。
        return Math.min(99, (int) (current * 100.0D / required));
    }
}
