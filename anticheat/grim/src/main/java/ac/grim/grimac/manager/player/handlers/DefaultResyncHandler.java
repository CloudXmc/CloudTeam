package ac.grim.grimac.manager.player.handlers;
import ac.grim.grimac.api.handler.ResyncHandler;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.cloudteam.OwnerResync;
/** 使用逐区块所有者调度核对方块；不读取其他 Region 的世界状态。 */
public record DefaultResyncHandler(GrimPlayer player) implements ResyncHandler {
    @Override public void resyncPosition(int x, int y, int z, int sequence) {
        OwnerResync.send(player, x, y, z, x, y, z, sequence);
    }
    @Override public void resync(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        OwnerResync.send(player, minX, minY, minZ, maxX, maxY, maxZ, -1);
    }
}
