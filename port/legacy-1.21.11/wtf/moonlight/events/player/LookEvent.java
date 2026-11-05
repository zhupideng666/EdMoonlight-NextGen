package wtf.moonlight.events.player;

import com.cubk.impl.Event;

public class LookEvent implements Event {
   public float yaw;
   public float pitch;
   public float prevYaw;
   public float prevPitch;

   public LookEvent(float yaw, float pitch, float prevYaw, float prevPitch) {
      this.yaw = yaw;
      this.pitch = pitch;
      this.prevYaw = prevYaw;
      this.prevPitch = prevPitch;
   }
}
