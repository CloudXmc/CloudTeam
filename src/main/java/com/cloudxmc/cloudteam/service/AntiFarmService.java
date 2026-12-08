package com.cloudxmc.cloudteam.service;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.UUID;

public final class AntiFarmService {

    private static final long PLACED_EXPIRY_MS = 60L * 60L * 1000L;
    private static final int MAX_TRACKED_BLOCKS = 100_000;

    private final PlacedBlockTracker<BlockKey> placedBlocks =
            new PlacedBlockTracker<>(MAX_TRACKED_BLOCKS, PLACED_EXPIRY_MS);

    public void markPlaced(Block block) {
        placedBlocks.mark(BlockKey.from(block.getLocation()), System.currentTimeMillis());
    }

    public boolean consumePlayerPlaced(Block block) {
        return placedBlocks.consume(BlockKey.from(block.getLocation()), System.currentTimeMillis());
    }

    public void clear() { placedBlocks.clear(); }

    private record BlockKey(UUID worldId, int x, int y, int z) {
        private static BlockKey from(Location location) {
            World world = location.getWorld();
            return new BlockKey(
                    world == null ? new UUID(0L, 0L) : world.getUID(),
                    location.getBlockX(),
                    location.getBlockY(),
                    location.getBlockZ());
        }
    }
}
