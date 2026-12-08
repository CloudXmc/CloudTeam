package com.cloudxmc.cloudteam.competition;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.CompassMeta;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 目标坐标只在目标自身Entity采样；使用者只读取带比赛UUID的短期不可变快照。 */
final class BedWarsTrackingCompass {
    record Target(UUID id,UUID match,ArenaPoint point,String name,long time) { }
    private final Map<UUID,Target> positions=new ConcurrentHashMap<>();
    void sample(Player player,BedWarsTacticalSession session){
        if(session.active()&&session.service.fighting(player.getUniqueId()))positions.put(player.getUniqueId(),
                new Target(player.getUniqueId(),session.round.id(),ArenaPoint.of(player.getLocation()),player.getName(),System.currentTimeMillis()));
    }
    Target nearest(UUID user,ArenaPoint origin,BedWarsTacticalSession session,long now){
        return positions.values().stream().filter(target->!target.id().equals(user)&&target.match().equals(session.round.id())
                &&now>=target.time()&&now-target.time()<=3000&&target.point().world().equals(origin.world())
                &&session.service.fighting(target.id())&&!session.service.sameSide(user,target.id()))
                .min(Comparator.comparingDouble(target->distanceSquared(origin,target.point()))).orElse(null);
    }
    static double distanceSquared(ArenaPoint a,ArenaPoint b){double x=a.x()-b.x(),y=a.y()-b.y(),z=a.z()-b.z();return x*x+y*y+z*z;}
    boolean use(Player player,BedWarsTacticalSession session){
        var origin=ArenaPoint.of(player.getLocation());var target=nearest(player.getUniqueId(),origin,session,System.currentTimeMillis());
        if(target==null){session.service.tell(player,"bedwars.tactical.no-target");return false;}
        var hand=player.getInventory().getItemInMainHand().clone();
        if(!(hand.getItemMeta() instanceof CompassMeta meta))return false;
        // 只构造同世界坐标，不访问目标Region方块，也不修改玩家的全局CompassTarget。
        meta.setLodestone(new Location(player.getWorld(),target.point().x(),target.point().y(),target.point().z()));
        meta.setLodestoneTracked(false);hand.setItemMeta(meta);player.getInventory().setItemInMainHand(hand);
        session.service.tell(player,"bedwars.tactical.tracking",Map.of("player",target.name(),"distance",
                String.valueOf((int)Math.ceil(Math.sqrt(distanceSquared(origin,target.point()))))));
        return true;
    }
    void forget(UUID id){positions.remove(id);}
    void clear(){positions.clear();}
}
