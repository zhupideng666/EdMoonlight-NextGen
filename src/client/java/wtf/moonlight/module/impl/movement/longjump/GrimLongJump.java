// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.longjump;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.PostStrafeEvent;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.packet.PacketUtils;

/** PrimeGrim 礼包 GrimLongJump，逻辑未改，仅适配 Moonlight API（反编译残留的 0xFFFFFFC0 ^ 0xFFFFFFC0 即 0）。 */
public class GrimLongJump extends Mode<LongJump> {
   public int strafeTicks;
   public int cancelNextPacket;
   public int timeoutTicks;
   public int started;
   public int stage;
   public int Lk;

   public GrimLongJump(String name, LongJump longJump) {
      super(name, longJump);
   }

   @EventTarget
   public void onPreMotion(MotionEvent event) {
      if (!event.isPre()) {
         return;
      }

      GameTimer.setSpeed(2.0F);
      event.setPitch((float)((double)event.getPitch() + (double)((float)Math.random()) * 0.1));
      if (this.started == 0) {
         return;
      }

      mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.42F, mc.player.getDeltaMovement().z);
      if (this.stage == 1) {
         this.stage = 2;
         this.timeoutTicks = 0;
         return;
      }

      if (this.stage != 2) {
         mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
         mc.player.setDeltaMovement(0.0, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
         mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, 0.0);
         this.cancelNextPacket = 1;
         this.timeoutTicks++;
         if (this.timeoutTicks > 20) {
            this.toggle();
         }

         return;
      }

      for (int i = 0; i < 2; i++) {
         PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.StatusOnly(false, mc.player.horizontalCollision));
      }

      this.cancelNextPacket = 1;
      this.stage = 0;
   }

   @EventTarget
   public void onPostStrafe(PostStrafeEvent event) {
      if (this.strafeTicks == 0) {
         mc.player.jumpFromGround();
      }

      if (this.strafeTicks == 1) {
         this.started = 1;

         for (int i = 0; i < 20; i++) {
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.StatusOnly(false, mc.player.horizontalCollision));
         }
      }

      this.strafeTicks++;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (event.getState() == PacketEvent.State.INCOMING) {
         if (packet instanceof ClientboundSetEntityMotionPacket s12PacketEntityVelocity
            && s12PacketEntityVelocity.id() == mc.player.getId()
            && s12PacketEntityVelocity.movement().y < 0.0) {
            this.toggle();
         }

         if (packet instanceof ClientboundPlayerPositionPacket) {
            this.stage = 1;
         }
      } else if (packet instanceof ServerboundMovePlayerPacket && this.cancelNextPacket == 1) {
         this.cancelNextPacket = 0;
         event.setCancelled(true);
      }
   }

   @Override
   public void onDisable() {
   }

   @Override
   public void onEnable() {
      this.strafeTicks = 0;
      this.started = 0;
      this.stage = 0;
      this.Lk = 0;
      this.cancelNextPacket = 0;
      this.timeoutTicks = 0;
   }
}
