package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.rise.Mode;

/**
 * LiquidBounce FlyVulcan277（Vulcan 2.7.7）：下落时 Y 速度在 -0.155 / -0.1 之间交替，缓降滑翔。
 */
public class VulcanGlideFlight extends Mode<Fly> {
   public VulcanGlideFlight(String name, Fly parent) {
      super(name, parent);
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      if (mc.player.fallDistance > 0.1) {
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, mc.player.tickCount % 2 == 0 ? -0.155 : -0.1, m.z);
      }
   }
}
