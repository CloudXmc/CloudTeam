package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.BedWarsFireballSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.persistence.PersistentDataType;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** 爆炸击退独立于伤害是否取消，保留无自伤、队友保护与原生地图爆炸过滤。 */
final class BedWarsFireballBlast implements Listener,AutoCloseable {
    private static final NamespacedKey APPLIED=new NamespacedKey("cloudteam","bedwars-fireball-blast");
    private record Blast(ArenaPoint center,UUID shooter,double dx,double dz,BedWarsRound round,
                         BedWarsFireballSettings settings,long epoch) { }
    private static final class Pending {
        final AtomicReference<SchedulerUtil.Cancelable> handle=new AtomicReference<>();
        volatile boolean cancelled;
        void cancel(){cancelled=true;var value=handle.get();if(value!=null)value.cancel();}
        void bind(SchedulerUtil.Cancelable value){handle.set(value);if(cancelled)value.cancel();}
    }
    private final CompetitionService service;
    private final BedWarsRuntime runtime;
    private final Set<Pending> pending=ConcurrentHashMap.newKeySet();
    private final AtomicLong epoch=new AtomicLong();
    private volatile BedWarsFireballSettings settings;
    private volatile boolean closed;
    BedWarsFireballBlast(CompetitionService service,BedWarsRuntime runtime){this.service=service;this.runtime=runtime;}
    void load(CloudTeamPlugin plugin){settings=BedWarsFireballSettings.load(plugin);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void prime(ExplosionPrimeEvent event){
        if(closed||!(event.getEntity() instanceof Fireball fireball))return;
        var round=runtime.round();var config=settings;var arena=service.arenas().arena();
        if(config==null||round==null||!round.open()||arena==null||service.phase()!=CompetitionService.Phase.RUNNING
                ||!BedWarsUtilities.ours(fireball,round.id())||!arena.combatContains(fireball.getLocation())
                ||!(fireball.getShooter() instanceof Player shooter)||!service.fighting(shooter.getUniqueId()))return;
        var data=fireball.getPersistentDataContainer();if(data.has(APPLIED,PersistentDataType.BYTE))return;
        data.set(APPLIED,PersistentDataType.BYTE,(byte)1);
        var direction=fireball.getVelocity();
        var blast=new Blast(ArenaPoint.of(fireball.getLocation()),shooter.getUniqueId(),direction.getX(),direction.getZ(),round,config,epoch.get());
        // Bukkit玩家注册表只获取实体句柄，位置、状态和速度全部交回玩家自身Entity读取。
        for(UUID id:Set.copyOf(service.entrants.keySet())){
            Player player=Bukkit.getPlayer(id);if(player==null)continue;
            var task=new Pending();
            synchronized(pending){if(closed||pending.size()>=1024)break;pending.add(task);}
            try{
                task.bind(SchedulerUtil.runAtEntityDelayedTask(player,()->{
                    pending.remove(task);if(!task.cancelled)apply(player,blast);
                },()->pending.remove(task),1));
                if(closed||epoch.get()!=blast.epoch()){pending.remove(task);task.cancel();}
            }catch(RuntimeException error){pending.remove(task);task.cancel();}
        }
    }
    private void apply(Player player,Blast blast){
        UUID id=player.getUniqueId();
        if(closed||epoch.get()!=blast.epoch()||runtime.round()!=blast.round()||!blast.round().open()
                ||!service.current(blast.round().id())||!player.isOnline()||player.isDead()||!service.fighting(id)
                ||!service.fighting(blast.shooter())||runtime.protectedNow(id)||service.players().restoring(id)
                ||(!id.equals(blast.shooter())&&service.sameSide(id,blast.shooter())))return;
        var here=player.getLocation();var arena=service.arenas().arena();
        if(arena==null||!arena.combatContains(here))return;
        var velocity=BedWarsBlastImpulse.velocity(blast.center(),ArenaPoint.of(here),blast.dx(),blast.dz(),blast.settings());
        if(velocity==null||velocity.lengthSquared()<0.0001||!exposed(player,blast.center()))return;
        // 不叠加当前速度：原生爆炸可能已给敌人击退，覆盖为本次有界速度防双倍弹飞。
        player.setVelocity(velocity);
        if(!id.equals(blast.shooter()))service.rememberDamage(id,blast.shooter());
    }
    /** 短距离遮挡线仅访问当前拥有且已加载的方块，不跨Region使用世界射线API。 */
    private static boolean exposed(Player player,ArenaPoint center){
        var here=player.getLocation().add(0,0.5,0);var world=here.getWorld();
        double dx=center.x()-here.getX(),dy=center.y()-here.getY(),dz=center.z()-here.getZ();
        int steps=Math.max(1,(int)Math.ceil(Math.sqrt(dx*dx+dy*dy+dz*dz)*4));
        for(int step=1;step<steps;step++){
            var point=here.clone().add(dx*step/steps,dy*step/steps,dz*step/steps);
            if((SchedulerUtil.isFolia()&&!Bukkit.isOwnedByCurrentRegion(point))
                    ||!world.isChunkLoaded(point.getBlockX()>>4,point.getBlockZ()>>4)||!point.getBlock().isPassable())return false;
        }
        return true;
    }
    void end(){epoch.incrementAndGet();pending.forEach(Pending::cancel);pending.clear();}
    @Override public void close(){closed=true;end();HandlerList.unregisterAll(this);}
}
