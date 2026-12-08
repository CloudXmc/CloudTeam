package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.BedWarsSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.*;
import java.util.concurrent.*;

/** 床、复活和本局规则；不操作未拥有的其他玩家背包或世界方块。 */
public final class BedWarsRuntime {
    private final CloudTeamPlugin plugin;
    private final CompetitionService service;
    private volatile BedWarsSettings settings;
    private final BedWarsLayoutStore layout;
    private final BedWarsGenerators generators;
    private final BedWarsNpcs npcs;
    private final BedWarsShop shop;
    private final BedWarsTacticalItems tactical;
    private final BedWarsFireballBlast fireballBlast;
    private final Map<String, Material> placed = new ConcurrentHashMap<>();
    // 独立传送票据：上一局的迟到回调不能解除下一局同一玩家的防重入锁。
    private final Map<UUID, Object> respawning = new ConcurrentHashMap<>();
    private volatile BedWarsRound round;
    private volatile BedWarsBuildProtection buildProtection;
    private volatile boolean automaticBeds;
    public BedWarsRuntime(CloudTeamPlugin plugin, CompetitionService service) {
        this.plugin = plugin; this.service = service;
        layout = new BedWarsLayoutStore(plugin); generators = new BedWarsGenerators(plugin); npcs = new BedWarsNpcs(plugin);
        shop = new BedWarsShop(plugin, service, this);
        tactical = new BedWarsTacticalItems(service);
        fireballBlast = new BedWarsFireballBlast(service,this);
        plugin.getServer().getPluginManager().registerEvents(shop,plugin);
        plugin.getServer().getPluginManager().registerEvents(tactical,plugin);
        plugin.getServer().getPluginManager().registerEvents(fireballBlast,plugin);
    }
    public CompletableFuture<Void> load() { return CompletableFuture.allOf(layout.load(),SchedulerUtil.supplyAsync(()->{settings=BedWarsSettings.load(plugin);shop.reload();tactical.load(plugin);fireballBlast.load(plugin);return null;})); }
    public void reload() { SchedulerUtil.runAsync(()->{settings=BedWarsSettings.load(plugin);shop.reload();tactical.load(plugin);fireballBlast.load(plugin);}); }
    public BedWarsSettings settings() { return settings; }
    public void rewardKill(Player killer, UUID expectedMatch) {
        if (killer == null) return;
        var snapshot = settings;
        int amount = snapshot.killRewardAmount();
        if (amount <= 0) return;
        var item = BedWarsItems.currency(snapshot.killRewardMaterial(), amount, expectedMatch);
        SchedulerUtil.runAtEntity(killer, () -> {
            if (!killer.isOnline() || !service.current(expectedMatch) || !service.participant(killer.getUniqueId())) return;
            var leftovers = killer.getInventory().addItem(item);
            leftovers.values().forEach(stack -> {
                var drop = killer.getWorld().dropItemNaturally(killer.getLocation(), stack);
                BedWarsItems.markDrop(drop, expectedMatch);
            });
            service.tell(killer, "bedwars.kill-reward", Map.of("amount", String.valueOf(amount),
                    "resource", plugin.messages().plain("bedwars.currencies." + snapshot.killRewardMaterial().name().toLowerCase(java.util.Locale.ROOT), Map.of())));
        });
    }
    public BedWarsLayoutStore layout() { return layout; }
    public BedWarsRound round() { return round; }
    public BedWarsNpcs npcs() { return npcs; }
    public BedWarsShop shop() { return shop; }
    public void previewGenerators(long now) { generators.preview(layout.layout(),settings,now); }
    public void forgetViewer(UUID player) { generators.forget(player); }
    public boolean waiting(UUID id) { var r = round; return r != null && r.waiting(id); }
    public BedWarsRound.Stun stunned(UUID id) { var r = round; return r == null ? null : r.stunned(id, System.currentTimeMillis()); }
    public boolean protectedNow(UUID id) { var r = round; return r != null && r.protectedNow(id,System.currentTimeMillis()); }
    public void attacked(UUID id) { var r = round; if (r != null) r.unprotect(id); }
    public void newRound(UUID id) {
        fireballBlast.end();
        if (round != null) round.close();
        buildProtection = BedWarsBuildProtection.capture(service, layout);
        round = new BedWarsRound(id); placed.clear(); generators.clear(); respawning.clear(); automaticBeds = false;
        tactical.begin(this,round);
    }
    public boolean protectedBuild(Location target) {
        var protection = buildProtection;
        return service.phase() == CompetitionService.Phase.RUNNING && protection != null && protection.contains(target);
    }
    public CompletableFuture<Void> prepareWorld() {
        var r = round; var l = layout.layout(); var work = new ArrayList<CompletableFuture<Void>>();
        for (var side : BedWarsSide.values()) for (var bed : l.beds().getOrDefault(side.id(),List.of())) {
            var completion = new CompletableFuture<Void>(); work.add(completion); var location = bed.point().location();
            SchedulerUtil.runAtRegion(location, () -> {
                try {
                    if (!r.open()) throw new CancellationException();
                    var data = Bukkit.createBlockData(bed.data());
                    if (data instanceof org.bukkit.block.data.type.Bed original) {
                        var colored = (org.bukkit.block.data.type.Bed) side.bed().createBlockData();
                        colored.setPart(original.getPart()); colored.setFacing(original.getFacing()); data = colored;
                    }
                    location.getBlock().setBlockData(service.hasSide(side.ordinal()) ? data : Material.AIR.createBlockData(),false);
                    completion.complete(null);
                } catch (Throwable e) { completion.completeExceptionally(e); }
            });
        }
        return CompletableFuture.allOf(work.toArray(CompletableFuture[]::new)).thenCompose(v -> npcs.spawn(r,l)).orTimeout(20,TimeUnit.SECONDS);
    }
    public void started() { round.start(System.currentTimeMillis()); }
    public boolean death(UUID id) {
        var r = round; var entrant = service.entrant(id);
        if (r == null || entrant == null || !r.open()) return false;
        // 取消旧的观战区等待：回到统一出生点后才开始三秒锁定。
        if (!r.scheduleRespawn(id,entrant.side(),System.currentTimeMillis())) return false;
        var player = Bukkit.getPlayer(id);
        if (player != null) {
            SchedulerUtil.runAtEntity(player, () -> {
                if (!r.open() || round != r) return;
                player.closeInventory(); player.getInventory().clear();
                if (!player.isDead()) resetVitals(player);
            });
        }
        return true;
    }
    public void finalEliminate(UUID id) {
        var r = round; if (r != null) r.remove(id); respawning.remove(id); shop.forget(id);
        var player = Bukkit.getPlayer(id);
        if (player != null) SchedulerUtil.runAtEntity(player, () -> {
            if (r != round || r == null || !r.open()) return;
            player.getInventory().clear();
        });
    }
    public void tick(long now) {
        var r = round; if (r == null || !r.open()) return;
        generators.tick(r,layout.layout(),settings,now);
        generators.show(layout.layout(),settings,now,r);
        if (!automaticBeds && settings.bedsDestroySeconds() > 0 && r.elapsed(now) >= settings.bedsDestroySeconds()) {
            automaticBeds = true;
            for (var side : BedWarsSide.values()) if (service.hasSide(side.ordinal()) && r.breakBed(side.ordinal())) {
                removeBed(r,side.ordinal());
                service.showBedDestroyedTitle(r, side.ordinal());
            }
            service.broadcastToEntrants("bedwars.beds-destroyed");
        }
        for (UUID id : service.entrants.keySet()) {
            var pending = r.respawn(id); var player = Bukkit.getPlayer(id);
            if (player == null) continue;
            if (r.finishStun(id,now)) {
                service.tell(player,"bedwars.respawn-ready"); CompetitionSounds.RESPAWN.play(player);
            }
            Object transfer = new Object();
            if (pending != null && now >= pending.deadline() && respawning.putIfAbsent(id,transfer) == null) SchedulerUtil.runAtEntity(player, () -> {
                if (!r.open() || round != r || r.respawn(id) != pending || !player.isOnline() || service.phase() != CompetitionService.Phase.RUNNING) { respawning.remove(id,transfer); return; }
                if (player.isDead()) { respawning.remove(id,transfer); service.players().afterDeath(player); return; }
                var point = layout.spawn(service.arenas().arena(),BedWarsSide.values()[pending.side()].id());
                service.players().start(player,point,pending.side()).whenComplete((ok,error) -> SchedulerUtil.runAtEntity(player, () -> {
                    respawning.remove(id,transfer);
                    if (round != r || !r.open() || !player.isOnline() || service.phase() != CompetitionService.Phase.RUNNING) return;
                    if (error != null || !Boolean.TRUE.equals(ok)) { service.eliminate(id,true); return; }
                    long until = System.currentTimeMillis()+settings.respawnSeconds()*1000L;
                    if (r.beginStun(id,pending,point,until,until+settings.invulnerabilitySeconds()*1000L)) {
                        player.setVelocity(new org.bukkit.util.Vector());
                        service.tell(player,"bedwars.respawn-stunned",Map.of("seconds",String.valueOf(settings.respawnSeconds())));
                    }
                }));
            });
            if (service.fighting(id)) SchedulerUtil.runAtEntity(player, () -> updatePlayer(player,r));
        }
    }
    private void updatePlayer(Player p, BedWarsRound r) {
        var entrant = service.entrant(p.getUniqueId());
        if (round != r || !r.open() || entrant == null || !service.fighting(p.getUniqueId()) || !p.isOnline()) return;
        tactical.sample(p);
        BedWarsEquipment.refresh(p,r,entrant.side());
        p.setFoodLevel(20); p.setSaturation(5);
        var max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        if (max != null && Math.abs(max.getValue()-20) > 0.001) CompetitionPlayerAttributes.enforce(p);
        var here = p.getLocation();
        for (var generator : layout.layout().generators().values()) {
            var side = BedWarsSide.from(generator.type()); if (side == null || !service.hasSide(side.ordinal())) continue;
            var base = generator.point(); if (!base.world().equals(here.getWorld().getUID()) || Math.abs(base.y()-here.getY()) > 8
                    || Math.pow(base.x()-here.getX(),2)+Math.pow(base.z()-here.getZ(),2) > settings.baseRadius()*settings.baseRadius()) continue;
            if (entrant.side() == side.ordinal() && r.level(side.ordinal(),BedWarsRound.Upgrade.HEAL_POOL) > 0)
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,60,0,true,false));
            else if (entrant.side() != side.ordinal() && r.consumeTrap(side.ordinal())) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS,160,0,false,true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,160,0,false,true));
                service.broadcastToEntrants("bedwars.trap-triggered",Map.of("side",sideName(side.ordinal())));
            }
        }
    }
    public void revived(Player player) {
        var r = round; if (r == null || !r.open()) return;
        var id = player.getUniqueId();
        if (!service.participant(id)) return;
        // 原版死亡恢复巡检可能晚于出生点传送完成；不能再把已复活的人送回观战区。
        if (r.waiting(id) || service.fighting(id)) return;
        service.players().spectate(player,service.spectator());
    }
    public void placed(Block block) {
        var point=ArenaPoint.of(block.getLocation());tactical.changed(point);
        placed.put(BedWarsLayoutStore.key(point),block.getType());
    }
    public boolean placed(Block block, boolean remove) {
        String key = BedWarsLayoutStore.key(ArenaPoint.of(block.getLocation()));
        Material material = placed.get(key);
        if (material == null || material != block.getType()) return false;
        if(!remove)return true;
        boolean removed=placed.remove(key, material);
        if(removed)tactical.changed(ArenaPoint.of(block.getLocation()));
        return removed;
    }
    public boolean breakBlock(Player player, Block block) {
        var r = round; if (r == null || !r.open() || !service.fighting(player.getUniqueId())) return false;
        var side = bedSide(block);
        if (side != null) {
            var entrant = service.entrant(player.getUniqueId());
            if (entrant == null || entrant.side() == side.ordinal() || protectedNow(player.getUniqueId())) {
                service.tell(player,"bedwars.own-bed"); return false;
            }
            return service.hasSide(side.ordinal()) && r.bed(side.ordinal());
        }
        // 只检查许可，最终事件未被其他插件取消时再移除记录。
        return placed(block,false);
    }
    private BedWarsSide bedSide(Block block) {
        if (!(block.getBlockData() instanceof org.bukkit.block.data.type.Bed)) return null;
        String key = BedWarsLayoutStore.key(ArenaPoint.of(block.getLocation()));
        for (var entry : layout.layout().beds().entrySet()) {
            var side = BedWarsSide.from(entry.getKey());
            if (side != null && block.getType() == side.bed()
                    && entry.getValue().stream().anyMatch(bed -> BedWarsLayoutStore.key(bed.point()).equals(key))) return side;
        }
        return null;
    }
    /** 只提交最终未取消的挖掘；两个床半可同时收到事件，但只结算一次。 */
    public void confirmBreak(Player player, Block block) {
        var r = round;
        if (r == null || !r.open() || !service.fighting(player.getUniqueId())) return;
        var side = bedSide(block);
        if (side == null) { placed(block, true); return; }
        var entrant = service.entrant(player.getUniqueId());
        if (entrant == null || entrant.side() == side.ordinal() || !r.breakBed(side.ordinal())) return;
        removeBed(r, side.ordinal());
        attacked(player.getUniqueId());
        service.broadcastToEntrants("bedwars.bed-broken", Map.of("side", sideName(side.ordinal()), "player", player.getName()));
        service.playToEntrants(CompetitionSounds.BED_BROKEN);
        service.showBedDestroyedTitle(r, side.ordinal());
    }
    private void removeBed(BedWarsRound r, int side) {
        for (var b : layout.layout().beds().getOrDefault(BedWarsSide.values()[side].id(),List.of())) {
            var loc = b.point().location(); SchedulerUtil.runAtRegion(loc, () -> {
                Block block = loc.getBlock();
                if (round != r || !r.open() || block.getType() != BedWarsSide.values()[side].bed()) return;
                loc.getWorld().spawnParticle(Particle.BLOCK, loc.clone().add(0.5, 0.5, 0.5),
                        18, 0.28, 0.25, 0.28, 0.12, block.getBlockData());
                block.setType(Material.AIR, false);
            });
        }
    }
    public String sideName(int side) { return plugin.messages().plain("bedwars.sides."+BedWarsSide.values()[side].id(),Map.of()); }
    public Map<String,String> sidebar(Map<UUID,CompetitionLobby.Team> teams, Set<UUID> alive, Map<UUID,CompetitionService.Entrant> entrants,
                                      CompetitionService.Phase phase,int seconds) {
        var values = new HashMap<String,String>();
        values.put("time", seconds < 0 ? plugin.messages().plain("bedwars.sidebar.waiting-teams",
                Map.of("teams", String.valueOf(teams.size()), "required", String.valueOf(settings.minimumTeams()))):
                String.format("%02d:%02d", seconds / 60, seconds % 60));
        values.put("phase",plugin.messages().plain("bedwars.phases."+phase.name().toLowerCase(Locale.ROOT),Map.of()));
        values.put("teams",String.valueOf(teams.size())); values.put("players",String.valueOf(entrants.size()));
        var r = round; long elapsed = r == null ? 0 : r.elapsed(System.currentTimeMillis());
        long next = elapsed < settings.resourceUpgradeSeconds() ? settings.resourceUpgradeSeconds()-elapsed : Math.max(0,settings.resourceSecondUpgradeSeconds()-elapsed);
        values.put("next_upgrade",next == 0 ? plugin.messages().plain("bedwars.sidebar.max-resources",Map.of()) : String.format("%02d:%02d",next/60,next%60));
        for (int side=0;side<8;side++) {
            int current = side;
            var team = teams.values().stream().filter(t->t.side()==current).findFirst().orElse(null);
            long count = phase == CompetitionService.Phase.RUNNING ? alive.stream().filter(id->entrants.get(id)!=null && entrants.get(id).side()==current).count()
                    : entrants.values().stream().filter(e->e.side()==current).count();
            boolean running = r != null && phase == CompetitionService.Phase.RUNNING;
            String state = team == null ? "unused" : running && count == 0 ? "eliminated"
                    : running && !r.bed(side) ? "broken" : "intact";
            String status = plugin.messages().plain("bedwars.sidebar." + state, Map.of());
            values.put("side" + side, plugin.messages().plain("bedwars.sidebar." + (team == null ? "unused-line" : "team-line"),
                    Map.of("side", sideName(side), "status", status, "count", String.valueOf(count))));
        }
        return Map.copyOf(values);
    }
    public static void resetVitals(Player player) {
        player.setHealth(20); player.setAbsorptionAmount(0); player.setFoodLevel(20); player.setSaturation(5);
        player.setFireTicks(0); player.setFallDistance(0); player.setVelocity(new org.bukkit.util.Vector());
        for (var effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
    }
    public CompletableFuture<Void> end() {
        tactical.end();
        fireballBlast.end();
        if (round != null) round.close(); buildProtection = null; respawning.clear(); placed.clear(); generators.clear(); shop.clear();
        return npcs.clear();
    }
    public void release() { tactical.close(); fireballBlast.close(); if (round != null) round.close(); buildProtection = null; respawning.clear(); placed.clear(); generators.close(); shop.close(); npcs.release(); layout.close(); }
}
