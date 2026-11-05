package wtf.moonlight.events.player;

import com.cubk.impl.Event;

public class PreStepEvent implements Event {
   public double height;

   public double getHeight() {
      return this.height;
   }

   public PreStepEvent(double height) {
      this.height = height;
   }

   public void setHeight(double height) {
      this.height = height;
   }
}
