package wtf.moonlight.events.player;

import com.cubk.impl.CancellableEvent;

public class MoveMathEvent extends CancellableEvent {
   public float strafe;
   public float forward;

   public float getStrafe() {
      return this.strafe;
   }

   public float getForward() {
      return this.forward;
   }

   public void setStrafe(float strafe) {
      this.strafe = strafe;
   }

   public void setForward(float forward) {
      this.forward = forward;
   }

   public MoveMathEvent(float strafe, float forward) {
      this.strafe = strafe;
      this.forward = forward;
   }
}
