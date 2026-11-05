package wtf.moonlight.util.packet;

import net.minecraft.network.protocol.Packet;
import wtf.moonlight.util.TimerUtil;

public class TimedPacket {
   private final Packet packet;
   private final TimerUtil time;
   private final long millis;

   public TimedPacket(Packet packet) {
      this.packet = packet;
      this.time = new TimerUtil();
      this.millis = System.currentTimeMillis();
   }

   public TimedPacket(Packet packet, long millis) {
      this.packet = packet;
      this.millis = millis;
      this.time = null;
   }

   public Packet getPacket() {
      return this.packet;
   }

   public TimerUtil getCold() {
      return this.getTime();
   }

   public TimerUtil getTime() {
      return this.time;
   }

   public long getMillis() {
      return this.millis;
   }
}
