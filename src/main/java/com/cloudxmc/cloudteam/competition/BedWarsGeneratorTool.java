package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

/** 资源点选择器不保存玩家或方块引用；右键提交不可变坐标到现有异步设置存储。 */
public final class BedWarsGeneratorTool implements Listener {
    private static final NamespacedKey MARKER=new NamespacedKey("cloudteam","generator-selector");
    private final CloudTeamPlugin plugin;
    public BedWarsGeneratorTool(CloudTeamPlugin plugin){this.plugin=plugin;}
    public void give(Player player,String type,String id){
        var service=plugin.competitionService();
        if(!PermissionUtil.isAdmin(player)||service==null)return;
        if(service.restricted(player.getUniqueId())||service.occupied()||!service.arenas().canEditSupplies()){service.tell(player,"busy");return;}
        if(player.getInventory().firstEmpty()<0){service.tell(player,"inventory-full");return;}
        var item=new ItemStack(Material.COMPASS);var meta=item.getItemMeta();
        String name=BedWarsSide.from(type)==null?plugin.messages().plain("bedwars.generator-types."+type,Map.of()):service.bedwars().sideName(BedWarsSide.from(type).ordinal());
        meta.displayName(plugin.messages().componentWithoutPrefix("bedwars.generator-tool.name",Map.of("type",name,"id",id)));
        meta.lore(plugin.messages().list("bedwars.generator-tool.lore").stream().map(plugin.messages().miniMessage()::deserialize).toList());
        meta.getPersistentDataContainer().set(MARKER,PersistentDataType.STRING,type+"|"+id);item.setItemMeta(meta);player.getInventory().addItem(item);
        service.tell(player,"bedwars.generator-tool-given");
    }
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=false)
    public void select(PlayerInteractEvent event){
        if(event.getItem()==null||!event.getItem().hasItemMeta())return;
        String data=event.getItem().getItemMeta().getPersistentDataContainer().get(MARKER,PersistentDataType.STRING);
        if(data==null)return;event.setCancelled(true);
        if(event.getHand()!=EquipmentSlot.HAND||event.getAction()!=Action.RIGHT_CLICK_BLOCK||event.getClickedBlock()==null)return;
        var player=event.getPlayer();var service=plugin.competitionService();
        if(!PermissionUtil.isAdmin(player)||service==null||service.restricted(player.getUniqueId()))return;
        String[] parts=data.split("\\|",-1);if(parts.length!=2)return;
        service.bedwars().layout().selectGeneratorBlock(player,parts[0],parts[1],event.getClickedBlock());
    }
}
