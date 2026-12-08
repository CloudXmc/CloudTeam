package com.cloudxmc.cloudteam.gui;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 只保存已登记菜单的字符串快照，不持有玩家或背包引用。 */
public final class MenuNavigation {

    private static final Map<String, String> PARENTS = Map.ofEntries(
            Map.entry("main", ""),
            Map.entry("team-main", "main"),
            Map.entry("team-view", "main"),
            Map.entry("invitations", "main"),
            Map.entry("help", "main"),
            Map.entry("create", "profession-select"),
            Map.entry("profession-select", "main"),
            Map.entry("profession-confirm", "profession-select"),
            Map.entry("team-details", "team-main"),
            Map.entry("team-checkin", "team-main"),
            Map.entry("team-task-hub", "team-main"),
            Map.entry("team-tasks", "team-task-hub"),
            Map.entry("team-competition", "team-task-hub"),
            Map.entry("management", "team-main"),
            Map.entry("team-level", "team-details"),
            Map.entry("professions", "team-details"),
            Map.entry("profession-detail", "professions"),
            Map.entry("members", "team-details"),
            Map.entry("member-manage", "members"),
            Map.entry("team-tier", "management"),
            Map.entry("invite-player", "management"),
            Map.entry("applications", "management"),
            Map.entry("notice", "management"),
            Map.entry("logs", "management"),
            Map.entry("settings", "management"),
            Map.entry("logo", "management"),
            Map.entry("confirm", "team-main"));

    // 菜单键限于 PARENTS 登记范围；页面参数使用不可变拷贝，随 PlayerMenuState 退出清理。
    private final Map<String, View> views = new ConcurrentHashMap<>();

    public void remember(String page, String parent, Map<String, String> extra) {
        if (!PARENTS.containsKey(page)) return;
        if ("main".equals(page)) views.clear();
        String resolvedParent = parent == null ? defaultParent(page) : parent;
        if (page.equals(resolvedParent)) resolvedParent = defaultParent(page);
        views.put(page, new View(page, resolvedParent, Map.copyOf(extra)));
    }

    public View back(String page, String parent) {
        View current = views.get(page);
        String target = "team-main".equals(page) ? "main"
                : current != null ? current.parent()
                : parent == null ? defaultParent(page) : parent;
        if (target == null || !PARENTS.containsKey(target)) return null;
        return views.getOrDefault(target,
                new View(target, defaultParent(target), Map.of()));
    }

    private static String defaultParent(String page) {
        String parent = PARENTS.get(page);
        return parent == null || parent.isBlank() ? null : parent;
    }

    public record View(String page, String parent, Map<String, String> extra) {
    }
}
