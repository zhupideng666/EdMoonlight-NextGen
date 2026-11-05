package wtf.moonlight.events.player;

import com.cubk.impl.Event;

public class PostStepEvent implements Event {
   private float height;

   public float getHeight() {
      return this.height;
   }

   public void setHeight(float height) {
      this.height = height;
   }

   public PostStepEvent(float height) {
      this.height = height;
   }
}
