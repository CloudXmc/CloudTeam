package com.cloudxmc.cloudteam.competition;

import java.util.ArrayList;
import java.util.List;

/** 纯槽位计算，不持有 Bukkit 活体对象；渲染与点击共用同一份结果。 */
public final class BedWarsMenuLayout {
    private BedWarsMenuLayout() { }

    public static List<Integer> products(int count) {
        if (count < 0 || count > 10) throw new IllegalArgumentException("商品数量须为0～10");
        if (count == 0) return List.of();
        if (count <= 5) return row(count, 18);
        var slots = new ArrayList<Integer>(count);
        slots.addAll(row((count + 1) / 2, 18));
        slots.addAll(row(count / 2, 27));
        return List.copyOf(slots);
    }

    private static List<Integer> row(int count, int start) {
        return switch (count) {
            case 1 -> List.of(start + 4);
            case 2 -> List.of(start + 3, start + 5);
            case 3 -> List.of(start + 2, start + 4, start + 6);
            case 4 -> List.of(start + 1, start + 3, start + 5, start + 7);
            case 5 -> List.of(start + 2, start + 3, start + 4, start + 5, start + 6);
            default -> throw new IllegalArgumentException("单行数量须为1～5");
        };
    }
}
