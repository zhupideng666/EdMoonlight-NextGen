package wtf.moonlight.module.impl.movement.longjump;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.ModernMove;

/**
 * Modern 1.6.3 LongJump 的 CUBECRAFT2 模式：开启时自伤（-0.06/+0.051 抖动包），
 * 受伤前原地不动；受伤后地面起跳 ×2.145，空中按最小摩擦衰减。Auto Disable 落地后关闭。
 */
public class CubeCraft2LongJump extends Mode<LongJump> {
   private final SliderValue boost = this.number("Boost", 3.3, 1.0, 9.0, 0.1);
   private final BoolValue autoDisable = this.bool("Auto Disable", false);
   private boolean wasOnGround;
   private boolean started;
   private boolean jumped;
   private double lastDist;
   private double speed;

   public CubeCraft2LongJump(String name, LongJump parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.lastDist = 0.0;
      this.speed = 0.0;
      this.started = false;
      this.wasOnGround = false;
      this.jumped = false;
      if (mc.player == null) {
         return;
      }

      float fallen = 0.0F;
      float height = (float)ModernMove.fallDamageHeight();

      while (fallen < height) {
         ModernMove.sendOffset(-0.06F, false);
         ModernMove.sendOffset(0.051F, false);
         fallen += 0.111F;
      }

      ModernMove.sendOffset(0.0, true);
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
      if (mc.player != null) {
         ModernMove.setMotion(0.0);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre()) {
         this.lastDist = ModernMove.lastDistance();
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      if (mc.player.hurtTime > 0) {
         this.started = true;
      }

      if (!this.started) {
         ModernMove.setSpeed(event, 0.0);
         return;
      }

      if (!MovementUtil.isMoving()) {
         this.speed = ModernMove.base();
         this.wasOnGround = false;
         this.lastDist = 0.0;
         return;
      }

      double base = ModernMove.base();
      if (mc.player.onGround()) {
         if (this.jumped && this.autoDisable.get()) {
            this.toggle();
            return;
         }

         if (this.wasOnGround) {
            double jump = ModernMove.jumpMotion();
            ModernMove.setMotionY(jump);
            event.setY(jump);
            this.speed *= 2.145F;
            this.jumped = true;
         } else {
            this.speed = ModernMove.rawBase() * this.boost.getValue();
         }
      } else if (this.wasOnGround) {
         this.speed = this.lastDist - 0.66 * (this.lastDist - base) - 1.0E-5;
      } else {
         double a = this.lastDist - this.lastDist / 160.0;
         double b = this.lastDist - (this.lastDist - base) / 33.3;
         double c = this.lastDist - (this.lastDist - base) * 0.02;
         this.speed = Math.min(a, Math.min(b, c)) - 1.0E-5;
      }

      this.speed = Math.max(this.speed, base);
      this.wasOnGround = mc.player.onGround();
      ModernMove.setSpeed(event, this.speed);
   }
}
