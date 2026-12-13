package wtf.moonlight.component;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Edge 3.0.0 "Grim Post": while active, every incoming game packet is held and handled right after this tick's
 * movement packet was sent (LocalPlayerMixin.sendPosition). The client then always answers server transactions
 * (pings) after its movement for the tick, so Grim's post/transaction ordering sees a consistent order.
 *
 * <p>The queue is filled on the netty thread before PacketEvent; PacketEvent INCOMING fires when the packet is
 * handled, like Edge (it posted RECEIVE again on flush). If no movement packet is sent for a tick (passenger,
 * MotionEvent cancelled for a whole tick), the next client tick flushes, so nothing waits more than one tick.
 */
public final class GrimPostComponent {
    private static final ConcurrentLinkedQueue<Packet<?>> QUEUE = new ConcurrentLinkedQueue<>();
    private static volatile boolean active;
    private static boolean flushedThisTick;

    private GrimPostComponent() {
    }

  /** Main thread, every client tick: Disabler decides whether Post is on. Turning off flushes at once. */
    public static void setActive(boolean on) {
        boolean was = active;
        active = on;
        if (was && !on) flush();
    }

    public static boolean isActive() {
        return active;
    }

  /** Netty thread (ConnectionMixin.channelRead0). True = held; the caller must drop the packet. */
    public static boolean offer(Packet<?> packet, PacketListener listener) {
        if (!active || !(listener instanceof ClientPacketListener)) return false;
        if (ServerHoldComponent.worldTransition(packet)) {
  // 换服 / 进世界：没有世界时不会再发移动包，Login 被扣住就永远到不了 handleLogin（卡"重新配置中…"）。
  // 上一个世界扣住的包已经没意义，直接丢掉，不能在新世界上回放。
            QUEUE.clear();
            return false;
        }
        if (wtf.moonlight.module.impl.movement.fly.EdgeGrimFlight.postBlocked()) {
  // Edge: Post pauses on GrimFly's START_FALL_FLYING ticks; what it held is handed over now
            if (!QUEUE.isEmpty()) Minecraft.getInstance().execute(GrimPostComponent::flush);
            return false;
        }
        if (packet instanceof ClientboundDisconnectPacket || packet instanceof ClientboundStartConfigurationPacket) {
  // protocol changes must not wait; hand everything held before them over first, in order
            Minecraft.getInstance().execute(GrimPostComponent::flush);
            return false;
        }
        QUEUE.add(packet);
        return true;
    }

  /** Right after the movement packet (Edge EntityHooks.sendPosition → Disabler.performActionAlt). */
    public static void afterMovement() {
        flushedThisTick = true;
        flush();
    }

  /** Client tick start: a tick without a movement packet still gets its packets. */
    public static void onTick() {
        if (!flushedThisTick && !QUEUE.isEmpty()) flush();
        flushedThisTick = false;
    }

    public static void flush() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(GrimPostComponent::flush);
            return;
        }
        Packet<?> packet;
        while ((packet = QUEUE.poll()) != null) {
            if (mc.getConnection() == null) {
                QUEUE.clear();
                return;
            }
            try {
                ServerHoldComponent.deliver(packet);
            } catch (RuntimeException e) {
                wtf.moonlight.Client.LOGGER.warn("[GrimPost] failed to handle {}: {}", packet.getClass().getSimpleName(), e.toString());
            }
        }
    }

    public static void clear() {
        QUEUE.clear();
    }
}
