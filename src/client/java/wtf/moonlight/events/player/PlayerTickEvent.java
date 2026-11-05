package wtf.moonlight.events.player;

import com.cubk.impl.CancellableEvent;

public class PlayerTickEvent extends CancellableEvent {
   public PlayerTickEvent.State state;

   public PlayerTickEvent(PlayerTickEvent.State state) {
      this.state = state;
   }

   public void setState(PlayerTickEvent.State state) {
      this.state = state;
   }

   public PlayerTickEvent.State getState() {
      return this.state;
   }

   public static enum State {
      PRE,
      POST;
   }
}
