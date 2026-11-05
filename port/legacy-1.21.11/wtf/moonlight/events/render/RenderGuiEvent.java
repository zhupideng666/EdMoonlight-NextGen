package wtf.moonlight.events.render;

import com.cubk.impl.Event;

public final class RenderGuiEvent implements Event {
   public static final RenderGuiEvent INSTANCE = new RenderGuiEvent();

   private RenderGuiEvent() {
   }
}
