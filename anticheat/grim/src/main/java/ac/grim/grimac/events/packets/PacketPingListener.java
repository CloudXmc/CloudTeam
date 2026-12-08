package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.event.events.GrimTransactionReceivedEvent;
import ac.grim.grimac.api.event.events.GrimTransactionSendEvent;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.ShortToLongPair;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketListenerAbstract;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketListenerPriority;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketReceiveEvent;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketSendEvent;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.protocol.packettype.PacketType;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPong;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientWindowConfirmation;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPing;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowConfirmation;
import ac.grim.grimac.shaded.jetbrains.annotations.NotNull;

public class PacketPingListener extends PacketListenerAbstract {

    private static final GrimTransactionSendEvent.Channel SEND_CHANNEL = GrimAPI.INSTANCE.getEventBus().get(GrimTransactionSendEvent.class);
    private static final GrimTransactionReceivedEvent.Channel RECEIVED_CHANNEL = GrimAPI.INSTANCE.getEventBus().get(GrimTransactionReceivedEvent.class);

    // Must listen on LOWEST (or maybe low) to stop Tuinity packet limiter from kicking players for transaction/pong spam
    public PacketPingListener() {
        super(PacketListenerPriority.LOWEST);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.WINDOW_CONFIRMATION) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            WrapperPlayClientWindowConfirmation packet = new WrapperPlayClientWindowConfirmation(event);
            onReceiveTransaction(player, event, packet.getActionId());
        } else if (event.getPacketType() == PacketType.Play.Client.PONG) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            WrapperPlayClientPong packet = new WrapperPlayClientPong(event);
            onReceiveTransaction(player, event, packet.getId());
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.WINDOW_CONFIRMATION) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            WrapperPlayServerWindowConfirmation packet = new WrapperPlayServerWindowConfirmation(event);
            onSendTransaction(player, event, packet.getActionId());
        } else if (event.getPacketType() == PacketType.Play.Server.PING) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            WrapperPlayServerPing packet = new WrapperPlayServerPing(event);
            onSendTransaction(player, event, packet.getId());
        }
    }

    private static void onReceiveTransaction(@NotNull GrimPlayer player, @NotNull PacketReceiveEvent event, int id) {
        player.packetStateData.lastTransactionPacketWasValid = false;

        short shortId = (short) id;
        if (id != shortId // we only use the short range
                || id > 0 // we only use negative ids
                || !player.addTransactionResponse(shortId)) return;

        player.packetStateData.lastTransactionPacketWasValid = true;
        boolean shouldCancel = !GrimAPI.INSTANCE.getConfigManager().isDisablePongCancelling();
        if (shouldCancel) {
            // Not needed for vanilla as vanilla ignores this packet, needed for packet limiters
            if (ac.grim.grimac.cloudteam.MatchScope.active(event.getUser())) event.setCancelled(true);
        }
        RECEIVED_CHANNEL.fire(player, id, shouldCancel, event.getTimestamp());
    }

    private static void onSendTransaction(@NotNull GrimPlayer player, @NotNull PacketSendEvent event, int id) {
        player.packetStateData.lastServerTransWasValid = false;

        short shortId = (short) id;
        if (id != shortId // we only use the short range
                || id > 0 // we only use negative ids
                || !player.didWeSendThatTrans.remove(shortId)) return;

        player.packetStateData.lastServerTransWasValid = true;
        player.transactionsSent.add(new ShortToLongPair(shortId, System.nanoTime()));
        if (player.getLastTransactionSent() == 0) {
            player.getPlayerClockAtLeast(); // update clock
        }
        player.lastTransactionSent.getAndIncrement();
        SEND_CHANNEL.fire(player, shortId, event.getTimestamp());
    }
}
