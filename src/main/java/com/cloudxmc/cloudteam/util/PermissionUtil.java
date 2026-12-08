package com.cloudxmc.cloudteam.util;

import org.bukkit.command.CommandSender;

/** 权限节点统一入口；玩家权限读写必须在对应玩家的 Entity 上下文中调用。 */
public final class PermissionUtil {
    public static final String USE = "cloudteam.use";
    public static final String ADMIN = "cloudteam.admin";

    private PermissionUtil() { }

    public static boolean canUse(CommandSender sender) {
        return sender.hasPermission(USE) || isAdmin(sender);
    }

    public static boolean isAdmin(CommandSender sender) {
        return sender.hasPermission(ADMIN);
    }
}
