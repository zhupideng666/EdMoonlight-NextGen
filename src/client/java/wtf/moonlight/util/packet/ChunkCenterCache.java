package wtf.moonlight.util.packet;

import net.minecraft.client.multiplayer.ClientLevel;
import wtf.moonlight.Client;

/**
 * 区块缓存中心包（{@code ClientboundSetChunkCacheCenterPacket}）的世界切换兜底。
 *
 * <p>换服 / 重配置时，服务端（或 Via 合成的新世界流程）可能在 Login 之前就把中心包发出来。
 * 这时客户端还没有 {@code ClientLevel}，原版 {@code handleSetChunkCacheCenter} 会直接 NPE，
 * 所以 {@link wtf.moonlight.mixin.network.ClientCommonPacketListenerMixin} 把它挡在外面。
 *
 * <p>但中心包一旦真的丢了，新等级的 {@code ClientChunkCache} 就一直停在 (0, 0)：
 * 服务端发来的每一块区块都会以 "Ignoring chunk since it's not in the view range" 被丢弃，
 * 玩家自己所在的那一块永远不到，加载地形界面于是卡在 100%。这里把中心坐标暂存下来，
 * 等新等级建好（{@code Minecraft.setLevel}）后立刻补上，与中心包正常到达时的效果一致。
 */
public final class ChunkCenterCache {
    private static final int UNSET = Integer.MIN_VALUE;

    private static volatile int chunkX = UNSET;
    private static volatile int chunkZ = UNSET;

    private ChunkCenterCache() {
    }

  /** 中心包到达时没有世界：先记住坐标，等新等级建好再补。 */
    public static void stash(int x, int z) {
        chunkX = x;
        chunkZ = z;
    }

  /** 新等级建好后调用；没有暂存值就什么都不做。 */
    public static void applyTo(ClientLevel level) {
        int x = chunkX;
        int z = chunkZ;
        if (level == null || x == UNSET) {
            return;
        }
        chunkX = UNSET;
        chunkZ = UNSET;
        level.getChunkSource().updateViewCenter(x, z);
        Client.LOGGER.info("[Net] chunk cache centre re-applied as {},{} (centre packet arrived before the level)", x, z);
    }

  /** 断开连接 / 换服时丢掉残值。 */
    public static void clear() {
        chunkX = UNSET;
        chunkZ = UNSET;
    }
}
