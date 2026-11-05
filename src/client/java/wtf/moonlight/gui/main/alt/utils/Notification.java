// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.utils;



public class Notification {
   private final String message;
   private final long duration;
   private final long startTime;

   public Notification(String message, long duration) {
      this.message = message;
      this.duration = duration;
      this.startTime = System.currentTimeMillis();
   }

   public boolean isExpired() {
      return this.duration >= 0L && this.duration < System.currentTimeMillis() - this.startTime;
   }

   public String getMessage() {
      return this.message;
   }
}
