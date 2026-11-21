package wtf.moonlight.module.impl.player.nofall;

import com.cubk.EventTarget;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.player.NoFall;
import wtf.moonlight.module.rise.Mode;

/**
 * LiquidBounce NoFallVulcan（Vulcan 2.7.7）：摔落距离超过 7 格时这个移动包报“在地面”，
 * 同时清零摔落距离和 Y 速度。
 */
public class VulcanNoFall extends Mode<NoFall> {
   public VulcanNoFall(String name, NoFall parent) {
      super(name, parent);
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre() && mc.player.fallDistance > 7.0) {
         event.setOnGround(true);
         mc.player.fallDistance = 0.0;
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, 0.0, m.z);
      }
   }
}
