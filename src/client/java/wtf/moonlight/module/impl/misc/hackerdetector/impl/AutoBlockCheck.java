// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;

public class AutoBlockCheck extends Check {
   private int blockingTime;

   @Override
   public String getName() {
      return "Auto Block";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
   }

   @Override
   public void onUpdate(Player player) {
      if (player.isBlocking()) {
         this.blockingTime++;
      } else {
         this.blockingTime = 0;
      }

      if (this.blockingTime > 5 && player.swinging) {
         this.flag(player, "Swing when using item or blocking");
      }
   }
}
