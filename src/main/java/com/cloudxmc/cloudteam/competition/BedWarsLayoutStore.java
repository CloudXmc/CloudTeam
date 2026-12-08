package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.type.Bed;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** 床、资源点和商店坐标持久化；跨线程只传坐标及 BlockData 字符串。 */
public final class BedWarsLayoutStore {
    public record BedBlock(ArenaPoint point, String data) { }
    public record Generator(String id, String type, ArenaPoint point, boolean blockAnchored) {
        public Generator(String id, String type, ArenaPoint point) { this(id, type, point, false); }
    }
    public record Layout(String arena, UUID world, Map<String, List<BedBlock>> beds,
                         Map<String, ArenaPoint> shops, Map<String, Generator> generators) {
        public Layout { beds = Map.copyOf(beds); shops = Map.copyOf(shops); generators = Map.copyOf(generators); }
    }
    private final CloudTeamPlugin plugin;
    private final Path file;
    private volatile Layout layout;
    private volatile boolean closed;
    private boolean writing;
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);
    public BedWarsLayoutStore(CloudTeamPlugin plugin) {
        this.plugin = plugin; file = plugin.getDataFolder().toPath().resolve("competition/bedwars-arena.yml");
    }
    public Layout layout() { return layout; }
    public CompletableFuture<Void> load() {
        return SchedulerUtil.supplyAsync(() -> {
            if (!Files.exists(file)) return null;
            try {
                var y = new YamlConfiguration(); y.load(file.toFile());
                var beds = new LinkedHashMap<String, List<BedBlock>>();
                var shops = new LinkedHashMap<String, ArenaPoint>();
                var gens = new LinkedHashMap<String, Generator>();
                for (String side : BedWarsSide.ids()) {
                    var blocks = new ArrayList<BedBlock>();
                    for (String half : List.of("foot", "head")) {
                        var section = y.getConfigurationSection("beds." + side + "." + half);
                        if (section != null) blocks.add(new BedBlock(readPoint(section), section.getString("data", "minecraft:air")));
                    }
                    if (blocks.size() == 2) beds.put(side, List.copyOf(blocks));
                    for (String role : List.of("shop", "upgrades", "spawn")) {
                        var section = y.getConfigurationSection("shops." + side + "-" + role);
                        if (section == null && role.equals("spawn"))
                            section = y.getConfigurationSection("shops." + side + "-spawn1");
                        if (section != null) shops.put(side + "-" + role, readPoint(section));
                    }
                }
                var section = y.getConfigurationSection("generators");
                if (section != null && section.getKeys(false).size() > 32) throw new IllegalArgumentException("资源点超过 32 个");
                if (section != null) for (String key : section.getKeys(false)) {
                    var point = section.getConfigurationSection(key);
                    String type = point.getString("type", "");
                    if (BedWarsSide.from(type) == null && !Set.of("diamond", "emerald").contains(type)) throw new IllegalArgumentException("资源点类型错误");
                    gens.put(key, new Generator(key, type, readPoint(point), point.getBoolean("block-anchored", false)));
                }
                return new Layout(y.getString("arena", ""), UUID.fromString(y.getString("world", "")), beds, shops, gens);
            } catch (Exception e) { throw new CompletionException(e); }
        }).thenAccept(value -> { if (!closed) layout = value; });
    }
    public boolean ready(ArenaDefinition arena) {
        var l = layout;
        if (closed || arena == null || l == null || !l.arena().equals(arena.name()) || !l.world().equals(arena.world())
                || l.beds().size() < 2 || l.beds().size() > 8) return false;
        for (String side : l.beds().keySet()) {
            if (BedWarsSide.from(side) == null || !l.generators().containsKey(side)
                    || !l.shops().containsKey(side + "-shop") || !l.shops().containsKey(side + "-upgrades")) return false;
            if (spawn(arena, side) == null) return false;
        }
        if (!l.generators().values().stream().anyMatch(g -> g.type().equals("diamond"))
                || !l.generators().values().stream().anyMatch(g -> g.type().equals("emerald"))) return false;
        Set<String> bedPositions = new HashSet<>();
        for (var list : l.beds().values()) for (var b : list)
            if (!inside(arena, b.point()) || !bedPositions.add(key(b.point()))) return false;
        return l.shops().entrySet().stream().filter(e -> !e.getKey().matches(".*-spawn[1-5]"))
                .allMatch(e -> inside(arena, e.getValue()))
                && l.generators().values().stream().allMatch(g -> inside(arena, g.point()));
    }
    public List<Integer> sides(ArenaDefinition arena) {
        if (!ready(arena)) return List.of();
        return Arrays.stream(BedWarsSide.values()).filter(s -> layout.beds().containsKey(s.id())).map(Enum::ordinal).toList();
    }
    public ArenaPoint spawn(ArenaDefinition arena, String side, int index) {
        return spawn(arena, side);
    }
    /** 整队统一出生点；旧版多点配置与二进制场地均沿用第一个点。 */
    public ArenaPoint spawn(ArenaDefinition arena, String side) {
        var l = layout; if (arena == null || l == null) return null;
        ArenaPoint point = l.shops().getOrDefault(side + "-spawn", l.shops().get(side + "-spawn1"));
        if (point != null) return inside(arena, point) ? point : null;
        List<ArenaPoint> legacy = side.equals("red") ? arena.red() : side.equals("blue") ? arena.blue() : List.of();
        return !legacy.isEmpty() && inside(arena, legacy.getFirst()) ? legacy.getFirst() : null;
    }
    private static boolean inside(ArenaDefinition a, ArenaPoint p) {
        return a.world().equals(p.world()) && a.boundary().contains(p.x(), p.z())
                && p.y() >= a.boundary().minY() && p.y() < (double) a.boundary().maxY() + 1 && p.y() > a.voidY();
    }
    public void select(Player player, String kind, String type, String id) {
        var service = plugin.competitionService(); var arena = service.arenas().arena();
        if (!service.arenas().canEditSupplies() || service.occupied() || arena == null) { service.tell(player, "busy"); return; }
        ArenaPoint point = ArenaPoint.of(player.getLocation());
        List<BedBlock> bed = null;
        if (kind.equals("bed")) {
            var block = player.getTargetBlockExact(6);
            if (block == null || !(block.getBlockData() instanceof Bed data)) { service.tell(player, "bedwars.target-bed"); return; }
            var other = block.getRelative(data.getPart() == Bed.Part.FOOT ? data.getFacing() : data.getFacing().getOppositeFace());
            if (SchedulerUtil.isFolia() && !Bukkit.isOwnedByCurrentRegion(other.getLocation())) { service.tell(player, "bedwars.target-bed"); return; }
            if (!(other.getBlockData() instanceof Bed second) || second.getPart() == data.getPart()
                    || second.getFacing() != data.getFacing() || other.getType() != block.getType()) { service.tell(player, "bedwars.target-bed"); return; }
            var foot = data.getPart() == Bed.Part.FOOT ? block : other;
            var head = data.getPart() == Bed.Part.HEAD ? block : other;
            bed = List.of(new BedBlock(ArenaPoint.of(foot.getLocation()), foot.getBlockData().getAsString()),
                    new BedBlock(ArenaPoint.of(head.getLocation()), head.getBlockData().getAsString()));
            if (bed.stream().anyMatch(b -> !inside(arena, b.point()))) { service.tell(player, "inner-invalid"); return; }
        } else if (!inside(arena, point)) { service.tell(player, "inner-invalid"); return; }
        saveSelection(player, arena, kind, type, id, point, bed);
    }
    public boolean selectBed(Player player,String side,BedBlock foot,BedBlock head) {
        var service=plugin.competitionService();var arena=service.arenas().arena();
        if(closed||!service.arenas().canEditSupplies()||service.occupied()||arena==null||BedWarsSide.from(side)==null){service.tell(player,"busy");return false;}
        if(!inside(arena,foot.point())||!inside(arena,head.point())){service.tell(player,"inner-invalid");return false;}
        var f=foot.point().location();var h=head.point().location();
        if(SchedulerUtil.isFolia()&&(!Bukkit.isOwnedByCurrentRegion(f)||!Bukkit.isOwnedByCurrentRegion(h))){service.tell(player,"bedwars.invalid-bed-pair");return false;}
        if(!(f.getBlock().getBlockData() instanceof Bed a)||!(h.getBlock().getBlockData() instanceof Bed b)
                ||a.getPart()!=Bed.Part.FOOT||b.getPart()!=Bed.Part.HEAD||a.getFacing()!=b.getFacing()
                ||f.getBlock().getRelative(a.getFacing()).getX()!=h.getBlockX()||f.getBlock().getRelative(a.getFacing()).getZ()!=h.getBlockZ()
                ||f.getBlockY()!=h.getBlockY()||f.getBlock().getType()!=h.getBlock().getType()){
            service.tell(player,"bedwars.invalid-bed-pair");return false;
        }
        for(var entry:layout==null?Map.<String,List<BedBlock>>of().entrySet():layout.beds().entrySet())
            if(!entry.getKey().equals(side)&&entry.getValue().stream().anyMatch(v->key(v.point()).equals(key(foot.point()))||key(v.point()).equals(key(head.point())))){
                service.tell(player,"bedwars.duplicate-bed");return false;
            }
        saveSelection(player,arena,"bed",side,"",foot.point(),List.of(new BedBlock(foot.point(),a.getAsString()),new BedBlock(head.point(),b.getAsString())));return true;
    }
    public void selectGeneratorBlock(Player player, String type, String id, org.bukkit.block.Block block) {
        var service=plugin.competitionService(); var arena=service.arenas().arena();
        if (closed || !service.arenas().canEditSupplies() || service.occupied() || arena==null) { service.tell(player,"busy"); return; }
        if ((BedWarsSide.from(type)==null && !Set.of("diamond","emerald").contains(type)) || !id.matches("[A-Za-z0-9_-]{1,16}")) return;
        // 选中的是地面方块；掉落精确位于其上1格，全息字位于其上2格。
        if (block.getType().isAir() || !block.getType().isSolid() || !arena.resetContains(block.getLocation())) { service.tell(player,"bedwars.generator-invalid"); return; }
        var point=new ArenaPoint(block.getWorld().getUID(),block.getX()+0.5,block.getY()+1.0,block.getZ()+0.5,0,0);
        if (!inside(arena,point) || point.y()+1>arena.boundary().maxY()+1.0
                || !block.getRelative(org.bukkit.block.BlockFace.UP).isPassable()
                || !block.getRelative(org.bukkit.block.BlockFace.UP,2).isPassable()) { service.tell(player,"bedwars.generator-invalid"); return; }
        saveSelection(player,arena,"generator",type,id,point,null,true);
    }
    private synchronized void saveSelection(Player player, ArenaDefinition arena, String kind, String type, String id,
                                             ArenaPoint point, List<BedBlock> bed) {
        saveSelection(player,arena,kind,type,id,point,bed,false);
    }
    private synchronized void saveSelection(Player player, ArenaDefinition arena, String kind, String type, String id,
                                             ArenaPoint point, List<BedBlock> bed, boolean anchored) {
        if (closed) return;
        if (writing) { plugin.competitionService().tell(player, "busy"); return; }
        Layout old = layout;
        boolean same = old != null && old.arena().equals(arena.name()) && old.world().equals(arena.world());
        var beds = new LinkedHashMap<String, List<BedBlock>>(same ? old.beds() : Map.of());
        var shops = new LinkedHashMap<String, ArenaPoint>(same ? old.shops() : Map.of());
        var gens = new LinkedHashMap<String, Generator>(same ? old.generators() : Map.of());
        String name;
        if (kind.equals("bed")) {
            for (var entry : beds.entrySet()) if (!entry.getKey().equals(type)
                    && entry.getValue().stream().anyMatch(existing -> bed.stream().anyMatch(selected -> key(existing.point()).equals(key(selected.point()))))) {
                plugin.competitionService().tell(player,"bedwars.duplicate-bed");return;
            }
            beds.put(type, bed); name = type + "-bed";
        }
        else if (kind.equals("generator")) {
            name = BedWarsSide.from(type) != null ? type : type + "-" + id;
            for (var existing : gens.values()) if (key(existing.point()).equals(key(point))) {
                if (!existing.id().equals(name) || existing.blockAnchored()==anchored) {
                    plugin.competitionService().tell(player,"bedwars.duplicate-generator"); return;
                }
            }
            if (!gens.containsKey(name) && gens.size() >= plugin.competitionService().bedwars().settings().maxGenerators()) {
                plugin.competitionService().tell(player, "bedwars.too-many-generators"); return;
            }
            gens.put(name, new Generator(name, type, point, anchored));
        } else {
            name = type + "-" + kind;
            if (kind.equals("spawn")) for (int i = 1; i <= 5; i++) shops.remove(type + "-spawn" + i);
            shops.put(name, point);
        }
        Layout updated = new Layout(arena.name(), arena.world(), beds, shops, gens);
        // 在写入结束前暂停开赛，失败时恢复上一份内存配置。
        layout = null; writing = true;
        writes = writes.handle((v, e) -> null).thenCompose(v -> SchedulerUtil.supplyAsync(() -> {
            write(updated); return null;
        }));
        String selected = CompetitionPointLabels.saved(plugin.messages(),kind,type,id);
        writes.whenComplete((v, error) -> {
            if (closed) return;
            synchronized (this) { layout = error == null ? updated : old; writing = false; }
            plugin.competitionService().tell(player, error == null ? "bedwars.point-saved" : "save-failed", Map.of("point", selected));
        });
    }
    public void removeGenerator(Player player, String id) {
        var service = plugin.competitionService();
        if (!service.arenas().canEditSupplies() || service.occupied()) { service.tell(player, "busy"); return; }
        synchronized (this) {
            if (writing) { service.tell(player, "busy"); return; }
            var old = layout;
            if (closed || old == null || !old.generators().containsKey(id)) { service.tell(player, "not-found"); return; }
            var gens = new LinkedHashMap<>(old.generators()); gens.remove(id);
            var updated = new Layout(old.arena(), old.world(), old.beds(), old.shops(), gens);
            layout = null; writing = true;
            writes = writes.handle((v,e) -> null).thenCompose(v -> SchedulerUtil.supplyAsync(() -> { write(updated); return null; }));
            writes.whenComplete((v,e) -> { if (!closed) { synchronized (this) { layout = e == null ? updated : old; writing = false; } service.tell(player, e == null ? "bedwars.point-removed" : "save-failed"); } });
        }
    }
    private void write(Layout l) {
        var y = new YamlConfiguration();
        y.options().setHeader(List.of("起床战争场地附属数据；通过 /cloudteam arena bed|generator|shop|upgrades|spawn 设置。", "每队一个统一出生点：/cloudteam arena spawn 阵营；开局和复活共用。", "坐标必须属于同一赛场小圈；请勿在比赛进行中手动修改。"));
        y.set("arena", l.arena()); y.setComments("arena", List.of("所属场地名称，须与 arena.bin 一致。"));
        y.set("world", l.world().toString()); y.setComments("world", List.of("世界 UUID。"));
        l.beds().forEach((side, blocks) -> { for (int i = 0; i < blocks.size(); i++) {
            String path = "beds." + side + "." + (i == 0 ? "foot" : "head");
            writePoint(y.createSection(path), blocks.get(i).point()); y.set(path + ".data", blocks.get(i).data());
        }});
        l.shops().forEach((key,p) -> writePoint(y.createSection("shops." + key), p));
        l.generators().forEach((key,g) -> { var section = y.createSection("generators." + key); writePoint(section, g.point()); section.set("type", g.type());
            section.set("block-anchored",g.blockAnchored()); section.setComments("block-anchored",List.of("true：工具选中地面方块，上1格产物、上2格全息字；false：兼容旧站立坐标。")); });
        try {
            Files.createDirectories(file.getParent());
            Path pending = Files.createTempFile(file.getParent(), "bedwars-", ".tmp");
            try { y.save(pending.toFile()); Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING); }
            finally { Files.deleteIfExists(pending); }
        } catch (Exception e) { throw new CompletionException(e); }
    }
    private static ArenaPoint readPoint(ConfigurationSection s) {
        return new ArenaPoint(UUID.fromString(s.getString("world", "")), s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float)s.getDouble("yaw"), (float)s.getDouble("pitch"));
    }
    private static void writePoint(ConfigurationSection s, ArenaPoint p) {
        s.set("world", p.world().toString()); s.set("x", p.x()); s.set("y", p.y()); s.set("z", p.z()); s.set("yaw", p.yaw()); s.set("pitch", p.pitch());
        s.setComments("world", List.of("世界 UUID；各坐标须属于当前赛场。"));
        s.setComments("x", List.of("X 坐标，单位方块。")); s.setComments("y", List.of("Y 坐标，必须高于虚空线。")); s.setComments("z", List.of("Z 坐标，单位方块。"));
        s.setComments("yaw", List.of("水平朝向，角度。")); s.setComments("pitch", List.of("垂直朝向，角度。"));
    }
    public static String key(ArenaPoint p) { return p.world() + ":" + (int)Math.floor(p.x()) + ":" + (int)Math.floor(p.y()) + ":" + (int)Math.floor(p.z()); }
    public void close() { closed = true; layout = null; }
}
