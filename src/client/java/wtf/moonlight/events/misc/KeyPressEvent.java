package wtf.moonlight.events.misc;

import com.cubk.impl.CancellableEvent;

public class KeyPressEvent extends CancellableEvent {
   private final int key;

   public KeyPressEvent(int key) {
      this.key = key;
   }

   public int getKey() {
      return this.key;
   }
}
