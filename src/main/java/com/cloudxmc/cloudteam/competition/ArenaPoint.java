package com.cloudxmc.cloudteam.competition;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import java.util.UUID;

/** 可跨线程传递的位置快照，不持有 World 实例。 */
public record ArenaPoint(UUID world, double x, double y, double z, float yaw, float pitch) {
    public static ArenaPoint of(Location location) {
        return new ArenaPoint(location.getWorld().getUID(), location.getX(), location.getY(),
                location.getZ(), location.getYaw(), location.getPitch());
    }
    public Location location() {
        var loaded = Bukkit.getWorld(world);
        if (loaded == null) throw new IllegalStateException("比赛世界尚未加载");
        return new Location(loaded, x, y, z, yaw, pitch);
    }
}
