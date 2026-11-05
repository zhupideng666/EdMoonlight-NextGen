package wtf.moonlight.events.misc;

import com.cubk.impl.Event;

public class KeyReleaseEvent implements Event {
   private final int key;

   public KeyReleaseEvent(int key) {
      this.key = key;
   }

   public int getKey() {
      return this.key;
   }
}
