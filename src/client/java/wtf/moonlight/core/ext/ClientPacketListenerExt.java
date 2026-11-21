package wtf.moonlight.core.ext;

import net.minecraft.network.protocol.Packet;

/** 1.8 NetHandlerPlayClient.sendPacketNoEvent (bypasses PacketEvent). */
public interface ClientPacketListenerExt {
    /** Size of the last full player inventory from this server, or -1 before it is synchronized. */
    default int edPlayerInventorySlots() {
        return -1;
    }

    default void sendPacketNoEvent(Packet<?> packet) {
        throw new AssertionError("ClientPacketListenerMixin not applied");
    }
}
