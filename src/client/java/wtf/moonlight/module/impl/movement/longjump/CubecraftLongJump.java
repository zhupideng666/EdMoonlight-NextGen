package wtf.moonlight.module.impl.movement.longjump;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.ModernMove;

/**
 * Modern 1.6.3 LongJump 的 CUBECRAFT 模式：落地即跳，空中每 3 tick 一轮——
 * 第 0 tick timer 1.3 速度 0，其余两 tick timer 0.2 速度 2.1。
 */
public class CubeCraftLongJump extends Mode<LongJump> {
   public CubeCraftLongJump(String name, LongJump parent) {
      super(name, parent);
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
      if (mc.player != null) {
         ModernMove.setMotionY(-0.42F);
         ModernMove.setMotion(0.0);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre()) {
         return;
      }

      if (!MovementUtil.isMoving()) {
         ModernMove.setMotion(0.0);
         return;
      }

      if (mc.player.onGround()) {
         ModernMove.setMotion(0.0);
         mc.player.jumpFromGround();
      } else {
         boolean third = mc.player.tickCount % 3 == 0;
         GameTimer.setSpeed(third ? 1.3F : 0.2F);
         ModernMove.setMotion(third ? 0.0 : 2.1);
      }
   }
}
