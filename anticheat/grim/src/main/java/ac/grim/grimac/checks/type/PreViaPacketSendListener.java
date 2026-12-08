package ac.grim.grimac.checks.type;

import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketSendEvent;

public interface PreViaPacketSendListener {
    void onPreViaPacketSend(PacketSendEvent event);
}
