package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.config.BedWarsTacticalSettings;
import java.util.concurrent.atomic.AtomicInteger;

/** 单局不可变引用与有界生成额度；不持有玩家、世界、背包。 */
final class BedWarsTacticalSession implements AutoCloseable {
    final CompetitionService service;
    final BedWarsRuntime runtime;
    final BedWarsRound round;
    final ArenaDefinition arena;
    final BedWarsTacticalSettings settings;
    final BedWarsTacticalTasks tasks=new BedWarsTacticalTasks();
    private final AtomicInteger generated=new AtomicInteger();
    private volatile boolean closed;
    BedWarsTacticalSession(CompetitionService service,BedWarsRuntime runtime,BedWarsRound round,BedWarsTacticalSettings settings){
        this.service=service;this.runtime=runtime;this.round=round;this.settings=settings;arena=service.arenas().arena();
    }
    boolean active(){return !closed&&round.open()&&runtime.round()==round&&service.current(round.id())
            &&service.phase()==CompetitionService.Phase.RUNNING&&service.arenas().arena()==arena;}
    boolean reserve(){
        int value=generated.get();
        while(value<settings.generatedBlockLimit()){
            if(generated.compareAndSet(value,value+1))return true;
            value=generated.get();
        }
        return false;
    }
    @Override public void close(){closed=true;tasks.close();}
}
