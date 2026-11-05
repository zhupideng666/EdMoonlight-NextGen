// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;

public class NoFallCheck extends Check {
   boolean fall;

   @Override
   public String getName() {
      return "No Fall";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
   }

   @Override
   public void onUpdate(Player player) {
      if (player.fallDistance > 3.0F) {
         this.fall = true;
      }

      if (this.fall && player.fallDistance == 0.0F && player.hurtTime == 0 && !player.isInWater()) {
         this.flag(player, "Not taking any damage");
         this.fall = false;
      }
   }
}
