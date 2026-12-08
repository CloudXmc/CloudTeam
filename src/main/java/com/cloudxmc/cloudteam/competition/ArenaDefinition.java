package com.cloudxmc.cloudteam.competition;

import org.bukkit.Location;
import java.util.List;
import java.util.UUID;

/** 一个赛场的封闭长方体及二十二个设置点。 */
public record ArenaDefinition(String name, UUID world, int minX, int minY, int minZ,
                              int maxX, int maxY, int maxZ, double voidY, int buildMaxY, ArenaBoundary boundary,
                              ArenaPoint waiting, ArenaPoint spectator,
                              List<ArenaPoint> red, List<ArenaPoint> blue) {
    public ArenaDefinition { red = List.copyOf(red); blue = List.copyOf(blue); }
    public boolean contains(Location location) {
        return location.getWorld() != null && contains(location.getWorld().getUID(),
                location.getX(), location.getY(), location.getZ());
    }
    /** 大圈水平投影；用于阻止场外玩家从上方或下方进入赛场 XZ 区域。 */
    public boolean containsXZ(Location location) {
        return location != null && location.getWorld() != null
                && containsXZ(location.getWorld().getUID(), location.getX(), location.getZ());
    }
    public boolean containsXZ(UUID worldId, double x, double z) {
        return world.equals(worldId) && x >= minX && x < (double) maxX + 1
                && z >= minZ && z < (double) maxZ + 1;
    }
    public boolean contains(UUID worldId, double x, double y, double z) {
        return world.equals(worldId) && x >= minX && x < (double) maxX + 1
                && y >= minY && y < (double) maxY + 1 && z >= minZ && z < (double) maxZ + 1;
    }
    public long resetVolume() {
        try {
            return Math.multiplyExact(Math.multiplyExact((long) boundary.maxX() - boundary.minX() + 1,
                    (long) boundary.maxY() - boundary.minY() + 1), (long) boundary.maxZ() - boundary.minZ() + 1);
        } catch (ArithmeticException overflow) { return Long.MAX_VALUE; }
    }
    public boolean resetContains(Location location) {
        return location.getWorld() != null && world.equals(location.getWorld().getUID())
                && boundary.contains(location.getX(), location.getZ())
                && location.getY() >= boundary.minY() && location.getY() < (double) boundary.maxY() + 1;
    }
    /** 下落通道延伸到虚空线，选区底面不作为提前淘汰线。 */
    public boolean combatContains(Location location) {
        return location.getWorld() != null && world.equals(location.getWorld().getUID())
                && boundary.contains(location.getX(), location.getZ())
                && location.getY() > voidY && location.getY() < (double) boundary.maxY() + 2;
    }
}
