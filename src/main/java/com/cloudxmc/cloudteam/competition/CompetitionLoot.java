package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CompetitionSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Barrel;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** 只管理不可变物资模板和木桶坐标；文件 IO 与世界背包读写严格分开。 */
public final class CompetitionLoot {
    public record BarrelPoint(UUID world, int x, int y, int z) {
        public Location location() { return new Location(Bukkit.getWorld(world), x, y, z); }
    }
    // Base64 字符串避免共享可变 ItemStack 或 byte[]；只在 Region/Entity 内反序列化。
    public record State(long revision, Set<BarrelPoint> barrels, List<String> fixedItems, List<String> randomItems) {
        public State {
            if (revision < 0 || barrels == null || fixedItems == null || randomItems == null)
                throw new IllegalArgumentException("物资状态无效");
            // LinkedHashSet 在去重的同时保留管理员选择顺序，避免重复坐标造成重复补货。
            barrels = Collections.unmodifiableSet(new LinkedHashSet<>(barrels));
            fixedItems = List.copyOf(fixedItems);
            randomItems = List.copyOf(randomItems);
        }
        /** 兼容旧探针和第三方调用：三参数旧构造器内容视为随机奖励。 */
        public State(long revision, Set<BarrelPoint> barrels, List<String> items) {
            this(revision, barrels, List.of(), items);
        }
        /** 兼容 0.12.29 及以前的读取代码。 */
        public List<String> items() { return randomItems; }
    }
    private final CloudTeamPlugin plugin;
    private final Path file;
    private volatile State state = new State(0, Set.of(), List.of());
    private volatile CompetitionSettings settings;
    private volatile boolean closed;

    public CompetitionLoot(CloudTeamPlugin plugin, CompetitionSettings settings) {
        this.plugin = plugin; this.settings = settings;
        file = plugin.getDataFolder().toPath().resolve("competition/supplies.bin");
    }
    public State state() { return state; }
    public void configure(CompetitionSettings settings) { this.settings = settings; }
    public void close() { closed = true; }
    public CompletableFuture<Void> load() {
        return SchedulerUtil.supplyAsync(() -> {
            if (!Files.exists(file)) return null;
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
                int version = in.readInt();
                if (version < 1 || version > 2) throw new IOException("未知木桶物资版本");
                long revision = in.readLong(); int count = in.readInt();
                if (count < 0 || count > 256) throw new IOException("木桶数量超限");
                Set<BarrelPoint> barrels = new LinkedHashSet<>();
                for (int i = 0; i < count; i++) {
                    var point = new BarrelPoint(UUID.fromString(in.readUTF()), in.readInt(), in.readInt(), in.readInt());
                    if (!barrels.add(point)) plugin.getLogger().warning("物资文件包含重复木桶坐标，已自动去重：" + point);
                }
                List<String> fixed = new ArrayList<>();
                List<String> random = new ArrayList<>();
                if (version >= 2) readItems(in, fixed, 9, "固定");
                readItems(in, random, 21, "随机");
                if (!closed) state = new State(revision, barrels, fixed, random);
                return null;
            } catch (IOException | IllegalArgumentException error) { throw new CompletionException(error); }
        });
    }
    /** 调用者必须持有 ArenaManager 的编辑占用；只有落盘成功后发布新状态。 */
    public CompletableFuture<Void> save(State updated) {
        return SchedulerUtil.supplyAsync(() -> {
            if (closed || updated.revision() != state.revision() + 1) throw new IllegalStateException("物资已被其他管理员更新");
            validate(updated);
            try {
                Files.createDirectories(file.getParent()); Path pending = Files.createTempFile(file.getParent(), "supplies-", ".tmp");
                try {
                    try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(pending)))) {
                        out.writeInt(2); out.writeLong(updated.revision()); out.writeInt(updated.barrels().size());
                        for (var point : updated.barrels()) {
                            out.writeUTF(point.world().toString()); out.writeInt(point.x()); out.writeInt(point.y()); out.writeInt(point.z());
                        }
                        writeItems(out, updated.fixedItems());
                        writeItems(out, updated.randomItems());
                    }
                    if (closed) throw new CancellationException();
                    Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    state = updated;
                } finally { Files.deleteIfExists(pending); }
                return null;
            } catch (IOException error) { throw new CompletionException(error); }
        });
    }
    public CompletableFuture<Void> refill(ArenaDefinition arena, BooleanSupplier active) {
        State snapshot = state; var options = settings;
        var boundary = arena.boundary();
        List<BarrelPoint> valid = snapshot.barrels().stream()
                .filter(point -> point.world().equals(arena.world())
                        && point.x() >= boundary.minX() && point.x() <= boundary.maxX()
                        && point.y() >= boundary.minY() && point.y() <= boundary.maxY()
                        && point.z() >= boundary.minZ() && point.z() <= boundary.maxZ()).toList();
        BarrelPoint axeTarget = options.oneHitAxeEnabled() && !valid.isEmpty()
                ? valid.get(ThreadLocalRandom.current().nextInt(valid.size())) : null;
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (var point : valid) chain = chain.thenCompose(ignored -> fill(point, snapshot.fixedItems(), snapshot.randomItems(), axeTarget, options, active));
        return chain;
    }
    private CompletableFuture<Void> fill(BarrelPoint point, List<String> fixedPool, List<String> randomPool,
                                         BarrelPoint axeTarget, CompetitionSettings options, BooleanSupplier active) {
        var result = new CompletableFuture<Void>();
        SchedulerUtil.supplyGlobal(() -> {
            var world = Bukkit.getWorld(point.world());
            if (world == null) throw new IllegalStateException("物资世界未加载");
            return new Location(world, point.x(), point.y(), point.z());
        }).thenAccept(location -> {
            var world = location.getWorld();
            world.getChunkAtAsync(point.x() >> 4, point.z() >> 4, true).whenComplete((chunk, loadError) -> {
                if (loadError != null) { result.completeExceptionally(loadError); return; }
                SchedulerUtil.runAtRegion(location, () -> {
                    if (closed || !active.getAsBoolean()) { result.completeExceptionally(new CancellationException()); return; }
                    try {
                        if (!(location.getBlock().getState() instanceof Barrel barrel)) {
                            plugin.getLogger().warning("跳过失效的比赛木桶标记，请重新保存含木桶的场地快照：" + point);
                            result.complete(null); return;
                        }
                        var inventory = barrel.getInventory(); inventory.clear();
                        List<ItemStack> rewards = new ArrayList<>();
                        for (String encoded : fixedPool) rewards.add(decode(encoded));
                        if (!randomPool.isEmpty()) {
                            var random = ThreadLocalRandom.current();
                            int minimum = Math.min(options.lootMinimum(), options.lootMaximum());
                            int maximum = Math.max(options.lootMinimum(), options.lootMaximum());
                            int free = Math.max(0, 27 - rewards.size() - (point.equals(axeTarget) ? 1 : 0));
                            int count = Math.min(free, random.nextInt(minimum, maximum + 1));
                            for (int i = 0; i < count; i++) rewards.add(decode(randomPool.get(random.nextInt(randomPool.size()))));
                        }
                        if (point.equals(axeTarget)) rewards.add(CompetitionOneHitAxe.create(options.oneHitAxeMaterial(), options.oneHitAxeName(),
                                plugin.messages().list("competition.one-hit-axe.lore")));
                        var random = ThreadLocalRandom.current();
                        List<Integer> slots = new ArrayList<>(); for (int i = 0; i < 27; i++) slots.add(i);
                        Collections.shuffle(slots, random);
                        for (int i = 0; i < Math.min(27, rewards.size()); i++) inventory.setItem(slots.get(i), rewards.get(i));
                        result.complete(null);
                    } catch (Exception error) { result.completeExceptionally(error); }
                });
            });
        }).exceptionally(error -> { result.completeExceptionally(error); return null; });
        return result.orTimeout(30, TimeUnit.SECONDS);
    }
    public static String encode(ItemStack item) { return Base64.getEncoder().encodeToString(item.serializeAsBytes()); }
    public static ItemStack decode(String value) { return ItemStack.deserializeBytes(Base64.getDecoder().decode(value)); }

    private void validate(State candidate) {
        if (candidate.barrels().size() > 256) throw new IllegalArgumentException("木桶数量超限");
        if (candidate.fixedItems().size() > 9) throw new IllegalArgumentException("固定奖励数量超限");
        if (candidate.randomItems().size() > 21) throw new IllegalArgumentException("随机奖励数量超限");
        for (String encoded : candidate.fixedItems()) validateItem(encoded);
        for (String encoded : candidate.randomItems()) validateItem(encoded);
    }

    private void validateItem(String encoded) {
            if (encoded == null || encoded.isBlank()) throw new IllegalArgumentException("物资模板为空");
            byte[] data;
            try { data = Base64.getDecoder().decode(encoded); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException("物资模板编码无效", error); }
            if (data.length < 1 || data.length > 1048576) throw new IllegalArgumentException("物资模板过大");
            // 反序列化一次，拒绝损坏模板，避免比赛开始时才在 Region 线程失败。
            if (ItemStack.deserializeBytes(data) == null) throw new IllegalArgumentException("物资模板无法读取");
    }

    private static void readItems(DataInputStream in, List<String> target, int maximum, String label) throws IOException {
        int size = in.readInt();
        if (size < 0 || size > maximum) throw new IOException(label + "奖励模板数量超限");
        for (int i = 0; i < size; i++) {
            int length = in.readInt(); if (length < 1 || length > 1048576) throw new IOException("物资模板过大");
            byte[] data = in.readNBytes(length); if (data.length != length) throw new EOFException();
            target.add(Base64.getEncoder().encodeToString(data));
        }
    }

    private static void writeItems(DataOutputStream out, List<String> items) throws IOException {
        out.writeInt(items.size());
        for (var item : items) {
            byte[] data = Base64.getDecoder().decode(item);
            if (data.length < 1 || data.length > 1048576) throw new IOException("物资模板过大");
            out.writeInt(data.length); out.write(data);
        }
    }
}
