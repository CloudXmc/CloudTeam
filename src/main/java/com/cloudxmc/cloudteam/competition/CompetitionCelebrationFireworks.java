package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.entity.Firework;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 真实烟花实体有独立有限寿命；所有操作由所在Region/Entity执行。 */
final class CompetitionCelebrationFireworks {
    private static final Color[] COLORS={Color.fromRGB(255,211,110),Color.fromRGB(128,222,234),Color.fromRGB(179,136,255)};
    private record Rocket(Firework entity,SchedulerUtil.Cancelable task){ }
    private final Map<UUID,Rocket> rockets=new ConcurrentHashMap<>();
    private final Plugin plugin;
    CompetitionCelebrationFireworks(Plugin plugin){this.plugin=plugin;}
    synchronized void burst(Location point,int index,java.util.function.BooleanSupplier allowed){
        if(!allowed.getAsBoolean()||!plugin.isEnabled()||rockets.size()>=128)return;
        var firework=point.getWorld().spawn(point,Firework.class,rocket->{
            // 生成前就标记，其他监听器不会把它当作玩家的战斗投射物。
            CompetitionCelebrationFireworkGuard.mark(rocket);
            var meta=rocket.getFireworkMeta();
            meta.clearEffects();meta.setPower(0);
            meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL)
                    .withColor(COLORS[Math.floorMod(index,COLORS.length)])
                    .withFade(COLORS[Math.floorMod(index+1,COLORS.length)]).trail(true).flicker(true).build());
            rocket.setFireworkMeta(meta);rocket.setPersistent(false);
            rocket.setVelocity(new Vector(0,0.12,0));rocket.setShotAtAngle(true);
            // 正常在8tick主动展示/移除；原生寿命是异常情况下的有限兜底。
            rocket.setMaxLife(40);
        });
        UUID id=firework.getUniqueId();
        try{
            var task=SchedulerUtil.runAtEntityDelayedTask(firework,()->{
                rockets.remove(id);
                CompetitionCelebrationFireworkGuard.explode(firework);
            },()->rockets.remove(id),8);
            rockets.put(id,new Rocket(firework,task));
        }catch(RuntimeException error){firework.remove();throw error;}
    }
    synchronized void clear(){
        for(var rocket:rockets.values()){
            rocket.task().cancel();
            SchedulerUtil.removeTemporaryEntity(rocket.entity());
        }
        rockets.clear();
    }
}
