package com.cloudxmc.cloudteam.competition;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 有界飞行轨迹，不创建服务端投射物实体；轨迹与方块分别在所属Region处理。 */
final class BedWarsBridgeEggs {
    private record Flight(UUID owner,int side,ArenaPoint origin,double dx,double dy,double dz,
                          BedWarsTacticalSession session,Set<BedWarsTacticalBlocks.Cell> visited) {
        ArenaPoint at(int tick){return new ArenaPoint(origin.world(),origin.x()+dx*tick,origin.y()+dy*tick,origin.z()+dz*tick,0,0);}
    }
    private final Map<UUID,Flight> flights=new ConcurrentHashMap<>();
    private final BedWarsTacticalBlocks blocks;
    BedWarsBridgeEggs(BedWarsTacticalBlocks blocks){this.blocks=blocks;}
    synchronized boolean launch(Player player,BedWarsTacticalSession session,int side){
        if(!session.active()||flights.size()>=session.settings.bridgeFlights())return false;
        var eye=player.getEyeLocation(); var direction=eye.getDirection();
        direction.setY(Math.clamp(direction.getY(),-0.2,0.35)).normalize().multiply(0.8);
        var flight=new Flight(player.getUniqueId(),side,ArenaPoint.of(eye),direction.getX(),direction.getY(),direction.getZ(),session,ConcurrentHashMap.newKeySet());
        if(flights.putIfAbsent(flight.owner(),flight)!=null)return false;
        if(!session.tasks.later(flight.origin(),1,()->step(flight,0))){flights.remove(flight.owner(),flight);return false;}
        return true;
    }
    private void step(Flight flight,int tick){
        var s=flight.session();var position=flight.at(tick);
        var entrant=s.service.entrant(flight.owner());
        if(flights.get(flight.owner())!=flight||!s.active()||!s.service.fighting(flight.owner())
                ||entrant==null||entrant.side()!=flight.side()||tick*0.8>s.settings.bridgeDistance()){
            flights.remove(flight.owner(),flight);return;
        }
        Location here=position.location();
        if(!s.arena.combatContains(here)||!here.getWorld().isChunkLoaded(here.getBlockX()>>4,here.getBlockZ()>>4)
                ||!here.getBlock().isPassable()){
            flights.remove(flight.owner(),flight);return;
        }
        here.getWorld().spawnParticle(Particle.ITEM,here,1,0,0,0,0,new ItemStack(Material.EGG));
        var center=BedWarsTacticalBlocks.Cell.of(new ArenaPoint(position.world(),position.x(),position.y()-2,position.z(),0,0));
        boolean alongX=Math.abs(flight.dx())>=Math.abs(flight.dz());
        for(int offset=-1;offset<=1;offset++){
            var cell=new BedWarsTacticalBlocks.Cell(center.world(),center.x()+(alongX?0:offset),center.y(),center.z()+(alongX?offset:0));
            if(flight.visited().add(cell))blocks.bridge(s,cell,BedWarsSide.values()[flight.side()].wool(),flight.owner());
        }
        if(!s.tasks.later(flight.at(tick+1),1,()->step(flight,tick+1)))flights.remove(flight.owner(),flight);
    }
    void forget(UUID id){flights.remove(id);}
    synchronized void clear(){flights.clear();}
}
