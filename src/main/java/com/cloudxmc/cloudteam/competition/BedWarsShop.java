package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.BedWarsShopSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Entity 内完成库存快照交易，队伍强化短锁内提交；拒绝旧菜单、观战购买及远距离购买。 */
public final class BedWarsShop implements Listener {
    private final CloudTeamPlugin plugin;
    private final CompetitionService service;
    private final BedWarsRuntime runtime;
    private volatile BedWarsShopSettings settings;
    private final Map<UUID,Long> lastClick=new ConcurrentHashMap<>();
    private final Set<UUID> open=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    public BedWarsShop(CloudTeamPlugin plugin,CompetitionService service,BedWarsRuntime runtime){this.plugin=plugin;this.service=service;this.runtime=runtime;}
    public void reload(){settings=BedWarsShopSettings.load(plugin);}
    public boolean allowed(Player p,BedWarsShopHolder h){
        var entrant=service.entrant(p.getUniqueId());var round=runtime.round();
        if(closed||round==null||!round.open()||!h.player().equals(p.getUniqueId())||!h.match().equals(round.id())
                ||!service.fighting(p.getUniqueId())||entrant==null)return false;
        var here=p.getLocation();var target=h.npc().point();
        return here.getWorld().getUID().equals(target.world())&&Math.pow(here.getX()-target.x(),2)+Math.pow(here.getY()-target.y(),2)+Math.pow(here.getZ()-target.z(),2)<=36;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void interact(PlayerInteractEntityEvent event){
        var npc=runtime.npcs().shop(event.getRightClicked().getUniqueId());if(npc==null)return;
        event.setCancelled(true);if(event.getHand()!=EquipmentSlot.HAND)return;
        var p=event.getPlayer();var round=runtime.round();if(round==null)return;
        var holder=new BedWarsShopHolder(p.getUniqueId(),round.id(),npc.upgrades(),"blocks",npc);
        if(!allowed(p,holder)){service.tell(p,"bedwars.shop-unavailable");return;}
        SchedulerUtil.runAtEntity(p,()->show(p,holder));
    }
    private void show(Player p,BedWarsShopHolder holder){
        if(!allowed(p,holder)||!p.isOnline()||!p.getItemOnCursor().getType().isAir())return;
        var entrant=service.entrant(p.getUniqueId());if(entrant==null)return;
        var snapshot=settings;
        int teamSide=entrant.side();
        var displayed=new HashMap<Integer,BedWarsShopSettings.Product>();
        var style=holder.upgrades()?snapshot.upgrades():snapshot.goods();
        var inv=Bukkit.createInventory(holder,style.size(),plugin.messages().miniMessage().deserialize(style.title()));holder.inventory(inv);
        var filler=icon(style.filler(),style.fillerName(),style.fillerLore());
        for(int slot=0;slot<style.size();slot++)if(slot<9||slot>=style.size()-9||slot%9==0||slot%9==8)inv.setItem(slot,filler.clone());
        if(holder.upgrades())for(var u:snapshot.upgradeList()){
            int level=runtime.round().level(teamSide,u.kind());
            var lore=new ArrayList<>(u.lore());lore.add("");lore.add(plugin.messages().plain("bedwars.shop.upgrade-level",Map.of("level",String.valueOf(level),"max",String.valueOf(u.costs().size()))));
            lore.add(plugin.messages().plain(level>=u.costs().size()?"bedwars.shop.maxed":"bedwars.shop.price",level>=u.costs().size()?Map.of():Map.of("price",String.valueOf(u.costs().get(level)),"currency",currencyName(Material.DIAMOND))));
            if(level<u.costs().size())lore.add(plugin.messages().plain("bedwars.shop.buy",Map.of()));
            inv.setItem(u.slot(),icon(u.material(),u.name(),lore));
        }else{
            for(var c:snapshot.categories())inv.setItem(c.slot(),icon(c.icon(),c.name(),List.of(plugin.messages().plain(c.id().equals(holder.category())?"bedwars.shop.selected-category":"bedwars.shop.switch-category",Map.of()))));
            var products=snapshot.products().stream().filter(product->product.category().equals(holder.category())).toList();
            var slots=BedWarsMenuLayout.products(products.size());for(int i=0;i<products.size();i++){
                var product=products.get(i);var lore=new ArrayList<>(product.lore());lore.add("");
                lore.add(plugin.messages().plain("bedwars.shop.price",Map.of("price",String.valueOf(product.price()),"currency",currencyName(product.currency()))));
                lore.add(plugin.messages().plain("bedwars.shop.buy",Map.of()));
                displayed.put(slots.get(i),product);
                inv.setItem(slots.get(i),icon(product.material(),product.name(),lore));
            }
        }
        inv.setItem(style.backSlot(),icon(style.back(),style.backName(),style.backLore()));
        inv.setItem(4,icon(style.summary(),style.summaryName(),style.summaryLore()));
        holder.display(snapshot,displayed);
        open.add(p.getUniqueId());p.openInventory(inv);if(style.open()!=null)style.open().play(p);
    }
    private ItemStack icon(Material material,String name,List<String> lore){var item=new ItemStack(material);var meta=item.getItemMeta();
        meta.displayName(plugin.messages().miniMessage().deserialize(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC,false));meta.lore(lore.stream().map(line->plugin.messages().miniMessage().deserialize(line).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC,false)).toList());item.setItemMeta(meta);return item;}
    private String currencyName(Material m){return plugin.messages().plain("bedwars.currencies."+m.name().toLowerCase(Locale.ROOT),Map.of());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void click(InventoryClickEvent event){
        if(!BedWarsShopHolder.isMenu(event.getView().getTopInventory()))return;
        event.setCancelled(true);
        if(!(event.getWhoClicked() instanceof Player p)||!(event.getView().getTopInventory().getHolder() instanceof BedWarsShopHolder h))return;
        if(event.getClickedInventory()!=event.getView().getTopInventory()||(event.getClick()!=ClickType.LEFT&&event.getClick()!=ClickType.RIGHT))return;
        int slot=event.getRawSlot();long now=System.nanoTime();Long last=lastClick.put(p.getUniqueId(),now);
        if(last!=null&&now-last<200_000_000L)return;
        SchedulerUtil.runAtEntity(p,()->{
            if(p.getOpenInventory().getTopInventory().getHolder()!=h||!allowed(p,h))return;
            var snapshot=h.settings();if(snapshot==null)return;
            var style=h.upgrades()?snapshot.upgrades():snapshot.goods();if(style.click()!=null)style.click().play(p);
            if(slot==style.backSlot()){p.closeInventory();return;}
            if(h.upgrades()){
                snapshot.upgradeList().stream().filter(u->u.slot()==slot).findFirst().ifPresent(u->buyUpgrade(p,h,u));
            }else{
                var category=snapshot.categories().stream().filter(c->c.slot()==slot).findFirst();
                if(category.isPresent()){show(p,new BedWarsShopHolder(h.player(),h.match(),false,category.get().id(),h.npc()));return;}
                var product=h.product(slot);if(product!=null)buy(p,h,product);
            }
        });
    }
    private void buy(Player p,BedWarsShopHolder h,BedWarsShopSettings.Product product){
        if(!allowed(p,h))return;var entrant=service.entrant(p.getUniqueId());if(entrant==null)return;
        var round=runtime.round();int teamSide=entrant.side();var inventory=BedWarsItems.copy(p.getInventory().getStorageContents());
        if (product.action().equals("ARMOR") && round.armor(p.getUniqueId()) >= product.armorWeight()) {
            CompetitionSounds.SHOP_ERROR.play(p); service.tell(p,"bedwars.already-purchased"); return;
        }
        if(!BedWarsItems.pay(inventory,product.currency(),product.price(),round.id())){CompetitionSounds.SHOP_ERROR.play(p);service.tell(p,"bedwars.insufficient-resources");return;}
        if(product.action().equals("ARMOR")){
            if(!round.buyArmor(p.getUniqueId(),product.armorWeight())){CompetitionSounds.SHOP_ERROR.play(p);return;}
            p.getInventory().setStorageContents(inventory);BedWarsEquipment.armor(p,product.armorWeight(),teamSide);
        }else{
            var item=productItem(product,teamSide);
            if(!BedWarsItems.add(inventory,item)){CompetitionSounds.SHOP_ERROR.play(p);service.tell(p,"inventory-full");return;}
            p.getInventory().setStorageContents(inventory);
        }
        CompetitionSounds.SHOP_SUCCESS.play(p);
        BedWarsEquipment.refresh(p,round,teamSide);service.tell(p,"bedwars.purchased",Map.of("item",product.name()));
    }
    private ItemStack productItem(BedWarsShopSettings.Product p,int side){
        Material material=p.id().equals("wool")?BedWarsSide.values()[side].wool():p.material();
        var item=new ItemStack(material,p.amount());var meta=item.getItemMeta();
        meta.displayName(plugin.messages().miniMessage().deserialize(p.name()));
        if(material.name().endsWith("_SWORD")||material.name().endsWith("_PICKAXE")||material.name().endsWith("_AXE")||material==Material.BOW||material==Material.CROSSBOW||material==Material.SHIELD||material==Material.SHEARS||material==Material.MACE)meta.setUnbreakable(true);
        if(!p.enchant().isEmpty()){var enchant=Registry.ENCHANTMENT.get(NamespacedKey.minecraft(p.enchant()));if(enchant!=null)meta.addEnchant(enchant,p.enchantLevel(),true);}
        if(Set.of("FIREBALL", "WIND_CHARGE", "TNT", "BRIDGE_EGG", "RESCUE_PLATFORM", "TRACKING_COMPASS").contains(p.action()))
            meta.getPersistentDataContainer().set(BedWarsItems.UTILITY,PersistentDataType.STRING,p.action());
        if(meta instanceof PotionMeta potion&&!p.potion().isEmpty()){
            var effect=Registry.POTION_EFFECT_TYPE.get(NamespacedKey.minecraft(p.potion()));if(effect!=null)potion.addCustomEffect(new PotionEffect(effect,p.potionSeconds()*20,p.potionAmplifier()),true);
        }
        item.setItemMeta(meta);return item;
    }
    private void buyUpgrade(Player p,BedWarsShopHolder h,BedWarsShopSettings.Upgrade u){
        if(!allowed(p,h))return;var entrant=service.entrant(p.getUniqueId());if(entrant==null)return;
        var r=runtime.round();int teamSide=entrant.side();int level=r.level(teamSide,u.kind());if(level>=u.costs().size()){CompetitionSounds.SHOP_ERROR.play(p);service.tell(p,"bedwars.already-purchased");return;}
        var storage=BedWarsItems.copy(p.getInventory().getStorageContents());
        if(!BedWarsItems.pay(storage,Material.DIAMOND,u.costs().get(level),r.id())){CompetitionSounds.SHOP_ERROR.play(p);service.tell(p,"bedwars.insufficient-resources");return;}
        if(!r.buyUpgrade(teamSide,u.kind(),level,()->p.getInventory().setStorageContents(storage))){CompetitionSounds.SHOP_ERROR.play(p);service.tell(p,"bedwars.upgrade-changed");show(p,h);return;}
        CompetitionSounds.SHOP_SUCCESS.play(p);
        service.broadcastToEntrants("bedwars.upgraded",Map.of("side",runtime.sideName(teamSide),"upgrade",u.name(),"level",String.valueOf(level+1)));
        for(var entry:service.entrants.entrySet())if(entry.getValue().side()==teamSide){
            Player member=Bukkit.getPlayer(entry.getKey());if(member!=null)SchedulerUtil.runAtEntity(member,()->{if(runtime.round()==r&&r.open()&&service.fighting(member.getUniqueId()))BedWarsEquipment.refresh(member,r,teamSide);});
        }
        show(p,h);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)public void drag(InventoryDragEvent e){if(BedWarsShopHolder.isMenu(e.getView().getTopInventory()))e.setCancelled(true);}
    @EventHandler public void onClose(InventoryCloseEvent e){if(BedWarsShopHolder.isMenu(e.getInventory()))open.remove(e.getPlayer().getUniqueId());}
    public void forget(UUID id){lastClick.remove(id);open.remove(id);}
    public void clear(){for(UUID id:Set.copyOf(open)){Player p=Bukkit.getPlayer(id);if(p!=null)SchedulerUtil.runAtEntity(p,()->{if(BedWarsShopHolder.isMenu(p.getOpenInventory().getTopInventory()))p.closeInventory();});}open.clear();lastClick.clear();}
    public void close(){closed=true;open.clear();lastClick.clear();}
}
