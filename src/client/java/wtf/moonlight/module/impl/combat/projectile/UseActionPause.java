package wtf.moonlight.module.impl.combat.projectile;

import java.util.Objects;
import java.util.function.LongSupplier;

/** Gives manual item use time to finish before automatic projectiles prepare a fresh shot. */
public final class UseActionPause {
   private static final long QUIET_NANOS = 250_000_000L;
   private final LongSupplier clock;
   private boolean observedUse;
   private long lastUse;

   public UseActionPause() {
      this(System::nanoTime);
   }

   public UseActionPause(LongSupplier clock) {
      this.clock = Objects.requireNonNull(clock, "clock");
   }

  /** Also records instantaneous uses, such as a single block placement between update ticks. */
   public void onUse() {
      this.lastUse = this.clock.getAsLong();
      this.observedUse = true;
   }

   public boolean shouldPause(boolean busy) {
      if (busy) {
         this.onUse();
         return true;
      }
      return this.observedUse && this.clock.getAsLong() - this.lastUse < QUIET_NANOS;
   }

   public void reset() {
      this.observedUse = false;
   }
}
