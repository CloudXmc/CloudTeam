package ac.grim.grimac.utils.payload;

import ac.grim.grimac.shaded.com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.PacketWrapper;
import ac.grim.grimac.shaded.jetbrains.annotations.ApiStatus.NonExtendable;
import ac.grim.grimac.shaded.jetbrains.annotations.ApiStatus.OverrideOnly;
import ac.grim.grimac.shaded.jetbrains.annotations.NotNull;

import static ac.grim.grimac.shaded.com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper.buffer;
import static ac.grim.grimac.shaded.com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper.wrappedBuffer;
import static ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.PacketWrapper.createUniversalPacketWrapper;

public interface Payload {
    @NonExtendable
    default byte[] write() {
        Object buffer = buffer();
        write(createUniversalPacketWrapper(buffer));
        return ByteBufHelper.array(buffer);
    }

    @Deprecated
    @OverrideOnly
    void write(PacketWrapper<?> wrapper);

    static @NotNull PacketWrapper<?> wrapper(byte[] data) {
        return createUniversalPacketWrapper(wrappedBuffer(data));
    }
}
