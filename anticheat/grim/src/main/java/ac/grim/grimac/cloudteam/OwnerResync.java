package ac.grim.grimac.cloudteam;
import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.util.Vector3i;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerAcknowledgeBlockChanges;
/** 每个区块分别在所有者线程采样，再把协议数据交回 Netty；不跨区读取方块。 */
public final class OwnerResync {
    private OwnerResync() { }
    public static void send(GrimPlayer player, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int sequence) {
        if (player.cloudTeamDisabled() || player.platformPlayer == null) return;
        var world = player.platformPlayer.getWorld();
        if (world == null) return;
        int lower = Math.max(minY, player.compensatedWorld.getMinHeight());
        int upper = Math.min(maxY, player.compensatedWorld.getMaxHeight() - 1);
        if (maxX - minX > 16 || maxZ - minZ > 16 || upper - lower > 16) return;
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
            if (!player.compensatedWorld.isChunkLoaded(cx, cz)) continue;
            final int chunkX = cx, chunkZ = cz;
            GrimAPI.INSTANCE.getScheduler().getRegionScheduler().execute(GrimAPI.INSTANCE.getGrimPlugin(), world, cx, cz, () -> {
                if (player.cloudTeamDisabled() || !world.isChunkLoaded(chunkX, chunkZ)) return;
                var chunk = world.getChunkAt(chunkX, chunkZ);
                var packets = new java.util.ArrayList<WrapperPlayServerBlockChange>();
                for (int x = Math.max(minX, chunkX << 4); x <= Math.min(maxX, (chunkX << 4) + 15); x++)
                    for (int z = Math.max(minZ, chunkZ << 4); z <= Math.min(maxZ, (chunkZ << 4) + 15); z++)
                        for (int y = lower; y <= upper; y++)
                            packets.add(new WrapperPlayServerBlockChange(new Vector3i(x, y, z), chunk.getBlockID(x & 15, y, z & 15)));
                player.runSafely(() -> {
                    if (player.cloudTeamDisabled() || player.platformPlayer.getWorld() != world) return;
                    packets.forEach(player.user::sendPacket);
                    if (sequence >= 0) player.user.sendPacket(new WrapperPlayServerAcknowledgeBlockChanges(sequence));
                });
            });
        }
    }
}
