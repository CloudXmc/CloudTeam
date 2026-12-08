package com.cloudxmc.cloudteam.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum ProfessionType {
    ARCHITECT("architect", "建筑师", "放置有效方块"),
    FISHER("fisher", "钓鱼佬", "成功钓获"),
    MINER("miner", "采矿家", "挖掘自然矿石"),
    FARMER("farmer", "农场主", "收获成熟作物"),
    HUNTER("hunter", "狩猎者", "击杀敌对生物"),
    CHEF("chef", "料理师", "森罗厨房成功出餐或原版烹饪"),
    BLACKSMITH("blacksmith", "锻造师", "制作与修复装备"),
    ENCHANTER("enchanter", "附魔师", "成功附魔"),
    MERCHANT("merchant", "杂货商", "完成村民交易"),
    EXPLORER("explorer", "探险家", "首次发现生物群系");

    private final String id;
    private final String displayName;
    private final String progressionMetric;

    ProfessionType(String id, String displayName, String progressionMetric) {
        this.id = id;
        this.displayName = displayName;
        this.progressionMetric = progressionMetric;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String progressionMetric() {
        return progressionMetric;
    }

    public static Optional<ProfessionType> byId(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> type.id.equals(normalized) || type.displayName.equals(id.trim()))
                .findFirst();
    }
}
