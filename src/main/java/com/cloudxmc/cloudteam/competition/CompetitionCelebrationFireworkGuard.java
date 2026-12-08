package com.cloudxmc.cloudteam.competition;

import org.bukkit.EntityEffect;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.FireworkExplodeEvent;
import org.bukkit.persistence.PersistentDataType;

/** 庆祝烟花展示原生客户端爆裂；不调用服务端伤害/爆炸逻辑。 */
public final class CompetitionCelebrationFireworkGuard implements Listener {
    private static final NamespacedKey MARKER=new NamespacedKey("cloudteam","celebration_firework");
    static void mark(Firework rocket){rocket.getPersistentDataContainer().set(MARKER,PersistentDataType.BYTE,(byte)1);}
    public static boolean marked(Entity entity){return entity instanceof Firework
            &&entity.getPersistentDataContainer().has(MARKER,PersistentDataType.BYTE);}
    static void explode(Firework rocket){
        if(!rocket.isValid())return;
        try{rocket.playEffect(EntityEffect.FIREWORK_EXPLODE);}finally{rocket.remove();}
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void explosion(FireworkExplodeEvent event){
        if(!marked(event.getEntity()))return;
        event.setCancelled(true);explode(event.getEntity());
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void damage(EntityDamageByEntityEvent event){if(marked(event.getDamager()))event.setCancelled(true);}
}
