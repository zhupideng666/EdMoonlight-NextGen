package wtf.moonlight.events.misc;

import com.cubk.impl.Event;

public class MouseOverEvent implements Event {
   private double range;

   public double getRange() {
      return this.range;
   }

   public void setRange(double range) {
      this.range = range;
   }

   public MouseOverEvent(double range) {
      this.range = range;
   }
}
