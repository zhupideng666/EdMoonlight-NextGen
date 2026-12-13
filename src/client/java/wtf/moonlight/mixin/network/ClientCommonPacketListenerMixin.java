package wtf.moonlight.mixin.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.ContainerPacketEvent;
import wtf.moonlight.hook.Hooks;
import wtf.moonlight.util.packet.ChunkCenterCache;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerMixin {
  /** Dropped stale packets this session (logged sparingly). */
    private static int ed$dropped;
    @org.spongepowered.asm.mixin.Unique
    private volatile boolean ed$loginSeen;
    private static long ed$lastWarn;
  /** 配置阶段入站包计数（诊断换服卡死，最多打 20 行）。 */
    private static int ed$configIn;

  /** The Pong must be sent before a rejected container transaction can resume. */
    @Inject(method = "handlePing", at = @At("TAIL"))
    private void ed$containerPing(ClientboundPingPacket packet, CallbackInfo ci) {
        Hooks.call(new ContainerPacketEvent(packet));
    }

  /**
  * 换服 / 重新配置之后，上一个服务器残留的 Play 包还会被投递到 Play 监听器上，而这时世界已经被
  * {@code handleConfigurationStart} 清空（level == null）。原版的每个 Play 处理器都假设世界存在
  * （handleRespawn 拿 oldPlayer.level()、handleSetHeldSlot 拿 player.getInventory()……），于是每包一个 NPE，
  * 连锁调用 onPacketError → 断线，客户端又停在"重新配置中…"出不来。
  *
  * <p>Play 阶段才成立的包不能在没有世界时应用，直接丢掉；{@link ClientboundLoginPacket} 是创建世界的那个包，
  * {@link ClientboundStartConfigurationPacket} 是进入配置阶段的包，这两个必须放行。
  * 配置阶段的包走的是 ClientConfigurationPacketListenerImpl，不经过这里（它不是 ClientPacketListener 的子类）。
  *
  * <p>{@link ClientboundSetChunkCacheCenterPacket} 同样会在这里被挡下（它的处理器要拿 {@code this.level}）。
  * 但它决定 {@code ClientChunkCache} 的视野中心，丢了就会把所有区块都当成 "not in the view range" 丢掉，
  * 加载地形永远卡在 100%，所以先把坐标存进 {@link ChunkCenterCache}，新等级建好时补上。
  */
    @Inject(method = "shouldHandleMessage", at = @At("HEAD"), cancellable = true)
    private void ed$dropStalePlayPackets(Packet<?> packet, CallbackInfoReturnable<Boolean> cir) {
        if (!((Object)this instanceof ClientPacketListener)) {
            if (((Object) this) instanceof net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl
                && ed$configIn++ < 20) {
                Client.LOGGER.info("[Net] config packet in: {}", packet.getClass().getSimpleName());
            }
            return;
        }
  // 这里在 Netty 线程上按收包顺序调用：Login 之后主线程还没建好 level，紧随其后的区块/坐标包也会看到 level == null。
  // 只按 level 判断会把新世界的包一起丢掉（进世界卡 100%），所以按连接记住是否已经收到 Login。
        if (packet instanceof ClientboundLoginPacket) {
            this.ed$loginSeen = true;
            return;
        }
        if (packet instanceof ClientboundStartConfigurationPacket) {
            this.ed$loginSeen = false; // 换服：这之后到达的 Play 包都是旧服务器残留
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) return;
  // 通用协议包（KeepAlive/Ping/Disconnect/CustomPayload/资源包/Cookie/Transfer）不需要世界，照常处理
        if (packet.getClass().getPackageName().equals("net.minecraft.network.protocol.common")) return;
  // ed$loginSeen 只在 Netty 线程上有意义（Login 已收到、主线程还没建世界）。主线程按顺序处理：
  // 走到这里 level 仍是 null，说明 Login 还没被处理（例如被别的组件扣住），此时放行的 Play 包必 NPE。
        if (this.ed$loginSeen && !mc.isSameThread()) return;
        if (packet instanceof ClientboundSetChunkCacheCenterPacket centre) {
            ChunkCenterCache.stash(centre.getX(), centre.getZ());
        }
        if (packet instanceof ClientboundRespawnPacket) {
  // 新世界有时是 Respawn，但 handleRespawn 要拿 oldPlayer.level() / this.level，没有世界必 NPE。
  // 这条日志是判断"换服卡死是不是缺了新世界"的关键。
            Client.LOGGER.warn("[Net] dropped a Respawn while no level exists (player={}); the new world cannot be built",
                    Minecraft.getInstance().player != null);
        }
        ed$dropped++;
        if (ed$dropped <= 8) {
            Client.LOGGER.info("[Net] dropped stale play packet {} (protocol={}, no level yet)",
                    packet.getClass().getSimpleName(), ((PacketListener) this).protocol());
        }
        long now = System.currentTimeMillis();
        if (now - ed$lastWarn > 5000L) {
            ed$lastWarn = now;
            Client.LOGGER.info("[Net] dropped {} stale play packet(s) outside the play phase (server switch)", ed$dropped);
        }
        cir.setReturnValue(false);
    }
}
