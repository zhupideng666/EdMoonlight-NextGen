package wtf.moonlight.core.ext;

import net.minecraft.network.protocol.Packet;

/** 1.8 NetHandlerPlayClient.sendPacketNoEvent (bypasses PacketEvent). */
public interface ClientPacketListenerExt {
    default void sendPacketNoEvent(Packet<?> packet) {
        throw new AssertionError("ClientPacketListenerMixin not applied");
    }
}
