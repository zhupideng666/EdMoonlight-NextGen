// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;

public class NoSlowCheck extends Check {
   private int sprintBuffer = 0;
   private int motionBuffer = 0;

   @Override
   public String getName() {
      return "No Slow";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
   }

   @Override
   public void onUpdate(Player player) {
      if (player.isUsingItem() || player.isBlocking()) {
         if (player.isSprinting()) {
            if (++this.sprintBuffer > 5) {
               this.flag(player, "Sprinting when using item or blocking");
            }

            return;
         }

         double dx = player.xo - player.getX();
         double dz = player.zo - player.getZ();
         if (dx * dx + dz * dz > 0.07 && ++this.motionBuffer > 10 && player.hurtTime == 0) {
            this.flag(player, "Not sprinting but keep in sprint motion when blocking");
            this.motionBuffer = 7;
            return;
         }

         this.motionBuffer = this.motionBuffer - (this.motionBuffer > 0 ? 1 : 0);
         this.sprintBuffer = this.sprintBuffer - (this.sprintBuffer > 0 ? 1 : 0);
      }
   }
}
