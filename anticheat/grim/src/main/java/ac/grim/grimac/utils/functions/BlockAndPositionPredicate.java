package ac.grim.grimac.utils.functions;

import ac.grim.grimac.shaded.com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import ac.grim.grimac.shaded.jetbrains.annotations.NotNull;

@FunctionalInterface
public interface BlockAndPositionPredicate {
    boolean test(@NotNull WrappedBlockState block, int x, int y, int z);
}
