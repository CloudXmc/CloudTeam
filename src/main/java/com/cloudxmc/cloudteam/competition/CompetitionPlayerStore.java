package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.configuration.file.YamlConfiguration;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** 玩家进场前的持久化恢复点；整个背包覆盖恢复，比赛物品不能带出。 */
public final class CompetitionPlayerStore {
    public record State(UUID transaction, ArenaPoint returnPoint, String mode, boolean flight, boolean flying,
                        double health, int food, float saturation, int level, float experience,
                        int totalExperience, byte[] contents, List<Map<String, Object>> effects, Map<String,Object> attributes,
                        boolean invisible, boolean invulnerable, boolean collidable, boolean canPickupItems) {
        public State(UUID transaction, ArenaPoint returnPoint, String mode, boolean flight, boolean flying,
                     double health, int food, float saturation, int level, float experience,
                     int totalExperience, byte[] contents, List<Map<String,Object>> effects) {
            this(transaction,returnPoint,mode,flight,flying,health,food,saturation,level,experience,totalExperience,contents,effects,Map.of(),false,false,true,true);
        }
    }
    private final Path directory;
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private final Set<UUID> records = ConcurrentHashMap.newKeySet();
    public CompetitionPlayerStore(Path directory) { this.directory = directory.resolve("players"); }
    public boolean pending(UUID id) { return pending.contains(id); }
    public void joined(UUID id) { if (records.contains(id)) pending.add(id); }
    public CompletableFuture<Void> loadIndex() {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                Files.createDirectories(directory);
                try (var files = Files.list(directory)) {
                    files.filter(p -> p.toString().endsWith(".yml")).forEach(p ->
                            records.add(UUID.fromString(p.getFileName().toString().replace(".yml", ""))));
                }
                pending.addAll(records);
                return null;
            } catch (Exception error) { throw new CompletionException(error); }
        });
    }
    public State capture(Player player) {
        return new State(UUID.randomUUID(), ArenaPoint.of(player.getLocation()), player.getGameMode().name(),
                player.getAllowFlight(), player.isFlying(), player.getHealth(), player.getFoodLevel(),
                player.getSaturation(), player.getLevel(), player.getExp(), player.getTotalExperience(),
                ItemStack.serializeItemsAsBytes(player.getInventory().getContents()),
                player.getActivePotionEffects().stream().map(PotionEffect::serialize).toList(),CompetitionPlayerAttributes.capture(player),
                player.isInvisible(), player.isInvulnerable(), player.isCollidable(), player.getCanPickupItems());
    }
    public CompletableFuture<Void> save(UUID id, State state) {
        pending.add(id); records.add(id);
        return SchedulerUtil.supplyAsync(() -> {
            try {
                var yaml = new YamlConfiguration();
                yaml.set("transaction", state.transaction().toString());
                yaml.set("return.world", state.returnPoint().world().toString());
                yaml.set("return.x", state.returnPoint().x()); yaml.set("return.y", state.returnPoint().y());
                yaml.set("return.z", state.returnPoint().z()); yaml.set("return.yaw", state.returnPoint().yaw());
                yaml.set("return.pitch", state.returnPoint().pitch()); yaml.set("mode", state.mode());
                yaml.set("flight", state.flight()); yaml.set("flying", state.flying()); yaml.set("health", state.health());
                yaml.set("food", state.food()); yaml.set("saturation", state.saturation()); yaml.set("level", state.level());
                yaml.set("experience", state.experience()); yaml.set("total-experience", state.totalExperience());
                yaml.set("inventory", Base64.getEncoder().encodeToString(state.contents()));
                yaml.set("effects", state.effects());
                yaml.set("attributes",state.attributes());
                yaml.set("invisible", state.invisible()); yaml.set("invulnerable", state.invulnerable());
                yaml.set("collidable", state.collidable()); yaml.set("can-pickup-items", state.canPickupItems());
                Files.createDirectories(directory);
                Path temporary = Files.createTempFile(directory, "player-", ".tmp");
                try {
                    yaml.save(temporary.toFile());
                    Files.move(temporary, directory.resolve(id + ".yml"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(temporary); }
                return null;
            } catch (Exception error) { throw new CompletionException(error); }
        });
    }
    public CompletableFuture<State> read(UUID id) {
        return SchedulerUtil.supplyAsync(() -> {
            try {
                Path path = directory.resolve(id + ".yml");
                if (!Files.exists(path)) return null;
                var y = new YamlConfiguration(); y.load(path.toFile());
                var p = new ArenaPoint(UUID.fromString(y.getString("return.world")), y.getDouble("return.x"),
                        y.getDouble("return.y"), y.getDouble("return.z"),
                        (float) y.getDouble("return.yaw"), (float) y.getDouble("return.pitch"));
                var effects = new ArrayList<Map<String, Object>>();
                for (var map : y.getMapList("effects")) {
                    Map<String, Object> entry = new HashMap<>(); map.forEach((k, v) -> entry.put(k.toString(), v)); effects.add(entry);
                }
                return new State(UUID.fromString(y.getString("transaction")), p, y.getString("mode"), y.getBoolean("flight"), y.getBoolean("flying"),
                        y.getDouble("health"), y.getInt("food"), (float) y.getDouble("saturation"),
                        y.getInt("level"), (float) y.getDouble("experience"), y.getInt("total-experience"),
                        Base64.getDecoder().decode(y.getString("inventory")), List.copyOf(effects),
                        y.getConfigurationSection("attributes") == null ? Map.of() : readAttributes(y),
                        y.getBoolean("invisible", false), y.getBoolean("invulnerable", false),
                        y.getBoolean("collidable", true), y.getBoolean("can-pickup-items", true));
            } catch (Exception error) { throw new CompletionException(error); }
        });
    }
    public void restore(Player player, State state) {
        player.closeInventory(); player.setItemOnCursor(null);
        player.getInventory().setContents(ItemStack.deserializeItemsFromBytes(state.contents()));
        CompetitionPlayerAttributes.restore(player,state.attributes());
        player.setGameMode(GameMode.valueOf(state.mode()));
        player.setAllowFlight(state.flight());
        // 先准确恢复赛前状态；额外开启飞行由离圈恢复流程在解除参赛限制后处理。
        player.setFlying(state.flight() && state.flying());
        player.setInvisible(state.invisible()); player.setInvulnerable(state.invulnerable());
        player.setCollidable(state.collidable()); player.setCanPickupItems(state.canPickupItems());
        player.setHealth(Math.max(0.1, Math.min(state.health(), player.getAttribute(Attribute.MAX_HEALTH).getValue())));
        player.setFoodLevel(state.food()); player.setSaturation(state.saturation());
        player.setLevel(state.level()); player.setExp(state.experience()); player.setTotalExperience(state.totalExperience());
        player.setFireTicks(0); player.setFallDistance(0);
        for (var effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        state.effects().forEach(effect -> player.addPotionEffect(new PotionEffect(effect)));
    }
    private static Map<String,Object> readAttributes(YamlConfiguration y) {
        Map<String,Object> result = new LinkedHashMap<>();
        var section = y.getConfigurationSection("attributes");
        for (String key : section.getKeys(false)) {
            var value = section.getConfigurationSection(key);
            if (value != null) result.put(key,Map.of("base",value.getDouble("base"),"modifiers",value.getMapList("modifiers")));
        }
        return Map.copyOf(result);
    }
    /** 同一连接内恢复完成，仅解除锁；磁盘日志等待玩家 PDC 与背包一起由核心持久化。 */
    public void complete(UUID id) { pending.remove(id); }
    public CompletableFuture<Void> acknowledge(UUID id) {
        return SchedulerUtil.supplyAsync(() -> {
            try { Files.deleteIfExists(directory.resolve(id + ".yml")); pending.remove(id); records.remove(id); return null; }
            catch (IOException error) { throw new CompletionException(error); }
        });
    }
}
