package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.BedWarsTacticalSettings;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 战术道具入口与单局生命周期；方块、飞行轨迹和坐标快照分别交给专类。 */
final class BedWarsTacticalItems implements Listener {
    private record Use(UUID player,String item) { }
    private static final Set<String> ACTIONS=Set.of("BRIDGE_EGG","RESCUE_PLATFORM","TRACKING_COMPASS");
    private final CompetitionService service;
    private final BedWarsTacticalBlocks blocks=new BedWarsTacticalBlocks();
    private final BedWarsBridgeEggs eggs=new BedWarsBridgeEggs(blocks);
    private final BedWarsTrackingCompass tracker=new BedWarsTrackingCompass();
    private final Map<Use,Long> cooldowns=new ConcurrentHashMap<>();
    private volatile BedWarsTacticalSettings settings;
    private volatile BedWarsTacticalSession session;
    private volatile boolean closed;
    BedWarsTacticalItems(CompetitionService service){this.service=service;}
    void load(CloudTeamPlugin plugin){settings=BedWarsTacticalSettings.load(plugin);}
    synchronized void begin(BedWarsRuntime runtime,BedWarsRound round){
        end();if(!closed)session=new BedWarsTacticalSession(service,runtime,round,settings);
    }
    void sample(Player player){var s=session;if(s!=null&&!closed)tracker.sample(player,s);}
    void changed(ArenaPoint point){blocks.changed(point);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void use(PlayerInteractEvent event){
        var item=event.getItem();
        if(item==null||!item.hasItemMeta())return;
        String type=item.getItemMeta().getPersistentDataContainer().get(BedWarsItems.UTILITY,PersistentDataType.STRING);
        if(!ACTIONS.contains(type==null?"":type))return;
        event.setCancelled(true);
        if(closed||event.getHand()!=EquipmentSlot.HAND
                ||(event.getAction()!=Action.RIGHT_CLICK_AIR&&event.getAction()!=Action.RIGHT_CLICK_BLOCK))return;
        var s=session;var player=event.getPlayer();UUID id=player.getUniqueId();
        if(s==null||!s.active()||!service.fighting(id)||s.runtime.stunned(id)!=null)return;
        var entrant=service.entrant(id);if(entrant==null)return;
        var hand=player.getInventory().getItemInMainHand();
        if(hand.getAmount()<1||!hand.isSimilar(item))return;
        var key=new Use(id,type);long now=System.nanoTime();Long until=cooldowns.get(key);
        if(until!=null&&now-until<0){service.tell(player,"bedwars.tactical.cooldown",Map.of("seconds",String.valueOf(Math.max(1,(until-now+999_999_999L)/1_000_000_000L))));return;}
        int seconds;boolean success;
        switch(type){
            case "BRIDGE_EGG"->{
                success=eggs.launch(player,s,entrant.side());seconds=s.settings.bridgeCooldown();
                if(!success)service.tell(player,"bedwars.tactical.bridge-busy");
            }
            case "RESCUE_PLATFORM"->{
                if(player.getVelocity().getY()>=-0.08){service.tell(player,"bedwars.tactical.rescue-falling");return;}
                success=blocks.rescue(player,s,entrant.side());seconds=s.settings.platformCooldown();
                if(!success)service.tell(player,"bedwars.tactical.rescue-blocked");
                else{
                    var velocity=player.getVelocity();if(velocity.getY()<-0.35)velocity.setY(-0.35);
                    player.setVelocity(velocity);player.setFallDistance(0);
                    service.tell(player,"bedwars.tactical.rescued",Map.of("seconds",String.valueOf(s.settings.platformSeconds())));
                }
            }
            default->{success=tracker.use(player,s);seconds=s.settings.trackerCooldown();}
        }
        if(!success)return;
        cooldowns.put(key,now+seconds*1_000_000_000L);
        if(!type.equals("TRACKING_COMPASS")){
            hand.setAmount(hand.getAmount()-1);player.getInventory().setItemInMainHand(hand);
        }
        player.playSound(player.getLocation(),type.equals("BRIDGE_EGG")?Sound.ENTITY_EGG_THROW:
                type.equals("RESCUE_PLATFORM")?Sound.BLOCK_SLIME_BLOCK_PLACE:Sound.BLOCK_NOTE_BLOCK_CHIME,0.6f,1.2f);
    }
    @EventHandler public void quit(PlayerQuitEvent event){forget(event.getPlayer().getUniqueId());}
    private void forget(UUID id){eggs.forget(id);tracker.forget(id);cooldowns.keySet().removeIf(key->key.player().equals(id));}
    synchronized void end(){
        var s=session;session=null;if(s!=null)s.close();eggs.clear();blocks.clear();tracker.clear();cooldowns.clear();
    }
    synchronized void close(){closed=true;end();HandlerList.unregisterAll(this);}
}
