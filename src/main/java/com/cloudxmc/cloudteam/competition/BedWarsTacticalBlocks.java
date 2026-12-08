package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 道具方块写入与限时租约；只在目标Region操作世界，不覆盖任何现有方块。 */
final class BedWarsTacticalBlocks {
    record Cell(UUID world,int x,int y,int z) {
        static Cell of(ArenaPoint p){return new Cell(p.world(),Location.locToBlock(p.x()),Location.locToBlock(p.y()),Location.locToBlock(p.z()));}
        ArenaPoint point(){return new ArenaPoint(world,x+0.5,y,z+0.5,0,0);}
    }
    private record Lease(UUID token,Material material,BedWarsTacticalSession session) { }
    private final Map<Cell,Lease> leases=new ConcurrentHashMap<>();

    static boolean allowed(BedWarsTacticalSession session,ArenaPoint point){
        var arena=session.arena;
        return session.active()&&arena!=null&&arena.world().equals(point.world())
                &&arena.boundary().contains(point.x(),point.z())
                &&point.y()>=arena.boundary().minY()&&point.y()<=Math.min(arena.boundary().maxY(),arena.buildMaxY())
                &&point.y()>arena.voidY();
    }
    /** 返回true表示本调用实际放置了一个方块；调用者必须已拥有该位置。 */
    boolean place(BedWarsTacticalSession session,Cell cell,Material material,boolean temporary){
        if(!allowed(session,cell.point()))return false;
        Location here=cell.point().location();
        if(SchedulerUtil.isFolia()&&!Bukkit.isOwnedByCurrentRegion(here))return false;
        if(!here.getWorld().isChunkLoaded(cell.x()>>4,cell.z()>>4)||session.runtime.protectedBuild(here))return false;
        var block=here.getBlock();
        if(!block.getType().isAir()||!session.reserve())return false;
        block.setType(material,false);
        session.runtime.placed(block);
        if(temporary){
            var lease=new Lease(UUID.randomUUID(),material,session); leases.put(cell,lease);
            if(!session.tasks.later(cell.point(),session.settings.platformSeconds()*20L,()->expire(cell,lease))){
                expire(cell,lease);return false;
            }
        }
        return true;
    }
    private void expire(Cell cell,Lease expected){
        if(!leases.remove(cell,expected)||!expected.session().active())return;
        var here=cell.point().location();
        if(SchedulerUtil.isFolia()&&!Bukkit.isOwnedByCurrentRegion(here))return;
        if(!here.getWorld().isChunkLoaded(cell.x()>>4,cell.z()>>4))return;
        var block=here.getBlock();
        if(block.getType()==expected.material()&&expected.session().runtime.placed(block,false)){
            expected.session().runtime.placed(block,true);block.setType(Material.AIR,false);
        }
    }
    void bridge(BedWarsTacticalSession session,Cell cell,Material material,UUID owner){
        if(!allowed(session,cell.point()))return;
        Location here=cell.point().location();
        Runnable action=()->{if(session.active()&&session.service.fighting(owner))place(session,cell,material,false);};
        if(!SchedulerUtil.isFolia()||Bukkit.isOwnedByCurrentRegion(here))action.run();
        else session.tasks.later(cell.point(),1,action);
    }
    boolean rescue(Player player,BedWarsTacticalSession session,int side){
        var here=player.getLocation();
        var center=new Cell(here.getWorld().getUID(),here.getBlockX(),here.getBlockY()-2,here.getBlockZ());
        Material material=BedWarsSide.values()[side].wool();
        // 中心与玩家相同XZ，先在当前Entity拥有的Region放置成功，才允许扣除道具。
        if(!place(session,center,material,true))return false;
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            if(dx==0&&dz==0)continue;
            var cell=new Cell(center.world(),center.x()+dx,center.y(),center.z()+dz);
            if(!allowed(session,cell.point()))continue;
            var location=cell.point().location();
            Runnable action=()->{if(session.active())place(session,cell,material,true);};
            if(!SchedulerUtil.isFolia()||Bukkit.isOwnedByCurrentRegion(location))action.run();
            else session.tasks.later(cell.point(),1,action);
        }
        return true;
    }
    /** 原生拆除/替换后使旧租约失效；到期不能删除后来新放置的同材质方块。 */
    void changed(ArenaPoint point){leases.remove(Cell.of(point));}
    void clear(){leases.clear();}
}
