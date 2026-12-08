package ac.grim.grimac.checks.type;

import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketReceiveEvent;

public interface PrePredictionPacketReceiveListener {
    void onPrePredictionPacketReceive(PacketReceiveEvent event);
}
