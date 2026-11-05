package wtf.moonlight.events.packet;

import com.cubk.impl.CancellableEvent;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;

public class PacketEvent extends CancellableEvent {
   private Packet<?> packet;
   private final PacketListener netHandler;
   private final PacketFlow direction;
   private final PacketEvent.State state;

   public PacketEvent(Packet<?> packet, PacketEvent.State state) {
      this(packet, null, null, state);
   }

   public PacketEvent(Packet<?> packet, PacketListener netHandler, PacketFlow direction, PacketEvent.State state) {
      this.packet = packet;
      this.netHandler = netHandler;
      this.direction = direction;
      this.state = state;
   }

   public Packet<?> getPacket() {
      return this.packet;
   }

   public PacketListener getNetHandler() {
      return this.netHandler;
   }

   public PacketFlow getDirection() {
      return this.direction;
   }

   public PacketEvent.State getState() {
      return this.state;
   }

   public void setPacket(Packet<?> packet) {
      this.packet = packet;
   }

   public static enum State {
      INCOMING,
      OUTGOING;
   }
}
