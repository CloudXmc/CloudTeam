package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.*;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** 明确选择床头和床尾，重复点击幂等；只保留在线管理员的坐标快照。 */
public final class BedWarsBedTool implements Listener,AutoCloseable {
    private record Selection(String side,BedWarsLayoutStore.BedBlock head,BedWarsLayoutStore.BedBlock foot) { }
    private static final NamespacedKey MARKER=new NamespacedKey("cloudteam","bedwars-bed-selector");
    private final CloudTeamPlugin plugin;
    private final Map<UUID,Selection> selections=new ConcurrentHashMap<>();
    private SchedulerUtil.Cancelable ticker;
    private volatile boolean closed;
    public BedWarsBedTool(CloudTeamPlugin plugin){this.plugin=plugin;}
    public void give(Player player,String side){
        if(!PermissionUtil.isAdmin(player)||BedWarsSide.from(side)==null)return;
        var service=plugin.competitionService();if(service==null||!service.arenas().canEditSupplies()||service.occupied()){if(service!=null)service.tell(player,"busy");return;}
        if(player.getInventory().firstEmpty()<0){service.tell(player,"inventory-full");return;}
        var tool=new ItemStack(Material.BLAZE_ROD);var meta=tool.getItemMeta();
        meta.displayName(plugin.messages().componentWithoutPrefix("bedwars.bed-tool.name",Map.of("side",service.bedwars().sideName(BedWarsSide.from(side).ordinal()))));
        meta.lore(plugin.messages().list("bedwars.bed-tool.lore").stream().map(plugin.messages().miniMessage()::deserialize).toList());
        meta.getPersistentDataContainer().set(MARKER,PersistentDataType.STRING,side);tool.setItemMeta(meta);player.getInventory().addItem(tool);
        selections.put(player.getUniqueId(),new Selection(side,null,null));
        if(ticker==null)ticker=SchedulerUtil.runAsyncTimer(()->SchedulerUtil.runGlobal(this::particles),20,20);
        service.tell(player,"bedwars.bed-tool-given");
    }
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=false)public void select(PlayerInteractEvent e){
        if(closed||e.getHand()!=EquipmentSlot.HAND||e.getItem()==null||!e.getItem().hasItemMeta())return;
        String side=e.getItem().getItemMeta().getPersistentDataContainer().get(MARKER,PersistentDataType.STRING);if(side==null)return;
        e.setCancelled(true);var p=e.getPlayer();if(!PermissionUtil.isAdmin(p))return;
        var service=plugin.competitionService();if(service==null||!service.arenas().canEditSupplies()||service.occupied()){if(service!=null)service.tell(p,"busy");return;}
        var block=e.getClickedBlock();if(block==null||!(block.getBlockData() instanceof Bed bed))return;
        boolean head=e.getAction()==Action.LEFT_CLICK_BLOCK;if(!head&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        if(head&&bed.getPart()!=Bed.Part.HEAD||!head&&bed.getPart()!=Bed.Part.FOOT){service.tell(p,"bedwars.wrong-bed-part");return;}
        var old=selections.getOrDefault(p.getUniqueId(),new Selection(side,null,null));if(!old.side().equals(side))old=new Selection(side,null,null);
        var data=new BedWarsLayoutStore.BedBlock(ArenaPoint.of(block.getLocation()),block.getBlockData().getAsString());
        var selected=new Selection(side,head?data:old.head(),head?old.foot():data);selections.put(p.getUniqueId(),selected);
        service.tell(p,head?"bedwars.bed-head-selected":"bedwars.bed-foot-selected");
        if(selected.head()!=null&&selected.foot()!=null){
            if(service.bedwars().layout().selectBed(p,side,selected.foot(),selected.head()))service.tell(p,"bedwars.bed-pair-ready");
        }
    }
    private void particles(){if(closed)return;for(UUID id:selections.keySet()){var p=Bukkit.getPlayer(id);if(p==null){selections.remove(id);continue;}
        SchedulerUtil.runAtEntity(p,()->{var s=selections.get(id);if(closed||s==null||!p.isOnline()||!PermissionUtil.isAdmin(p))return;
            var hand=p.getInventory().getItemInMainHand();if(!hand.hasItemMeta()||!hand.getItemMeta().getPersistentDataContainer().has(MARKER,PersistentDataType.STRING))return;
            for(var b:new BedWarsLayoutStore.BedBlock[]{s.head(),s.foot()})if(b!=null&&p.getWorld().getUID().equals(b.point().world())){
                var loc=b.point().location().add(0.5,0.7,0.5);if(loc.distanceSquared(p.getLocation())<=1024)p.spawnParticle(Particle.DUST,loc,6,0.25,0.1,0.25,new Particle.DustOptions(Color.YELLOW,1));
            }
        });
    }}
    @EventHandler public void quit(PlayerQuitEvent e){selections.remove(e.getPlayer().getUniqueId());}
    @Override public void close(){closed=true;if(ticker!=null)ticker.cancel();selections.clear();}
}
