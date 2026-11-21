package wtf.moonlight.module.impl.movement.speed;

import com.cubk.EventTarget;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.AfterJumpEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.player.MovementUtil;

/**
 * LiquidBounce SpeedVulcan286（Vulcan 2.8.6）：自动跳；起跳后第 1 tick strafe 0.3355（侧移 0.3345），
 * 第 2 tick 疾跑时 strafe 0.3284（侧移 0.3235），第 4 tick Y 速度 -0.376 快速落地，
 * 第 6 tick 空中累计距离超过 0.298 时把速度压回 0.298。速度药水按 LB 的系数放大。
 */
public class Vulcan286Speed extends Mode<Speed> {
   private int ticksSinceJump = -1;

   public Vulcan286Speed(String name, Speed parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.ticksSinceJump = -1;
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (mc.player.onGround() && MovementUtil.isMoving()) {
         event.setJumping(true);
      }
   }

   @EventTarget
   public void onAfterJump(AfterJumpEvent event) {
      this.ticksSinceJump = 0;
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null || this.ticksSinceJump < 0) {
         return;
      }

      MobEffectInstance effect = mc.player.getEffect(MobEffects.SPEED);
      int speedLevel = effect == null ? 0 : effect.getAmplifier();
      boolean sideways = mc.options.keyLeft.isDown() != mc.options.keyRight.isDown();
      switch (++this.ticksSinceJump) {
         case 1 -> MovementUtil.strafe(sideways ? 0.3345 : 0.3355 * (1.0 + speedLevel * 0.3819));
         case 2 -> {
            if (mc.player.isSprinting()) {
               MovementUtil.strafe(sideways ? 0.3235 : 0.3284 * (1.0 + speedLevel * 0.355));
            }
         }
         case 4 -> {
            Vec3 m = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(m.x, -0.376, m.z);
         }
         case 6 -> {
            if (mc.player.flyDist > 0.298) {
               MovementUtil.strafe(0.298);
            }

            this.ticksSinceJump = -1;
         }
         default -> {
         }
      }
   }
}
