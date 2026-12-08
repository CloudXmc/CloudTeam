package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.competition.ArenaDefinition;
import com.cloudxmc.cloudteam.competition.ArenaPoint;
import com.cloudxmc.cloudteam.competition.BedWarsNpcs;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 外来宠物/生物隔离；不杀死或删除宠物，比赛商店NPC保留。 */
public final class CompetitionPetBoundaryListener implements Listener,AutoCloseable {
    private static final class Watch {
        ArenaPoint outside;
        volatile boolean returning;
        volatile SchedulerUtil.Cancelable task;
        volatile SchedulerUtil.Cancelable returnTask;
    }
    private final CloudTeamPlugin plugin;
    private final Map<UUID,Watch> watches=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public CompetitionPetBoundaryListener(CloudTeamPlugin plugin){this.plugin=plugin;}
    private ArenaDefinition arena(){var service=plugin.competitionService();return service==null?null:service.arenas().arena();}
    private boolean inside(Location point){var arena=arena();return arena!=null&&arena.containsXZ(point);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void spawn(CreatureSpawnEvent event){
        if(!closed&&event.getEntity() instanceof Mob&&!BedWarsNpcs.marked(event.getEntity())&&inside(event.getLocation()))event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void teleport(EntityTeleportEvent event){
        if(!closed&&event.getEntity() instanceof Mob&&!BedWarsNpcs.marked(event.getEntity())&&inside(event.getTo()))event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void damage(EntityDamageByEntityEvent event){
        if(!closed&&event.getDamager() instanceof Mob&&event.getEntity() instanceof Player player&&inside(player.getLocation()))event.setCancelled(true);
    }
    /** 调用者必须拥有该Mob，复用现有已加载区块扫描，不额外扫描大圈。 */
    public void track(Mob mob){
        if(closed||BedWarsNpcs.marked(mob))return;
        var arena=arena();var here=mob.getLocation();
        if(arena==null||!near(arena,here))return;
        UUID id=mob.getUniqueId();var watch=new Watch();
        synchronized(watches){if(closed||watches.size()>=2048||watches.putIfAbsent(id,watch)!=null)return;}
        if(!arena.containsXZ(here))watch.outside=ArenaPoint.of(here);
        schedule(mob,id,watch);
    }
    private static boolean near(ArenaDefinition arena,Location here){
        return arena.world().equals(here.getWorld().getUID())&&here.getX()>=arena.minX()-64D&&here.getX()<arena.maxX()+65D
                &&here.getZ()>=arena.minZ()-64D&&here.getZ()<arena.maxZ()+65D;
    }
    private void schedule(Mob mob,UUID id,Watch watch){
        if(closed||watches.get(id)!=watch)return;
        watch.task=SchedulerUtil.runAtEntityDelayedTask(mob,()->{
            if(closed||watches.get(id)!=watch)return;
            var arena=arena();var here=mob.getLocation();
            if(!mob.isValid()||arena==null||!near(arena,here)||BedWarsNpcs.marked(mob)){watches.remove(id,watch);return;}
            if(!arena.containsXZ(here))watch.outside=ArenaPoint.of(here);
            else if(!watch.returning){
                watch.returning=true;
                if(watch.outside!=null)sendOutside(mob,id,watch,watch.outside);
                else findOutside(mob,id,watch,arena,ArenaPoint.of(here));
            }
            schedule(mob,id,watch);
        },()->watches.remove(id,watch),5);
        if(closed||watches.get(id)!=watch)watch.task.cancel();
    }
    private void sendOutside(Mob mob,UUID id,Watch watch,ArenaPoint target){
        if(closed||watches.get(id)!=watch||inside(target.location())){watch.returning=false;return;}
        SchedulerUtil.teleport(mob,target.location()).whenComplete((ok,error)->watch.returning=false);
    }
    private void findOutside(Mob mob,UUID id,Watch watch,ArenaDefinition arena,ArenaPoint from){
        double[] distance={from.x()-arena.minX(),arena.maxX()+1D-from.x(),from.z()-arena.minZ(),arena.maxZ()+1D-from.z()};
        int side=0;for(int i=1;i<4;i++)if(distance[i]<distance[side])side=i;
        double x=side==0?arena.minX()-2D:side==1?arena.maxX()+3D:from.x();
        double z=side==2?arena.minZ()-2D:side==3?arena.maxZ()+3D:from.z();
        var candidate=new ArenaPoint(arena.world(),x,from.y(),z,0,0);
        watch.returnTask=SchedulerUtil.runAtRegionDelayedTask(candidate.location(),()->{
            if(closed||watches.get(id)!=watch){watch.returning=false;return;}
            var here=candidate.location();var world=here.getWorld();
            if(!world.isChunkLoaded(here.getBlockX()>>4,here.getBlockZ()>>4)){watch.returning=false;return;}
            int y=world.getHighestBlockYAt(here.getBlockX(),here.getBlockZ())+1;
            if(y>=world.getMaxHeight()-1){watch.returning=false;return;}
            var target=new ArenaPoint(candidate.world(),x,y,z,0,0);
            watch.returnTask=SchedulerUtil.runAtEntityDelayedTask(mob,()->sendOutside(mob,id,watch,target),()->watches.remove(id,watch),1);
            if(closed||watches.get(id)!=watch)watch.returnTask.cancel();
        },1);
        if(closed||watches.get(id)!=watch)watch.returnTask.cancel();
    }
    @Override public void close(){closed=true;watches.values().forEach(watch->{if(watch.task!=null)watch.task.cancel();if(watch.returnTask!=null)watch.returnTask.cancel();});watches.clear();}
}
