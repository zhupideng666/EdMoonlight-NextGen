package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.combat.TargetStrafe;
import wtf.moonlight.module.impl.misc.disabler.SentinelDisabler;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Modern (1.21.11) Fly —— Sentinel（CubeCraft）：每 6 tick 开一次 Blink 并按 Horizontal Speed 冲一下，
 * 其余移动的 tick 放出 Blink；Y 速度按跳跃/潜行 ±Vertical Speed，否则 0。
 * 需要同时开 Disabler 的 Sentinel；Sentinel 拉回后的 5 秒等待期内不动作。
 */
public class SentinelFlight extends Mode<Fly> {
   private final SliderValue horizontalSpeed = this.number("Horizontal Speed", 3.5, 0.1, 10.0, 0.1);
   private final SliderValue verticalSpeed = this.number("Vertical Speed", 0.7, 0.1, 5.0, 0.1);
   private int tick;
   private boolean holding;

   public SentinelFlight(String name, Fly parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.tick = 0;
      this.holding = false;
   }

   @Override
   public void onDisable() {
      this.release();
      if (mc.player != null) {
         mc.player.setDeltaMovement(Vec3.ZERO);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || SentinelDisabler.isWaiting()) {
         return;
      }

      TargetStrafe ts = this.getModule(TargetStrafe.class);
      boolean strafing = ts.isEnabled() && ts.active && ts.target != null;
      double targetY = 0.0;
      if (!strafing) {
         if (mc.options.keyJump.isDown()) {
            targetY = this.verticalSpeed.getValue();
         } else if (mc.options.keyShift.isDown()) {
            targetY = -this.verticalSpeed.getValue();
         }
      }

      Vec3 motion = mc.player.getDeltaMovement();
      if (this.tick++ % 6 == 0) {
         this.hold();
         mc.player.setDeltaMovement(strafing ? motion.x : 0.0, motion.y, strafing ? motion.z : 0.0);
         MovementUtil.strafe(this.horizontalSpeed.getValue());
      } else if (!MovementUtil.isMoving()) {
         mc.player.setDeltaMovement(0.0, motion.y, 0.0);
      } else {
         this.release();
      }

      motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(motion.x, targetY, motion.z);
   }

   private void hold() {
      this.holding = true;
      BlinkComponent.blinking = true;
   }

   private void release() {
      if (!this.holding) {
         return;
      }

      this.holding = false;
      BlinkComponent.blinking = false;
      BlinkComponent.packets.forEach(PacketUtils::sendPacketNoEvent);
      BlinkComponent.packets.clear();
   }
}
