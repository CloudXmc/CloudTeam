package ac.grim.grimac.manager.init.stop;

import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.PacketEvents;

public class TerminatePacketEvents implements StoppableInitable {
    @Override
    public void stop() {
        LogUtil.info("Terminating PacketEvents...");
        PacketEvents.getAPI().terminate();
    }
}
