package wtf.moonlight.module.impl.movement.jesus;

import com.cubk.EventTarget;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Jesus;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.misc.GameTimer;

/**
 * LiquidBounce LiquidWalkVulcan291（Vulcan 2.9.1）：在水里时 Timer 1.125、Y 速度设为 Motion，
 * 从水里快速弹出；离开水恢复 Timer。
 */
public class VulcanJesus extends Mode<Jesus> {
   private final SliderValue motion = this.number("Motion", 0.8, 0.2, 1.4, 0.05);
   private boolean timerSet;

   public VulcanJesus(String name, Jesus parent) {
      super(name, parent);
   }

   @Override
   public void onDisable() {
      if (this.timerSet) {
         GameTimer.setSpeed(1.0F);
         this.timerSet = false;
      }
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      if (mc.player.isInWater()) {
         GameTimer.setSpeed(1.125F);
         this.timerSet = true;
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, this.motion.getValue(), m.z);
      } else if (this.timerSet) {
         GameTimer.setSpeed(1.0F);
         this.timerSet = false;
      }
   }
}
