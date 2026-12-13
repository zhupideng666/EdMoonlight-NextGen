package wtf.moonlight.gui.main;

import java.util.EnumSet;

/** Input recognition only: no game state, rendering, or wall-clock dependencies. */
final class MenuSecrets {
   enum Key { UP, DOWN, LEFT, RIGHT, B, A, OTHER, MODIFIER }

   private static final Key[] CODE = {
      Key.UP, Key.UP, Key.DOWN, Key.DOWN, Key.LEFT, Key.RIGHT, Key.LEFT, Key.RIGHT, Key.B, Key.A
   };
   private static final long KEY_GAP_NS = 8_000_000_000L;
   private static final long TAP_GAP_NS = 900_000_000L;
   private final EnumSet<Key> held = EnumSet.noneOf(Key.class);
   private int matched;
   private long lastKey;
   private int taps;
   private long lastTap;

   boolean press(Key key, long now) {
  // Modifiers do not interrupt the code; one physical press counts once, including held arrows.
      if (key == Key.MODIFIER || !this.held.add(key)) {
         return false;
      }
      this.progress(now);
      this.lastKey = now;

  // Preserve overlapping prefixes (e.g. UP, UP, UP, DOWN, DOWN, ...).
      while (this.matched > 0 && key != CODE[this.matched]) {
         this.matched = this.matched == 2 ? 1 : 0;
      }
      if (key == CODE[this.matched]) {
         this.matched++;
      }
      if (this.matched == CODE.length) {
         this.matched = 0;
         return true;
      }
      return false;
   }

   void release(Key key) {
      this.held.remove(key);
   }

   int progress(long now) {
      if (this.matched > 0 && now - this.lastKey > KEY_GAP_NS) {
         this.matched = 0;
      }
      return this.matched;
   }

   boolean tapMoon(long now) {
      if (this.taps > 0 && now - this.lastTap > TAP_GAP_NS) {
         this.taps = 0;
      }
      this.lastTap = now;
      if (++this.taps == 5) {
         this.taps = 0;
         return true;
      }
      return false;
   }

   void reset() {
      this.held.clear();
      this.matched = 0;
      this.taps = 0;
   }
}
