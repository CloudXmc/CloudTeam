package com.cloudxmc.cloudteam.service;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AntiFarmService {

    private static final long PLACED_EXPIRY_MS = 60L * 60L * 1000L;
    private static final int CLEANUP_THRESHOLD = 100_000;

    private final ConcurrentHashMap<BlockKey, PlacedBlock> placedBlocks =
            new ConcurrentHashMap<>();

    public void markPlaced(Block block) {
        cleanupIfNeeded();
        placedBlocks.put(
                BlockKey.from(block.getLocation()),
                new PlacedBlock(System.currentTimeMillis()));
    }

    public boolean consumePlayerPlaced(Block block) {
        PlacedBlock placed = placedBlocks.remove(BlockKey.from(block.getLocation()));
        return placed != null
                && System.currentTimeMillis() - placed.placedAt() < PLACED_EXPIRY_MS;
    }

    private void cleanupIfNeeded() {
        if (placedBlocks.size() < CLEANUP_THRESHOLD) return;
        long expiry = System.currentTimeMillis() - PLACED_EXPIRY_MS;
        placedBlocks.entrySet().removeIf(entry -> entry.getValue().placedAt() < expiry);
    }

    private record PlacedBlock(long placedAt) {
    }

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
