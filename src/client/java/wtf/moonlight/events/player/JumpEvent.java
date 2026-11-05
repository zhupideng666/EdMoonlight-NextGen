package wtf.moonlight.events.player;

import com.cubk.impl.CancellableEvent;

public class JumpEvent extends CancellableEvent {
   private float motionY;
   private float yaw;

   public void setMotionY(float motionY) {
      this.motionY = motionY;
   }

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }

   public float getMotionY() {
      return this.motionY;
   }

   public float getYaw() {
      return this.yaw;
   }

   public JumpEvent(float motionY, float yaw) {
      this.motionY = motionY;
      this.yaw = yaw;
   }
}
