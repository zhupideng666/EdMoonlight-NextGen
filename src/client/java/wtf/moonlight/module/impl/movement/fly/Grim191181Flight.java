// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.fly;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.PostStrafeEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;

/** PrimeGrim 礼包 Grim191181Flight，逻辑未改，仅适配 Moonlight API（原空 TeleportEvent 监听已省略）。 */
public class Grim191181Flight extends Mode<Fly> {
   public BoolValue glideLessFlyMore = this.bool("Glide less/Fly more", true);
   public SliderValue timer;
   public boolean shouldFly;
   public SliderValue speed = this.number("Speed", 0.275, 0.0, 0.32, 0.001);
   public boolean frozen;

   public Grim191181Flight(String name, Fly flight) {
      super(name, flight);
      this.timer = this.number("Timer", 1.0, 0.1, 10.0, 0.1);
   }

   @EventTarget
   public void onPostStrafe(PostStrafeEvent event) {
      GameTimer.setSpeed(this.timer.getValue());
      if (!this.frozen && mc.player.fallDistance > 0.0F) {
         PacketUtils.sendPacket(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
         mc.player.fallDistance = 0.0F;
         this.frozen = true;
      }

      if (this.frozen) {
         mc.player.setDeltaMovement(0.0, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
         mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, 0.0);
         mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
      }

      if (this.shouldFly) {
         MovementUtil.preventDiagonalSpeed();
         MovementUtil.moveFlying(this.speed.getValue().doubleValue());
         if (this.glideLessFlyMore.get()) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -1.1E-4, mc.player.getDeltaMovement().z);
         } else {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -2.0E-4, mc.player.getDeltaMovement().z);
         }

         MovementUtil.preventDiagonalSpeed();
         this.shouldFly = false;
      }

      MovementUtil.preventDiagonalSpeed();
   }

   @EventTarget
   public void onPreMotion(MotionEvent event) {
      if (event.isPre()) {
         if (this.frozen) {
            event.setCancelled(true);
         }
      }
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ClientboundSetEntityMotionPacket && ((ClientboundSetEntityMotionPacket)packet).id() == mc.player.getId()) {
            this.frozen = false;
            event.setCancelled(true);
            this.shouldFly = true;
         }
      }
   }

   @Override
   public void onEnable() {
      this.frozen = false;
   }

   @Override
   public void onDisable() {
   }
}
