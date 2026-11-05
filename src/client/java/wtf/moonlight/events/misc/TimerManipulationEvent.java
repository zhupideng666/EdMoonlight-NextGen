package wtf.moonlight.events.misc;

import com.cubk.impl.Event;

public class TimerManipulationEvent implements Event {
   private long time;

   public long getTime() {
      return this.time;
   }

   public void setTime(long time) {
      this.time = time;
   }

   public TimerManipulationEvent(long time) {
      this.time = time;
   }
}
