package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.*;

/** 每队一名村民物资商人与一名末影人强化商人；只保存 UUID，不持有实体引用。 */
public final class BedWarsNpcs {
    public record Shop(int side, boolean upgrades, ArenaPoint point) { }
    public static final NamespacedKey MARKER = new NamespacedKey("cloudteam", "bedwars-shop");
    private final CloudTeamPlugin plugin;
    private final Map<UUID, Shop> shops = new ConcurrentHashMap<>();
    public BedWarsNpcs(CloudTeamPlugin plugin) { this.plugin = plugin; }
    public Shop shop(UUID id) { return shops.get(id); }
    public static boolean marked(Entity entity) { return entity.getPersistentDataContainer().has(MARKER, PersistentDataType.STRING); }
    public CompletableFuture<Void> spawn(BedWarsRound round, BedWarsLayoutStore.Layout layout) {
        var work = new ArrayList<CompletableFuture<Void>>();
        for (var entry : layout.shops().entrySet()) {
            if (!entry.getKey().endsWith("shop") && !entry.getKey().endsWith("upgrades")) continue;
            var side = BedWarsSide.from(entry.getKey().split("-")[0]);
            if (side == null || !plugin.competitionService().hasSide(side.ordinal())) continue;
            boolean upgrades = entry.getKey().endsWith("upgrades");
            var location = entry.getValue().location(); var done = new CompletableFuture<Void>(); work.add(done);
            SchedulerUtil.runAtRegion(location, () -> {
                try {
                    if (!round.open()) { done.complete(null); return; }
                    var shop = new Shop(side.ordinal(), upgrades, entry.getValue());
                    java.util.function.Consumer<LivingEntity> configure = npc -> {
                        npc.getPersistentDataContainer().set(MARKER, PersistentDataType.STRING, round.id().toString());
                        npc.setAI(false); npc.setSilent(true); npc.setInvulnerable(true); npc.setCollidable(false);
                        npc.setPersistent(false); npc.setRemoveWhenFarAway(false); npc.setCanPickupItems(false);
                        npc.customName(plugin.messages().componentWithoutPrefix(upgrades ? "bedwars.npc.upgrades" : "bedwars.npc.shop", Map.of()));
                        npc.setCustomNameVisible(true); shops.put(npc.getUniqueId(), shop);
                    };
                    LivingEntity entity = upgrades
                            ? location.getWorld().spawn(location, Enderman.class, npc -> configure.accept(npc))
                            : location.getWorld().spawn(location, Villager.class, npc -> {
                                configure.accept(npc); npc.setAdult(); npc.setProfession(Villager.Profession.NONE);
                            });
                    if (!entity.isValid() || !round.open()) { shops.remove(entity.getUniqueId()); entity.remove();
                        if (round.open()) throw new IllegalStateException("商店 NPC 被其他插件拒绝生成"); }
                    done.complete(null);
                } catch (Throwable e) { done.completeExceptionally(e); }
            });
        }
        return CompletableFuture.allOf(work.toArray(CompletableFuture[]::new)).orTimeout(15, TimeUnit.SECONDS);
    }
    public CompletableFuture<Void> clear() {
        var snapshot=Map.copyOf(shops);shops.clear();var work=new ArrayList<CompletableFuture<Void>>();
        snapshot.forEach((id,shop)->{
            var done=new CompletableFuture<Void>();work.add(done);var point=shop.point().location();
            SchedulerUtil.runAtRegion(point,()->{try{
                for(var entity:point.getChunk().getEntities())if(entity.getUniqueId().equals(id)){
                    if(!SchedulerUtil.isFolia()||org.bukkit.Bukkit.isOwnedByCurrentRegion(entity))entity.remove();
                    else throw new IllegalStateException("商店NPC不在当前Region内");
                }done.complete(null);
            }catch(Throwable e){done.completeExceptionally(e);}});
        });return CompletableFuture.allOf(work.toArray(CompletableFuture[]::new)).orTimeout(15,TimeUnit.SECONDS);
    }
    public void release() { shops.clear(); }
}
