package com.cloudxmc.cloudteam.integration;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.entity.Player;

/** 1.21.11虚拟TextDisplay：无服务端实体，无碰撞，透明背景、文字阴影、朝向观察者。 */
public final class PacketGeneratorHolograms implements GeneratorHolograms {
    private static final AtomicInteger IDS=new AtomicInteger(-2_000_000_000);
    private record Shown(int entity,Label label) { }
    private final Map<UUID,Map<String,Shown>> viewers=new ConcurrentHashMap<>();
    private volatile boolean closed;
    @Override public synchronized void show(Player player,Collection<Label> labels){
        if(closed||!player.isOnline()||!PacketEvents.getAPI().isInitialized())return;
        var shown=viewers.computeIfAbsent(player.getUniqueId(),ignored->new HashMap<>());
        var wanted=new HashSet<String>();var manager=PacketEvents.getAPI().getPlayerManager();
        for(var label:labels){
            wanted.add(label.id());var old=shown.get(label.id());
            if(old!=null&&!old.label().point().equals(label.point())){
                manager.sendPacket(player,new WrapperPlayServerDestroyEntities(old.entity()));shown.remove(label.id());old=null;
            }
            if(old==null){
                int id=IDS.getAndIncrement();var p=label.point();
                manager.sendPacket(player,new WrapperPlayServerSpawnEntity(id,Optional.of(UUID.randomUUID()),EntityTypes.TEXT_DISPLAY,
                        new Vector3d(p.x(),p.y(),p.z()),0,0,0,0,Optional.empty()));
                manager.sendPacket(player,new WrapperPlayServerEntityMetadata(id,List.of(
                        new EntityData<>(5,EntityDataTypes.BOOLEAN,true),new EntityData<>(15,EntityDataTypes.BYTE,(byte)3),
                        new EntityData<>(23,EntityDataTypes.ADV_COMPONENT,label.text()),new EntityData<>(24,EntityDataTypes.INT,240),
                        new EntityData<>(25,EntityDataTypes.INT,0),new EntityData<>(26,EntityDataTypes.BYTE,(byte)-1),
                        new EntityData<>(27,EntityDataTypes.BYTE,(byte)1))));
                shown.put(label.id(),new Shown(id,label));
            }else if(!old.label().text().equals(label.text())){
                manager.sendPacket(player,new WrapperPlayServerEntityMetadata(old.entity(),List.of(new EntityData<>(23,EntityDataTypes.ADV_COMPONENT,label.text()))));
                shown.put(label.id(),new Shown(old.entity(),label));
            }
        }
        var it=shown.entrySet().iterator();while(it.hasNext()){
            var entry=it.next();if(!wanted.contains(entry.getKey())){
                manager.sendPacket(player,new WrapperPlayServerDestroyEntities(entry.getValue().entity()));it.remove();
            }
        }
        if(shown.isEmpty())viewers.remove(player.getUniqueId());
    }
    @Override public synchronized void forget(UUID id){
        var shown=viewers.remove(id);if(shown==null)return;
        var protocol=PacketEvents.getAPI().getProtocolManager();Object channel=protocol.getChannel(id);
        if(channel!=null)protocol.sendPacket(channel,new WrapperPlayServerDestroyEntities(shown.values().stream().mapToInt(Shown::entity).toArray()));
    }
    @Override public synchronized void close(){closed=true;for(UUID id:Set.copyOf(viewers.keySet()))forget(id);viewers.clear();}
}
