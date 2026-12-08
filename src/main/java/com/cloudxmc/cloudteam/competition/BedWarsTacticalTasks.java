package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** 单局Region任务容器；关停会取消所有句柄，旧回调不会进入业务。 */
final class BedWarsTacticalTasks implements AutoCloseable {
    private final Set<Pending> pending = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    private static final class Pending {
        final AtomicBoolean cancelled = new AtomicBoolean();
        final AtomicReference<SchedulerUtil.Cancelable> handle = new AtomicReference<>();
        void bind(SchedulerUtil.Cancelable value) { handle.set(value); if (cancelled.get()) value.cancel(); }
        void cancel() { cancelled.set(true); var value=handle.get(); if(value!=null)value.cancel(); }
    }
    boolean later(ArenaPoint point,long ticks,Runnable action) {
        if(closed)return false;
        var task=new Pending(); pending.add(task);
        if(closed){pending.remove(task);task.cancel();return false;}
        try {
            task.bind(SchedulerUtil.runAtRegionDelayedTask(point.location(),()->{
                pending.remove(task);
                if(!closed&&!task.cancelled.get())action.run();
            },Math.max(1,ticks)));
            if(closed){pending.remove(task);task.cancel();return false;}
            return true;
        } catch(RuntimeException error) { pending.remove(task);task.cancel();return false; }
    }
    @Override public void close(){closed=true;pending.forEach(Pending::cancel);pending.clear();}
}
