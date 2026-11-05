package wtf.moonlight.events.player;

import com.cubk.impl.Event;

public class VelocityEvent implements Event {
   private double reduceAmount;

   public VelocityEvent(double reduceAmount) {
      this.reduceAmount = reduceAmount;
   }

   public void setReduceAmount(double reduceAmount) {
      this.reduceAmount = reduceAmount;
   }

   public double getReduceAmount() {
      return this.reduceAmount;
   }
}
