package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** 仅在拥有整段短射线的上下文中读取准星方块；不加载或访问其他 Region。 */
public final class ArenaBlockSelection {
    private ArenaBlockSelection() { }

    public static ArenaPoint target(Player player) {
        var eye = player.getEyeLocation();
        var end = eye.clone().add(eye.getDirection().multiply(6));
        if (SchedulerUtil.isFolia()) {
            // 方块碰撞查询在端点边缘有浮点扩展，额外检查一格，随后才执行原生射线。
            int minX = Math.floorDiv((int) Math.floor(Math.min(eye.getX(), end.getX())) - 1, 16);
            int maxX = Math.floorDiv((int) Math.floor(Math.max(eye.getX(), end.getX())) + 1, 16);
            int minZ = Math.floorDiv((int) Math.floor(Math.min(eye.getZ(), end.getZ())) - 1, 16);
            int maxZ = Math.floorDiv((int) Math.floor(Math.max(eye.getZ(), end.getZ())) + 1, 16);
            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
                if (!Bukkit.isOwnedByCurrentRegion(eye.getWorld(), x, z)) return null;
        }
        var block = player.getTargetBlockExact(6);
        return block == null ? null : ArenaPoint.of(block.getLocation());
    }
}
