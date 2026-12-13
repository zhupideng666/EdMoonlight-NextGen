package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.JumpEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.player.RetroMove;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Retro 2.7 Disabler BlocksD：自带一套重力模拟（BlocksD 类：重力 -10 × 2，步长 1/30 秒）代替原版 Y 轴运动，
 * 原版跳跃取消，撞墙或按跳跃起跳时给 8 的向上速度；水平速度地面 0.13 / 空中 0.232，Timer 1.5（按住右键 2.0）。
 */
public class RetroBlocksDDisabler extends Mode<Disabler> {
   private static final double GRAVITY = -10.0;
   private static final double GRAVITY_MUL = 2.0;
   private static final double DELTA = 0.03333333333333333;
   private double velocityY;
   private int groundTicks;

   public RetroBlocksDDisabler(String name, Disabler parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.velocityY = 0.0;
      this.groundTicks = 0;
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
   }

  /** BlocksD.getMotionForTick：mass = 1，只有 Y 分量不为 0。 */
   private double motionForTick() {
      this.velocityY += GRAVITY * GRAVITY_MUL * DELTA;
      return this.velocityY;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null) {
         return;
      }

      RetroMove.strafe(mc.player.onGround() ? 0.13 : 0.232);
      GameTimer.setSpeed(mc.options.keyUse.isDown() ? 2.0F : 1.5F);
   }

  /** Retro 改了 EntityLivingBase.jump：BlocksD 开着时原版跳跃不给速度。 */
   @EventTarget
   public void onJump(JumpEvent event) {
      event.setCancelled(true);
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (mc.player.onGround() && this.velocityY < 0.0) {
         this.velocityY = 0.0;
      }

      this.groundTicks = mc.player.onGround() ? this.groundTicks + 1 : 0;
      if (mc.player.horizontalCollision && MovementUtil.isMoving()
         || mc.options.keyJump.isDown() && mc.player.onGround() && MovementUtil.getSpeed() > 0.07) {
         this.velocityY = 8.0;
      }

      RetroMove.setMotionY(mc.level.isLoaded(mc.player.blockPosition()) ? this.motionForTick() * DELTA : 0.0);
   }
}
