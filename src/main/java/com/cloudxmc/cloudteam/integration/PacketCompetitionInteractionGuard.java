package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.competition.CompetitionService;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import java.util.function.Supplier;

/** 网络线程只读取 UUID 与并发比赛状态；在原版攻击及音效产生前拦截观战交互。 */
public final class PacketCompetitionInteractionGuard extends PacketListenerAbstract implements AutoCloseable {
    private final Supplier<CompetitionService> currentService;
    private volatile boolean closed;
    private boolean registered;

    public PacketCompetitionInteractionGuard(Supplier<CompetitionService> currentService) {
        super(PacketListenerPriority.HIGHEST);
        this.currentService = currentService;
    }

    public synchronized void start() {
        if (closed || registered) return;
        PacketEvents.getAPI().getEventManager().registerListener(this);
        registered = true;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (closed || event.getUser() == null
                || (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY
                && event.getPacketType() != PacketType.Play.Client.ANIMATION)) return;
        var id = event.getUser().getUUID();
        var service = currentService.get();
        // 普通玩家和正在战斗的玩家原样放行；退出床使用物品交互包，不受此处影响。
        if (id != null && service != null && service.participant(id) && !service.fighting(id))
            event.setCancelled(true);
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (registered) {
            PacketEvents.getAPI().getEventManager().unregisterListener(this);
            registered = false;
        }
    }
}
