// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.MovementUtil;

public class LegitScaffoldCheck extends Check {
   private final TimerUtil timer = new TimerUtil();
   private int sneakFlag;

   @Override
   public String getName() {
      return "Legit Scaffold";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
   }

   @Override
   public void onUpdate(Player player) {
      if (player.isShiftKeyDown()) {
         this.timer.reset();
         this.sneakFlag++;
      }

      if (this.timer.hasTimeElapsed(140L)) {
         this.sneakFlag = 0;
      }

      if (player.xRot > 75.0F
         && player.xRot < 90.0F
         && player.swinging
         && player.getMainHandItem() != null
         && InventoryUtil.isBlock(player.getMainHandItem())) {
         if (MovementUtil.getSpeed(player) >= 0.1 && player.onGround() && this.sneakFlag > 5) {
            this.flag(player, "Sneak too fast");
         }

         if (MovementUtil.getSpeed(player) >= 0.21 && !player.onGround() && this.sneakFlag > 5) {
            this.flag(player, "Sneak too fast");
         }
      }
   }
}
