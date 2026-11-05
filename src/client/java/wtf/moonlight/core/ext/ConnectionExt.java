package wtf.moonlight.core.ext;

import net.minecraft.network.protocol.Packet;

/** 1.8 NetworkManager.sendPacketNoEvent on {@link net.minecraft.network.Connection} (implemented by ConnectionMixin). */
public interface ConnectionExt {
    /** Set while a packet is sent without PacketEvent (send() is re-entrant through queued flushes on the same thread). */
    ThreadLocal<Boolean> NO_EVENT = ThreadLocal.withInitial(() -> false);

    default void sendPacketNoEvent(Packet<?> packet) {
        throw new AssertionError("ConnectionMixin not applied");
    }
}
