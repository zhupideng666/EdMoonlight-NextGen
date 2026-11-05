// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.util.player.MovementUtil;

public class MotionCheck extends Check {
   @Override
   public String getName() {
      return "Invalid motion";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
   }

   @Override
   public void onUpdate(Player player) {
      double base = MovementUtil.getBaseMoveSpeed(player);
      double speed = Math.hypot(player.getDeltaMovement().x, player.getDeltaMovement().z);
      if (speed > base * 1.25 && player.hurtTime == 0) {
         this.flag(player, "Too fast");
      }

      if (!player.onGround() && !MovementUtil.isMoving(player) && player.getDeltaMovement().y == 0.0 && player.ed().offGroundTicks >= 5) {
         this.flag(player, "Not moving on air for a long time");
      }
   }
}
