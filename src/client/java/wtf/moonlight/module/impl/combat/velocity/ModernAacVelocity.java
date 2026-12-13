package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.submode.Mode;

/**
 * Modern 1.8 Velocity AAC：受击后 hurtTime==6 且空中时，把水平速度乘 -0.475（反向击退）、
 * 垂直速度乘 0.9（缓落）。原版 1.8 onPlayerUpdate 逐字段操作 motionX/Y/Z。
 */
public class ModernAacVelocity extends Mode<Velocity> {
   public ModernAacVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (mc.player == null || event.getState() != PlayerTickEvent.State.PRE) {
         return;
      }
      if (mc.player.hurtTime == 6 && !mc.player.onGround()) {
         mc.player.setDeltaMovement(
            mc.player.getDeltaMovement().x * -0.475,
            mc.player.getDeltaMovement().y * 0.9,
            mc.player.getDeltaMovement().z * -0.475
         );
      }
   }
}
