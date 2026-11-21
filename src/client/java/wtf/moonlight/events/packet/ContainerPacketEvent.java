package wtf.moonlight.events.packet;

import com.cubk.impl.Event;
import net.minecraft.network.protocol.Packet;

/** Container updates and transaction pings, after vanilla handles them on the client thread. */
public record ContainerPacketEvent(Packet<?> packet) implements Event {
}
