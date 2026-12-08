package com.cloudxmc.cloudteam.competition;

import org.bukkit.Location;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** 本局出生与资源点的净空，只保存方块坐标。 */
final class BedWarsBuildProtection {
    private record Cell(UUID world, int x, int y, int z) { }
    private final Set<Cell> cells;

    private BedWarsBuildProtection(Set<Cell> cells) { this.cells = Set.copyOf(cells); }

    static BedWarsBuildProtection capture(CompetitionService service, BedWarsLayoutStore store) {
        var cells = new HashSet<Cell>();
        var arena = service.arenas().arena();
        for (var side : BedWarsSide.values()) {
            if (service.hasSide(side.ordinal())) add(cells, store.spawn(arena, side.id()), 1, -1, 2);
        }
        var layout = store.layout();
        if (layout != null) for (var generator : layout.generators().values()) {
            var side = BedWarsSide.from(generator.type());
            if (side == null || service.hasSide(side.ordinal())) add(cells, generator.point(), 1, -1, 1);
        }
        return new BedWarsBuildProtection(cells);
    }

    private static void add(Set<Cell> cells, ArenaPoint point, int radius, int bottom, int top) {
        if (point == null) return;
        int x = Location.locToBlock(point.x()), y = Location.locToBlock(point.y()), z = Location.locToBlock(point.z());
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
            for (int dy = bottom; dy <= top; dy++) cells.add(new Cell(point.world(), x + dx, y + dy, z + dz));
        }
    }

    boolean contains(Location target) {
        return cells.contains(new Cell(target.getWorld().getUID(), target.getBlockX(), target.getBlockY(), target.getBlockZ()));
    }
}
