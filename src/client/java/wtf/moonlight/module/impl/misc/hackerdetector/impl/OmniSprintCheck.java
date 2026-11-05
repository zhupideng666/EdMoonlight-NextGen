// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;

public class OmniSprintCheck extends Check {
   @Override
   public String getName() {
      return "Omni Sprint";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
   }

   @Override
   public void onUpdate(Player player) {
      if (player.isSprinting() && (player.zza < 0.0F || player.zza == 0.0F && player.xxa != 0.0F)) {
         this.flag(player, "Sprinting when moving backward");
      }
   }
}
