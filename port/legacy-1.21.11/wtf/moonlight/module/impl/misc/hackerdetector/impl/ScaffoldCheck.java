// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;

public class ScaffoldCheck extends Check {
   private float yaw;
   private float cacheYaw;
   private boolean rotate;

   @Override
   public String getName() {
      return "Scaffold";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
   }

   @Override
   public void onUpdate(Player player) {
      this.cacheYaw = this.yaw;
      this.yaw = player.yRot;
      if (this.cacheYaw == this.yaw + 180.0F) {
         this.rotate = true;
      }

      if (player.swinging
         && player.xRot > 70.0F
         && player.getMainHandItem() != null
         && InventoryUtil.isBlock(player.getMainHandItem())
         && !player.isShiftKeyDown()
         && this.rotate) {
         this.flag(player, "Scaffold");
         this.rotate = false;
      }
   }
}
