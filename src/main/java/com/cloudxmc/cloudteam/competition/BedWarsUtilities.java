package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.block.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** 火焰弹左/右键共用冷却；成功生成投射物才扣一件，TNT放置不留下可再次复制的方块。 */
public final class BedWarsUtilities implements Listener {
    public static final NamespacedKey PROJECTILE = new NamespacedKey("cloudteam","bedwars-projectile");
    private final CloudTeamPlugin plugin;
    private final Map<UUID,Long> cooldowns=new ConcurrentHashMap<>();
    public BedWarsUtilities(CloudTeamPlugin plugin){this.plugin=plugin;}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void fireball(PlayerInteractEvent e){
        var service=plugin.competitionService();var p=e.getPlayer();
        if(service==null||!service.fighting(p.getUniqueId())||e.getHand()!=EquipmentSlot.HAND||e.getItem()==null)return;
        String type=e.getItem().getItemMeta().getPersistentDataContainer().get(BedWarsItems.UTILITY,PersistentDataType.STRING);
        boolean leftClick=e.getAction()==Action.LEFT_CLICK_AIR||e.getAction()==Action.LEFT_CLICK_BLOCK;
        boolean rightClick=e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK;
        if(type==null||!Set.of("FIREBALL", "WIND_CHARGE").contains(type)||(!leftClick&&!rightClick))return;
        if("WIND_CHARGE".equals(type)&&rightClick){e.setCancelled(true);return;}
        e.setCancelled(true);
        long now=System.nanoTime();if(now-cooldowns.getOrDefault(p.getUniqueId(),0L)<1_000_000_000L)return;
        cooldowns.put(p.getUniqueId(),now);var round=service.bedwars().round();if(round==null||!round.open())return;
        var location=p.getEyeLocation();var vector=location.getDirection();var origin=location.clone().add(vector.clone().multiply(0.8));
        if(SchedulerUtil.isFolia()&&!Bukkit.isOwnedByCurrentRegion(origin))return;
        Projectile projectile;
        if ("WIND_CHARGE".equals(type)) {
            projectile=origin.getWorld().spawn(origin,org.bukkit.entity.WindCharge.class,charge->{
                charge.getPersistentDataContainer().set(PROJECTILE,PersistentDataType.STRING,round.id().toString());
                charge.setShooter(p);charge.setVelocity(vector.clone().multiply(1.35));
            });
        } else {
            projectile=origin.getWorld().spawn(origin,Fireball.class,f->{
                f.getPersistentDataContainer().set(PROJECTILE,PersistentDataType.STRING,round.id().toString());f.setShooter(p);f.setDirection(vector);f.setVelocity(vector.clone().multiply(1.1));f.setYield(2);f.setIsIncendiary(false);
            });
        }
        if(projectile.isValid()){var hand=p.getInventory().getItemInMainHand();hand.setAmount(hand.getAmount()-1);p.getInventory().setItemInMainHand(hand);p.playSound(p.getLocation(),Sound.ENTITY_BLAZE_SHOOT,0.7f,1);}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void tnt(BlockPlaceEvent e){
        var service=plugin.competitionService();var p=e.getPlayer();
        if(service==null||!service.fighting(p.getUniqueId())||!e.getItemInHand().hasItemMeta()
                ||!"TNT".equals(e.getItemInHand().getItemMeta().getPersistentDataContainer().get(BedWarsItems.UTILITY,PersistentDataType.STRING)))return;
        var round=service.bedwars().round();var arena=service.arenas().arena();var location=e.getBlockPlaced().getLocation();
        e.setCancelled(true);
        if(round==null||!arena.resetContains(location)||location.getBlockY()>Math.min(arena.buildMaxY(),arena.boundary().maxY())||e.getHand()!=EquipmentSlot.HAND)return;
        long now=System.nanoTime();if(now-cooldowns.getOrDefault(p.getUniqueId(),0L)<500_000_000L)return;cooldowns.put(p.getUniqueId(),now);
        // 延后一tick，等取消放置恢复原方块后再生成TNT，避免同一份物品同时成为方块和实体。
        var expected=e.getItemInHand().clone();SchedulerUtil.runAtEntity(p,()->{
            if(!service.fighting(p.getUniqueId())||round!=service.bedwars().round()||!round.open())return;
            var item=p.getInventory().getItemInMainHand();if(!item.isSimilar(expected)||item.getAmount()<1)return;
            if(SchedulerUtil.isFolia()&&!Bukkit.isOwnedByCurrentRegion(location))return;
            var tnt=location.getWorld().spawn(location.clone().add(0.5,0,0.5),TNTPrimed.class,t->{
                t.getPersistentDataContainer().set(PROJECTILE,PersistentDataType.STRING,round.id().toString());t.setSource(p);t.setFuseTicks(60);t.setYield(3);t.setIsIncendiary(false);
            });
            if(tnt.isValid()){item.setAmount(item.getAmount()-1);p.getInventory().setItemInMainHand(item);}
        });
    }
    public static boolean ours(Entity entity,UUID match){return entity!=null&&match!=null&&match.toString().equals(entity.getPersistentDataContainer().get(PROJECTILE,PersistentDataType.STRING));}
    @EventHandler public void quit(PlayerQuitEvent e){cooldowns.remove(e.getPlayer().getUniqueId());}
}
