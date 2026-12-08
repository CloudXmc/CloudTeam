package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.entity.*;
import org.bukkit.util.BlockVector;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** 圈地快照只包含方块及方块实体 NBT；按区块内 16 层分片，每片最多 4096 方块。 */
public final class ArenaStorage {
    static final int MAX_SLICES = 16_384;

    static long sliceCount(ArenaBoundary boundary) {
        long chunksX = (long) Math.floorDiv(boundary.maxX(), 16) - Math.floorDiv(boundary.minX(), 16) + 1;
        long chunksZ = (long) Math.floorDiv(boundary.maxZ(), 16) - Math.floorDiv(boundary.minZ(), 16) + 1;
        long layers = ((long) boundary.maxY() - boundary.minY()) / 16 + 1;
        return chunksX * chunksZ * layers;
    }

    public record Slice(int x, int y, int z, byte[] data) { }
    public record Saved(ArenaDefinition arena, List<Slice> slices) {
        public Saved { slices = List.copyOf(slices); }
    }
    private final Path file;
    public ArenaStorage(Path directory) { file = directory.resolve("arena.bin"); }

    public CompletableFuture<Saved> load() {
        return SchedulerUtil.supplyAsync(() -> {
            if (!Files.exists(file)) return null;
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
                int version = in.readInt();
                if (version < 1 || version > 6) throw new IOException("未知场地快照版本");
                String name = in.readUTF(); UUID world = UUID.fromString(in.readUTF());
                int x = in.readInt(), y = in.readInt(), z = in.readInt();
                int xx = in.readInt(), yy = in.readInt(), zz = in.readInt(); double voidY = in.readDouble();
                int buildMaxY = version >= 3 ? in.readInt() : 128;
                var boundary = version >= 5 ? new ArenaBoundary(in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt())
                        : version == 4 ? new ArenaBoundary(in.readInt(), y, in.readInt(), in.readInt(), yy, in.readInt())
                        : new ArenaBoundary(x, y, z, xx, yy, zz);
                ArenaPoint wait = readPoint(in), spec = readPoint(in);
                var red = new ArrayList<ArenaPoint>(); var blue = new ArrayList<ArenaPoint>();
                int redCount = version >= 6 ? readSpawnCount(in) : version == 1 ? 5 : 10;
                for (int i = 0; i < redCount; i++) red.add(readPoint(in));
                int blueCount = version >= 6 ? readSpawnCount(in) : version == 1 ? 5 : 10;
                for (int i = 0; i < blueCount; i++) blue.add(readPoint(in));
                int count = in.readInt(); if (count < 1 || count > MAX_SLICES) throw new IOException("场地分片数不合法");
                var slices = new ArrayList<Slice>();
                for (int i = 0; i < count; i++) {
                    int sx = in.readInt(), sy = in.readInt(), sz = in.readInt();
                    int length = in.readInt(); if (length < 1 || length > 16777216) throw new IOException("场地分片过大");
                    byte[] bytes = in.readNBytes(length); if (bytes.length != length) throw new EOFException();
                    slices.add(new Slice(sx, sy, sz, bytes));
                }
                return new Saved(new ArenaDefinition(name, world, x, y, z, xx, yy, zz, voidY, buildMaxY, boundary,
                        wait, spec, red, blue), slices);
            } catch (IOException | IllegalArgumentException error) { throw new CompletionException(error); }
        });
    }

    public CompletableFuture<Saved> capture(ArenaDefinition arena, BooleanSupplier active) {
        var slices = new ArrayList<Slice>();
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (int cx = Math.floorDiv(arena.boundary().minX(), 16); cx <= Math.floorDiv(arena.boundary().maxX(), 16); cx++) {
            for (int cz = Math.floorDiv(arena.boundary().minZ(), 16); cz <= Math.floorDiv(arena.boundary().maxZ(), 16); cz++) {
                for (int y = arena.boundary().minY(); y <= arena.boundary().maxY(); y += 16) {
                    int x = Math.max(cx * 16, arena.boundary().minX()), z = Math.max(cz * 16, arena.boundary().minZ());
                    int height = Math.min(16, arena.boundary().maxY() - y + 1), sy = y;
                    int width = Math.min(cx * 16 + 15, arena.boundary().maxX()) - x + 1;
                    int depth = Math.min(cz * 16 + 15, arena.boundary().maxZ()) - z + 1;
                    chain = chain.thenCompose(ignored -> region(arena, x, sy, z, active, () -> {
                        var structure = Bukkit.getStructureManager().createStructure();
                        structure.fill(new Location(Bukkit.getWorld(arena.world()), x, sy, z),
                                new BlockVector(width, height, depth), false);
                        var bytes = new ByteArrayOutputStream();
                        Bukkit.getStructureManager().saveStructure(bytes, structure);
                        slices.add(new Slice(x, sy, z, bytes.toByteArray()));
                    }));
                }
            }
        }
        return chain.thenCompose(ignored -> SchedulerUtil.supplyAsync(() -> {
            if (!active.getAsBoolean()) throw new CancellationException();
            var saved = new Saved(arena, slices); write(saved); return saved;
        }));
    }

    public CompletableFuture<Void> reset(Saved saved, BooleanSupplier active) {
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (Slice slice : saved.slices()) {
            chain = chain.thenCompose(ignored -> region(saved.arena(), slice.x(), slice.y(), slice.z(), active, () -> {
                var location = new Location(Bukkit.getWorld(saved.arena().world()), slice.x(), slice.y(), slice.z());
                for (var entity : location.getChunk().getEntities()) {
                    if (SchedulerUtil.isFolia() && !Bukkit.isOwnedByCurrentRegion(entity)) continue;
                    if (saved.arena().resetContains(entity.getLocation()) && (entity instanceof Item
                            || entity instanceof Projectile || entity instanceof ExperienceOrb
                            || entity instanceof TNTPrimed || entity instanceof FallingBlock)) entity.remove();
                }
                var structure = Bukkit.getStructureManager().loadStructure(new ByteArrayInputStream(slice.data()));
                structure.place(location, false, StructureRotation.NONE, Mirror.NONE, 0, 1.0f, new Random());
            }));
        }
        return chain;
    }

    private CompletableFuture<Void> region(ArenaDefinition arena, int x, int y, int z,
                                           BooleanSupplier active, IoAction action) {
        return SchedulerUtil.supplyGlobal(() -> {
            var world = Bukkit.getWorld(arena.world());
            if (world == null) throw new IllegalStateException("比赛世界尚未加载");
            return world;
        }).thenCompose(world -> {
            var location = new Location(world, x, y, z);
            var result = new CompletableFuture<Void>();
            world.getChunkAtAsync(x >> 4, z >> 4, true).whenComplete((chunk, error) -> {
                if (error != null) { result.completeExceptionally(error); return; }
                SchedulerUtil.runAtRegion(location, () -> {
                    if (!active.getAsBoolean()) { result.completeExceptionally(new CancellationException()); return; }
                    if (SchedulerUtil.isFolia() && !Bukkit.isOwnedByCurrentRegion(location, 1)) {
                        result.completeExceptionally(new IllegalStateException("场地分片及相邻区块不在当前 Region 所有权内")); return;
                    }
                    try { action.run(); result.complete(null); }
                    catch (Exception failure) { result.completeExceptionally(failure); }
                });
            });
            return result.orTimeout(30, TimeUnit.SECONDS);
        });
    }

    private void write(Saved saved) {
        try {
            Files.createDirectories(file.getParent());
            Path pending = Files.createTempFile(file.getParent(), "arena-", ".tmp");
            try {
                try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(pending)))) {
                    var a = saved.arena(); out.writeInt(6); out.writeUTF(a.name()); out.writeUTF(a.world().toString());
                    out.writeInt(a.minX()); out.writeInt(a.minY()); out.writeInt(a.minZ());
                    out.writeInt(a.maxX()); out.writeInt(a.maxY()); out.writeInt(a.maxZ()); out.writeDouble(a.voidY());
                    out.writeInt(a.buildMaxY());
                    out.writeInt(a.boundary().minX()); out.writeInt(a.boundary().minY()); out.writeInt(a.boundary().minZ());
                    out.writeInt(a.boundary().maxX()); out.writeInt(a.boundary().maxY()); out.writeInt(a.boundary().maxZ());
                    writePoint(out, a.waiting()); writePoint(out, a.spectator());
                    out.writeInt(a.red().size()); for (var p : a.red()) writePoint(out, p);
                    out.writeInt(a.blue().size()); for (var p : a.blue()) writePoint(out, p);
                    out.writeInt(saved.slices().size());
                    for (var slice : saved.slices()) {
                        out.writeInt(slice.x()); out.writeInt(slice.y()); out.writeInt(slice.z());
                        out.writeInt(slice.data().length); out.write(slice.data());
                    }
                }
                Files.move(pending, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(pending); }
        } catch (IOException error) { throw new CompletionException(error); }
    }
    private static int readSpawnCount(DataInput in) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > 10) throw new IOException("出生点数量不合法");
        return count;
    }
    public static void writePoint(DataOutput out, ArenaPoint p) throws IOException {
        out.writeUTF(p.world().toString()); out.writeDouble(p.x()); out.writeDouble(p.y()); out.writeDouble(p.z());
        out.writeFloat(p.yaw()); out.writeFloat(p.pitch());
    }
    public static ArenaPoint readPoint(DataInput in) throws IOException {
        return new ArenaPoint(UUID.fromString(in.readUTF()), in.readDouble(), in.readDouble(), in.readDouble(),
                in.readFloat(), in.readFloat());
    }
    @FunctionalInterface private interface IoAction { void run() throws Exception; }
}
