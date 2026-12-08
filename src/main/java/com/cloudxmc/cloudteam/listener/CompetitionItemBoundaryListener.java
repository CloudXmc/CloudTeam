package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.competition.BedWarsItems;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.entity.Item;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** 外来掉落物从场外飞入时主动清理；本局生成资源通过独立签名，跨局物品不能合并。 */
public final class CompetitionItemBoundaryListener implements Listener,AutoCloseable {
    private record Watch(long expires,SchedulerUtil.Cancelable task) { }
    private final CloudTeamPlugin plugin;
    private final Map<UUID,Watch> watches=new ConcurrentHashMap<>();
    private volatile boolean closed;
    private final SchedulerUtil.Cancelable cleanup;
    public CompetitionItemBoundaryListener(CloudTeamPlugin plugin){this.plugin=plugin;cleanup=SchedulerUtil.runAsyncTimer(()->{
        long now=System.currentTimeMillis();watches.forEach((id,w)->{if(now>w.expires()&&watches.remove(id,w))w.task().cancel();});
        if(!closed)SchedulerUtil.runGlobal(()->{
            if(closed)return;
            for(var player:org.bukkit.Bukkit.getOnlinePlayers())SchedulerUtil.runAtEntity(player,()->{
                if(closed||!player.isOnline())return;
                var s=plugin.competitionService();var a=s==null?null:s.arenas().arena();var here=player.getLocation();
                if(a==null||!a.world().equals(here.getWorld().getUID())||here.getX()<a.minX()-48||here.getX()>a.maxX()+49
                        ||here.getZ()<a.minZ()-48||here.getZ()>a.maxZ()+49)return;
                int cx=here.getBlockX()>>4,cz=here.getBlockZ()>>4;
                // 只遍历玩家所属、已经加载的附近区块；不加载大圈，也不从 Global 读取实体。
                for(int x=cx-1;x<=cx+1;x++)for(int z=cz-1;z<=cz+1;z++){
                    if(SchedulerUtil.isFolia()&&!org.bukkit.Bukkit.isOwnedByCurrentRegion(here.getWorld(),x,z))continue;
                    if(!here.getWorld().isChunkLoaded(x,z))continue;
                    for(var entity:here.getWorld().getChunkAt(x,z).getEntities()){
                        if(SchedulerUtil.isFolia()&&!org.bukkit.Bukkit.isOwnedByCurrentRegion(entity))continue;
                        if(entity instanceof org.bukkit.entity.Mob mob&&plugin.competitionPetBoundary()!=null)plugin.competitionPetBoundary().track(mob);
                        if (!(entity instanceof Item item)) continue;
                        boolean marked = BedWarsItems.markedDrop(item);
                        boolean inside = a.contains(item.getLocation());
                        if (inside && accepted(item)) continue;
                        if (marked || inside) { item.remove(); continue; }
                        synchronized(watches){if(watches.size()<8192&&!watches.containsKey(item.getUniqueId()))watch(item,System.currentTimeMillis()+310000);}
                    }
                }
            });
        });
    },20,20);}
    private boolean accepted(Item item){var s=plugin.competitionService();var r=s==null?null:s.bedwars().round();return r!=null&&r.open()&&BedWarsItems.drop(item,r.id());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)public void spawn(ItemSpawnEvent event){
        var service=plugin.competitionService();var arena=service==null?null:service.arenas().arena();var item=event.getEntity();
        if (closed || arena == null) return;
        boolean marked = BedWarsItems.markedDrop(item);
        boolean inside = arena.contains(item.getLocation());
        if (marked ? !inside || !accepted(item) : inside) { event.setCancelled(true); return; }
        if (!arena.world().equals(item.getWorld().getUID())) return;
        // 所有同世界新掉落物均可跟踪，不靠客户端移动或拾取触发；记录上限与最长存活期避免泄漏。
        synchronized(watches){if(watches.size()>=8192){
            if (marked) return;
            var l=item.getLocation();if(l.getX()>=arena.minX()-32&&l.getX()<=arena.maxX()+32&&l.getZ()>=arena.minZ()-32&&l.getZ()<=arena.maxZ()+32)event.setCancelled(true);
            return;
        }watch(item,System.currentTimeMillis()+310000);}
    }
    private void watch(Item item,long expires){
        UUID id=item.getUniqueId();if(closed)return;
        var task=SchedulerUtil.runAtEntityDelayedTask(item,()->{
            var service=plugin.competitionService();var arena=service==null?null:service.arenas().arena();
            if(closed||!item.isValid()||System.currentTimeMillis()>expires||arena==null||!arena.world().equals(item.getWorld().getUID())){watches.remove(id);return;}
            boolean inside = arena.contains(item.getLocation());
            if (BedWarsItems.markedDrop(item) ? !inside || !accepted(item) : inside) {
                item.remove(); watches.remove(id); return;
            }
            watch(item,expires);
        },5);
        watches.put(id,new Watch(expires,task));
        if(closed){task.cancel();watches.remove(id);}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)public void merge(ItemMergeEvent event){
        var s=plugin.competitionService();var a=s==null?null:s.arenas().arena();if(a==null)return;
        if(SchedulerUtil.isFolia()&&(!org.bukkit.Bukkit.isOwnedByCurrentRegion(event.getEntity())
                ||!org.bukkit.Bukkit.isOwnedByCurrentRegion(event.getTarget()))){event.setCancelled(true);return;}
        boolean source=a.contains(event.getEntity().getLocation()),target=a.contains(event.getTarget().getLocation());
        if (source || target || BedWarsItems.markedDrop(event.getEntity()) || BedWarsItems.markedDrop(event.getTarget())) {
            if (!source || !target || !accepted(event.getEntity()) || !accepted(event.getTarget())) event.setCancelled(true);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)public void pickup(EntityPickupItemEvent event){
        var item = event.getItem();
        var s = plugin.competitionService(); var a = s == null ? null : s.arenas().arena();
        boolean inside = a != null && a.contains(item.getLocation());
        if (inside && accepted(item)) {
            if (!(event.getEntity() instanceof org.bukkit.entity.Player player) || !s.fighting(player.getUniqueId())) event.setCancelled(true);
        } else if (inside || BedWarsItems.markedDrop(item)) {
            event.setCancelled(true); SchedulerUtil.runAtEntity(item, item::remove);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true) public void hopperPickup(InventoryPickupItemEvent event) {
        var s = plugin.competitionService(); var a = s == null ? null : s.arenas().arena();
        if (BedWarsItems.markedDrop(event.getItem()) || (a != null && a.contains(event.getItem().getLocation()))) event.setCancelled(true);
    }
    @Override public void close(){closed=true;cleanup.cancel();watches.values().forEach(w->w.task().cancel());watches.clear();}
}
