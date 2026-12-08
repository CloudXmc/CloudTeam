package com.cloudxmc.cloudteam.gui;

import java.util.Map;
import java.util.Set;

/**
 * 标记由数据库动态数据填充的菜单模板。
 *
 * <p>这些模板只允许由动态渲染器创建，不能在普通物品循环中静态渲染。</p>
 */
public final class DynamicMenuItemRegistry {

    private static final Map<String, Set<String>> TEMPLATES = Map.of(
            "main", Set.of("team-entry"),
            "team-view", Set.of("member-entry", "entry"),
            "members", Set.of("member-entry", "entry"),
            "invitations", Set.of("entry"),
            "applications", Set.of("entry"),
            "invite-player", Set.of("entry"),
            "logs", Set.of("entry"),
            "team-tasks", Set.of("task-1", "task-2", "task-3"));

    private DynamicMenuItemRegistry() {
    }

    public static boolean isTemplate(String pageKey, String itemId) {
        return TEMPLATES.getOrDefault(pageKey, Set.of()).contains(itemId);
    }

    public static boolean shouldRenderStatic(
            String pageKey,
            String itemId,
            int slot,
            Set<Integer> dynamicSlots
    ) {
        if (isTemplate(pageKey, itemId)) return false;
        if (dynamicSlots.contains(slot)) return false;
        return !"empty".equals(itemId) || dynamicSlots.isEmpty();
    }
}
