package ac.grim.grimac.utils.chunks;


import ac.grim.grimac.shaded.com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;

public record Column(int x, int z, BaseChunk[] chunks, long[] sectionKeys, int transaction) {
}
