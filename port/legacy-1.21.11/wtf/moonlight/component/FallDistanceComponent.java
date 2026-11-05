package wtf.moonlight.component;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.util.misc.InstanceAccess;

public final class FallDistanceComponent {
   public static float distance;
   private float lastDistance;

   @EventTarget
   private void onMotion(MotionEvent event) {
      if (event.isPre()) {
         float fallDistance = (float)InstanceAccess.mc.player.fallDistance;
         if (fallDistance == 0.0F) {
            distance = 0.0F;
         }

         distance = distance + (fallDistance - this.lastDistance);
         this.lastDistance = fallDistance;
      }
   }
}
