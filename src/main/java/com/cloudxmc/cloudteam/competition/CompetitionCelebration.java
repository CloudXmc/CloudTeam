package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CompetitionCelebrationSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/** Global推进庆祝倒计时；获胜玩家快照交回坐标Region生成真实烟花，关停不延迟恢复。 */
final class CompetitionCelebration implements AutoCloseable {
    private static final class Session {
        final UUID match;final UUID winner;final long until;final Runnable after;final CompetitionCelebrationSettings settings;
        long lastBurst;int index;
        Session(UUID match,UUID winner,long now,Runnable after,CompetitionCelebrationSettings settings){
            this.match=match;this.winner=winner;this.until=now+settings.seconds()*1000L;this.lastBurst=now-1000;this.after=after;this.settings=settings;
        }
    }
    private static final class Pending {
        final AtomicReference<SchedulerUtil.Cancelable> handle=new AtomicReference<>();
        volatile boolean cancelled;
        void bind(SchedulerUtil.Cancelable value){handle.set(value);if(cancelled)value.cancel();}
        void cancel(){cancelled=true;var value=handle.get();if(value!=null)value.cancel();}
    }
    private final CompetitionService service;
    private final Set<Pending> pending=ConcurrentHashMap.newKeySet();
    private volatile CompetitionCelebrationSettings settings=new CompetitionCelebrationSettings(10,true);
    private volatile CompetitionCelebrationFireworks fireworks;
    private volatile Session session;
    private volatile boolean closed;
    CompetitionCelebration(CompetitionService service){this.service=service;}
    void load(CloudTeamPlugin plugin){settings=CompetitionCelebrationSettings.load(plugin);if(fireworks==null)fireworks=new CompetitionCelebrationFireworks(plugin);}
    int seconds(){return settings.seconds();}
    void begin(UUID match,UUID winner,long now,Runnable after){
        cancel();
        if(closed)return;
        var snapshot=settings;
        if(snapshot.seconds()==0){after.run();return;}
        session=new Session(match,winner,now,after,snapshot);tick(now);
    }
    void tick(long now){
        var current=session;
        if(closed||current==null)return;
        if(!service.current(current.match)||service.phase()!=CompetitionService.Phase.CELEBRATING){cancel();return;}
        if(now>=current.until){complete();return;}
        if(current.winner==null||!current.settings.fireworks()||now-current.lastBurst<1000)return;
        current.lastBurst=now;int index=current.index++;
        for(UUID id:Set.copyOf(service.entrants.keySet())){
            var entrant=service.entrants.get(id);
            if(entrant==null||!current.winner.equals(entrant.team()))continue;
            Player player=Bukkit.getPlayer(id);if(player==null)continue;
            var task=new Pending();
            synchronized(pending){if(closed||pending.size()>=128)break;pending.add(task);}
            try{
                task.bind(SchedulerUtil.runAtEntityDelayedTask(player,()->{
                    pending.remove(task);
                    if(task.cancelled||closed||session!=current||!service.current(current.match)
                            ||service.phase()!=CompetitionService.Phase.CELEBRATING||!service.participant(id)
                            ||!player.isOnline()||player.isDead()||service.players().restoring(id))return;
                    var entrantNow=service.entrants.get(id);
                    if(entrantNow==null||!current.winner.equals(entrantNow.team()))return;
                    var arena=service.arenas().arena();
                    var point=player.getLocation().clone();
                    if(arena==null||!arena.contains(point))return;
                    double angle=index*2.399963229728653;
                    point.add(Math.cos(angle)*1.25,1.3,Math.sin(angle)*1.25);
                    if(!arena.contains(point))return;
                    scheduleBurst(current,point,index);
                },()->pending.remove(task),1));
                if(closed||session!=current){pending.remove(task);task.cancel();}
            }catch(RuntimeException error){pending.remove(task);task.cancel();}
        }
    }
    /** 偏移后的烟花坐标可能属于另一Region，禁止沿用玩家线程直接生成。 */
    private void scheduleBurst(Session current,org.bukkit.Location point,int index){
        var task=new Pending();
        synchronized(pending){if(closed||session!=current||pending.size()>=128)return;pending.add(task);}
        try{
            task.bind(SchedulerUtil.runAtRegionDelayedTask(point,()->{
                pending.remove(task);
                if(task.cancelled||closed||session!=current||!service.current(current.match)
                        ||service.phase()!=CompetitionService.Phase.CELEBRATING)return;
                if(fireworks!=null)fireworks.burst(point,index,()->!closed&&session==current&&service.current(current.match)
                        &&service.phase()==CompetitionService.Phase.CELEBRATING);
            },1));
            if(closed||session!=current){pending.remove(task);task.cancel();}
        }catch(RuntimeException error){pending.remove(task);task.cancel();}
    }
    /** 正常到时或配置重载提前结束庆祝，仅执行一次既有恢复流程。调用者为Global。 */
    void complete(){
        var current=session;cancel();
        if(!closed&&current!=null&&service.current(current.match))current.after.run();
    }
    void cancel(){session=null;pending.forEach(Pending::cancel);pending.clear();if(fireworks!=null)fireworks.clear();}
    @Override public void close(){closed=true;cancel();}
}
