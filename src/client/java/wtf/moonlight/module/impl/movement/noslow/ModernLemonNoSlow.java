package wtf.moonlight.module.impl.movement.noslow;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.movement.NoSlowdown;
import wtf.moonlight.module.submode.Mode;

/**
 * Modern 1.8 NoSlowdown Lemon：格斗时拿剑格挡（isBlocking）且站地上时，每 2 tick 循环
 * 发两次带轻微 Y 偏移的位置包（+0.24 → +0.0626），两次都报 onGround=false，服务端
 * 因此判定玩家离地，不施加持剑减速。对应 Modern 1.8 MotionEvent PRE 阶段。
 */
public class ModernLemonNoSlow extends Mode<NoSlowdown> {
   private int groundOffsetPhase = 0;

   public ModernLemonNoSlow(String name, NoSlowdown parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.groundOffsetPhase = 0;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null) {
         return;
      }
      if (!mc.player.isBlocking() || !mc.player.onGround()) {
         this.groundOffsetPhase = 0;
         return;
      }
  // tick 0: Y += 0.24, onGround = false
  // tick 1: Y += 0.0626, onGround = false
  // tick 2+: reset
      if (this.groundOffsetPhase == 0) {
         event.setY(event.getY() + 0.24);
         event.onGround = false;
         this.groundOffsetPhase = 1;
      } else if (this.groundOffsetPhase == 1) {
         event.setY(event.getY() + 0.0626);
         event.onGround = false;
         this.groundOffsetPhase = 2;
      } else {
         this.groundOffsetPhase = 0;
      }
   }
}
