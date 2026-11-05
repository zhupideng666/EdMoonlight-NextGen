package wtf.moonlight.events.misc;

import com.cubk.impl.CancellableEvent;

public class SendMessageEvent extends CancellableEvent {
   private final String message;

   public String getMessage() {
      return this.message;
   }

   public SendMessageEvent(String message) {
      this.message = message;
   }
}
