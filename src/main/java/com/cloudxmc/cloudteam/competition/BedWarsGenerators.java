package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.BedWarsSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import com.cloudxmc.cloudteam.integration.GeneratorHolograms;
import com.cloudxmc.cloudteam.integration.PacketGeneratorHolograms;

/** Global 仅计算产出快照；掉落与上限统计只在资源点所属 Region 执行。 */
public final class BedWarsGenerators {
    private final CloudTeamPlugin plugin;
    private final Map<String, Long> last = new ConcurrentHashMap<>();
    private final GeneratorHolograms holograms;
    private volatile Object displayTicket=new Object();
    private volatile boolean closed;
    public BedWarsGenerators(CloudTeamPlugin plugin) {
        this.plugin = plugin;
        holograms=Bukkit.getPluginManager().isPluginEnabled("packetevents")?new PacketGeneratorHolograms():null;
    }
    public void tick(BedWarsRound round, BedWarsLayoutStore.Layout layout, BedWarsSettings settings, long now) {
        if (!round.open()) return;
        int stage = round.elapsed(now) >= settings.resourceSecondUpgradeSeconds() ? 3
                : round.elapsed(now) >= settings.resourceUpgradeSeconds() ? 2 : 1;
        for (var generator : layout.generators().values()) {
            var side = BedWarsSide.from(generator.type());
            if (side != null) {
                if(!plugin.competitionService().hasSide(side.ordinal()))continue;
                int forge = round.level(side.ordinal(), BedWarsRound.Upgrade.FORGE);
                emit(round, generator, settings, Material.IRON_INGOT, settings.ironSeconds(), 1 + forge, now);
                emit(round, generator, settings, Material.GOLD_INGOT, settings.goldSeconds(), 1 + forge / 2, now);
                if (forge >= 4) emit(round, generator, settings, Material.EMERALD, settings.emeraldSeconds(), 1, now);
            } else if (generator.type().equals("diamond")) emit(round, generator, settings, Material.DIAMOND, settings.diamondSeconds(), stage, now);
            else if (generator.type().equals("emerald")) emit(round, generator, settings, Material.EMERALD, settings.emeraldSeconds(), stage, now);
        }
    }
    private void emit(BedWarsRound round, BedWarsLayoutStore.Generator g, BedWarsSettings settings,
                      Material material, int seconds, int quantity, long now) {
        String key = g.id() + material.name();
        long prior = last.getOrDefault(key, now);
        if (!last.containsKey(key)) { last.put(key, now); return; }
        if (now - prior < seconds * 1000L) return;
        last.put(key, now);
        var location = g.point().location();
        SchedulerUtil.runAtRegion(location, () -> {
            if (!round.open() || plugin.competitionService().bedwars().round() != round) return;
            int count = 0;
            for (var entity : location.getChunk().getEntities()) {
                if (SchedulerUtil.isFolia() && !Bukkit.isOwnedByCurrentRegion(entity)) continue;
                if (entity instanceof Item item && BedWarsItems.drop(item, round.id())
                        && item.getLocation().distanceSquared(location) <= 9) count += item.getItemStack().getAmount();
            }
            int amount = Math.min(quantity, settings.generatorCap() - count);
            if (amount <= 0) return;
            location.getWorld().dropItem(location.clone().add(0, g.blockAnchored()?0:0.3, 0), BedWarsItems.currency(material, amount, round.id()), item -> {
                BedWarsItems.markDrop(item, round.id());
                item.setVelocity(new Vector()); item.setGravity(false); item.setPickupDelay(0); item.setTicksLived(1);
            });
        });
    }
    private long remaining(BedWarsLayoutStore.Generator g,Material material,int seconds,long now){
        return Math.max(0,(seconds*1000L-(now-last.getOrDefault(g.id()+material.name(),now))+999)/1000);
    }
    public void preview(BedWarsLayoutStore.Layout layout,BedWarsSettings settings,long now){show(layout,settings,now,null);}
    public void show(BedWarsLayoutStore.Layout layout,BedWarsSettings settings,long now,BedWarsRound round){
        if(closed||holograms==null||settings==null)return;
        Object ticket=displayTicket;var labels=new ArrayList<GeneratorHolograms.Label>();
        if(layout!=null&&settings.generatorHolograms())for(var g:layout.generators().values()){
            var side=BedWarsSide.from(g.type());
            if(round!=null&&side!=null&&!plugin.competitionService().hasSide(side.ordinal()))continue;
            String type=side==null?plugin.messages().plain("bedwars.generator-types."+g.type(),Map.of()):plugin.competitionService().bedwars().sideName(side.ordinal());
            var values=new HashMap<String,String>();values.put("type",type);values.put("id",g.id());
            values.put("iron",String.valueOf(remaining(g,Material.IRON_INGOT,settings.ironSeconds(),now)));
            values.put("gold",String.valueOf(remaining(g,Material.GOLD_INGOT,settings.goldSeconds(),now)));
            values.put("diamond",String.valueOf(remaining(g,Material.DIAMOND,settings.diamondSeconds(),now)));
            values.put("emerald",String.valueOf(remaining(g,Material.EMERALD,settings.emeraldSeconds(),now)));
            String state=round==null?"waiting":side==null?g.type():round.level(side.ordinal(),BedWarsRound.Upgrade.FORGE)>=4?"base-emerald":"base";
            String text=plugin.messages().plain("bedwars.generator-hologram.title",values)+"<newline>"+plugin.messages().plain("bedwars.generator-hologram."+state,values);
            var p=g.point();var point=new ArenaPoint(p.world(),p.x(),p.y()+(g.blockAnchored()?1:2),p.z(),0,0);
            labels.add(new GeneratorHolograms.Label(g.id(),point,plugin.messages().miniMessage().deserialize(text)));
        }
        var snapshot=List.copyOf(labels);var arena=plugin.competitionService().arenas().arena();
        for(var player:Bukkit.getOnlinePlayers())SchedulerUtil.runAtEntity(player,()->{
            if(closed||ticket!=displayTicket||!player.isOnline())return;
            var here=player.getLocation();double maximum=(double)settings.generatorHologramRange()*settings.generatorHologramRange();
            var visible=arena==null||!arena.contains(here)?List.<GeneratorHolograms.Label>of():snapshot.stream()
                    .filter(l->l.point().world().equals(here.getWorld().getUID()))
                    .filter(l->{var p=l.point();double x=p.x()-here.getX(),y=p.y()-here.getY(),z=p.z()-here.getZ();return x*x+y*y+z*z<=maximum;}).toList();
            holograms.show(player,visible);
        });
    }
    public void forget(UUID player){if(holograms!=null)holograms.forget(player);}
    public void clear() {
        displayTicket=new Object();last.clear();
        if(holograms!=null)for(var player:Bukkit.getOnlinePlayers())holograms.forget(player.getUniqueId());
    }
    public void close(){closed=true;displayTicket=new Object();last.clear();if(holograms!=null)holograms.close();}
}
