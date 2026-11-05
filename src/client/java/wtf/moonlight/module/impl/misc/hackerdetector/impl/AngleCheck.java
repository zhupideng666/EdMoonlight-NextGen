// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;

public class AngleCheck extends Check {
   @Override
   public void onUpdate(Player player) {
      if (Math.abs(player.yRot - player.yRotO) > 50.0F && player.attackAnim != 0.0F) {
         this.flag(player, "Too fast rotate speed");
      }

      if (player.xRot > 90.0F || player.xRot < -90.0F) {
         this.flag(player, "Invalid rotation pitch");
      }
   }

   @Override
   public String getName() {
      return "Angle";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
   }
}
