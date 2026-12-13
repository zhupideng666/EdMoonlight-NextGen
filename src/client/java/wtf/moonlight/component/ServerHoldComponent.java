package wtf.moonlight.component;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Edge 3.0.0 ServerPacketManager: holds "important" incoming game packets (everything that changes what the
 * server can verify about us, including transaction pings) while a module asks for it. Chat, sounds, titles,
 * scoreboard, health, equipment, other entities' movement, damage events and keep-alives still pass.
 *
 * <p>{@link #tick()} runs once per client tick right after TickEvent: it counts held ticks and appends a tick
 * marker, so {@link #releaseOneTick()} can hand over exactly one tick's packets (Edge setActiveEx).
 * Released packets are handled directly; their PacketEvent already fired when they arrived.
 */
public final class ServerHoldComponent {
    private static final Object TICK_MARKER = new Object();
    private static final ConcurrentLinkedQueue<Object> QUEUE = new ConcurrentLinkedQueue<>();
    private static volatile boolean active;
  /** Ticks since the hold started (Edge ServerPacketManager.count). */
    private static volatile int count;

    private ServerHoldComponent() {
    }

  /** Start holding (no-op if already holding). */
    public static void start() {
        active = true;
    }

    public static boolean isActive() {
        return active;
    }

    public static int count() {
        return count;
    }

  /** Netty thread, after PacketEvent INCOMING passed the packet. True = held, the caller drops it. */
    public static boolean offer(Packet<?> packet, PacketListener listener) {
        if (!active || !(listener instanceof ClientPacketListener)) return false;
        if (worldTransition(packet)) {
  // 换服 / 进世界：旧世界扣住的包丢掉并停止扣包，否则 Login 被扣住，客户端永远卡在"重新配置中…"
            clear();
            return false;
        }
        if (!important(packet)) return false;
        QUEUE.add(packet);
        return true;
    }

  /** Main thread delivery used by other queues (Grim Post): event, then hold, then handle. */
    public static void deliver(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) return;
        PacketListener listener = mc.getConnection().getConnection().getPacketListener();
        PacketEvent event = new PacketEvent(packet, listener, PacketFlow.CLIENTBOUND, PacketEvent.State.INCOMING);
        Client.INSTANCE.getEventManager().call(event);
        if (event.isCancelled() || offer(packet, listener)) return;
        handle(packet);
    }

  /** Main thread, no event (Edge sendOrApplyPacket after shouldHandlePacket): hold if holding, else handle. */
    public static void handleOrHold(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) return;
        if (!offer(packet, mc.getConnection().getConnection().getPacketListener())) handle(packet);
    }

  /** Client tick head, after TickEvent. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) {
            clear();
            return;
        }
        if (active) {
            count++;
            QUEUE.add(TICK_MARKER);
        }
    }

  /** Edge performActionImpl / setActive: hand everything over and stop holding. */
    public static void releaseAll() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(ServerHoldComponent::releaseAll);
            return;
        }
        active = false;
        count = 0;
        drain(false);
    }

  /** Edge setActiveEx: hand over packets up to the oldest tick marker; keeps holding. */
    public static void releaseOneTick() {
        if (Minecraft.getInstance().getConnection() == null) {
            clear();
            return;
        }
        if (drain(true)) {
            count = Math.max(0, count - 1);
        } else {
            count = 0;
        }
    }

  /** @return true if a tick marker stopped the drain */
    private static boolean drain(boolean oneTick) {
        Object entry;
        while ((entry = QUEUE.poll()) != null) {
            if (entry == TICK_MARKER) {
                if (oneTick) return true;
                continue;
            }
            if (Minecraft.getInstance().getConnection() == null) {
                clear();
                return false;
            }
            handle((Packet<?>) entry);
        }
        return false;
    }

  /**
  * Packets that start a new world or leave the play phase: never held. Without a world there is no movement
  * packet and no module releasing the hold, so a held Login would never be handled.
  */
    public static boolean worldTransition(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null || mc.player == null
                || packet instanceof ClientboundLoginPacket
                || packet instanceof ClientboundRespawnPacket
                || packet instanceof ClientboundStartConfigurationPacket
                || packet instanceof ClientboundDisconnectPacket;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void handle(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        try {
            PacketListener listener = mc.getConnection().getConnection().getPacketListener();
  // 手动投递绕过了原版的 shouldHandleMessage（换服后旧世界的包会在 level == null 时 NPE）
            if (!listener.shouldHandleMessage(packet)) return;
            ((Packet) packet).handle(listener);
        } catch (RuntimeException e) {
            Client.LOGGER.warn("[ServerHold] failed to handle {}: {}", packet.getClass().getSimpleName(), e.toString());
        }
    }

    public static void clear() {
        active = false;
        count = 0;
        QUEUE.clear();
    }

  /** Edge PacketUtils.isImportantPacket. */
    public static boolean important(Packet<?> packet) {
        if (packet instanceof ClientboundDisconnectPacket || packet instanceof ClientboundStartConfigurationPacket) return false;
        return !(packet instanceof ClientboundPlayerChatPacket)
                && !(packet instanceof ClientboundSetDisplayObjectivePacket)
                && !(packet instanceof ClientboundSetEquipmentPacket)
                && !(packet instanceof ClientboundClearTitlesPacket)
                && !(packet instanceof ClientboundSetTitleTextPacket)
                && !(packet instanceof ClientboundBossEventPacket)
                && !(packet instanceof ClientboundRemoveEntitiesPacket)
                && !(packet instanceof ClientboundSetHealthPacket)
                && !(packet instanceof ClientboundSetObjectivePacket)
                && !(packet instanceof ClientboundResetScorePacket)
                && !(packet instanceof ClientboundSetScorePacket)
                && !(packet instanceof ClientboundSetSubtitleTextPacket)
                && !(packet instanceof ClientboundSetTitlesAnimationPacket)
                && !(packet instanceof ClientboundSoundPacket)
                && !(packet instanceof ClientboundSoundEntityPacket)
                && !(packet instanceof ClientboundRotateHeadPacket)
                && !(packet instanceof ClientboundMoveEntityPacket)
                && !(packet instanceof ClientboundTeleportEntityPacket)
                && !(packet instanceof ClientboundEntityPositionSyncPacket)
                && !(packet instanceof ClientboundKeepAlivePacket)
                && !(packet instanceof ClientboundDamageEventPacket);
    }
}
