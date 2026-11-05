package wtf.moonlight.util;

public class TimerUtil {
   public long lastMS = System.currentTimeMillis();

   public void reset() {
      this.lastMS = System.currentTimeMillis();
   }

   public boolean hasTimeElapsed(long time, boolean reset) {
      if (System.currentTimeMillis() - this.lastMS > time) {
         if (reset) {
            this.reset();
         }

         return true;
      } else {
         return false;
      }
   }

   public boolean hasTimeElapsed(long time) {
      return System.currentTimeMillis() - this.lastMS > time;
   }

   public boolean hasTimeElapsed(double time) {
      return this.hasTimeElapsed((long)time);
   }

   public boolean reached(long currentTime) {
      return Math.max(0L, System.currentTimeMillis() - this.lastMS) >= currentTime;
   }

   public boolean hasReached(long delay) {
      return System.currentTimeMillis() - this.lastMS >= delay;
   }

   public long getTime() {
      return System.currentTimeMillis() - this.lastMS;
   }

   public void setTime(long time) {
      this.lastMS = time;
   }
}
