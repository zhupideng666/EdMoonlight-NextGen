package wtf.moonlight.events.player;

import com.cubk.impl.Event;

public final class UpdateEvent implements Event {
   public static final UpdateEvent INSTANCE = new UpdateEvent();

   private UpdateEvent() {
   }
}
