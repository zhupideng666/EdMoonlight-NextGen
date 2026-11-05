// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.util.player.MovementUtil;

public class VelocityCheck extends Check {
   @Override
   public String getName() {
      return "Velocity";
   }

   @Override
   public void onPacketReceive(PacketEvent event, Player player) {
      if (event.getPacket() instanceof ClientboundMoveEntityPacket
         && MovementUtil.getSpeed(player) == 0.0
         && player.invulnerableTime > 6
         && player.invulnerableTime < 1
         && mc.level.noCollision(player, player.getBoundingBox().inflate(0.05, 0.0, 0.05))) {
         this.flag(player, "Invalid velocity");
      }
   }

   @Override
   public void onUpdate(Player player) {
   }
}
