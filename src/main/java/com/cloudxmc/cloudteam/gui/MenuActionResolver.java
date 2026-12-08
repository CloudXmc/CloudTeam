package com.cloudxmc.cloudteam.gui;

import org.bukkit.event.inventory.ClickType;

/** 只解析已有按钮：动态模板必须绑定真实数据，空位不能使用模板默认动作。 */
public final class MenuActionResolver {
    private MenuActionResolver() { }

    public static String resolve(CloudTeamMenuHolder holder, MenuItemDefinition item,
                                 int slot, ClickType click) {
        ClickType category = click.isLeftClick() ? ClickType.LEFT
                : click.isRightClick() ? ClickType.RIGHT : click;
        String bound = holder.boundAction(slot, category);
        if (bound != null) return bound;
        if (DynamicMenuItemRegistry.isTemplate(holder.pageKey(), item.id())) return null;
        return item.action(click);
    }
}
