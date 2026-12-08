package com.cloudxmc.cloudteam.gui;

import org.bukkit.inventory.Inventory;

/** 兼容热更新前的 Holder 类加载器，不使用标题识别以免误伤其他插件。 */
public final class TeamMenuIdentity {
    private static final String HOLDER_CLASS = "com.cloudxmc.cloudteam.gui.CloudTeamMenuHolder";
    private TeamMenuIdentity() { }
    public static boolean isTeamMenu(Inventory inventory) {
        var holder = inventory.getHolder();
        return holder != null && (holder instanceof CloudTeamMenuHolder
                || HOLDER_CLASS.equals(holder.getClass().getName()));
    }
}
