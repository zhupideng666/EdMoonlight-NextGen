package wtf.moonlight.events.render;

import com.cubk.impl.Event;

public class ChatGUIEvent implements Event {
   public int mouseX;
   public int mouseY;

   public ChatGUIEvent(int mouseX, int mouseY) {
      this.mouseX = mouseX;
      this.mouseY = mouseY;
   }
}
