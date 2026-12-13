package wtf.moonlight.module.impl.combat.crystal;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Even crystal break schedule, counted in client ticks (20 per second).
 *
 * <p>Breaks are spaced {@code 20 / rate} ticks apart on a fractional clock, so 12/s is 1.67 ticks: 2, 2, 1, 2, 2, 1...
 * instead of bursts. The rate is {@code min(Crystals/s + drift, what the ping allows)}:
 * <ul>
 *  <li>drift is a slow random walk inside [-1, +1] breaks/s, so any one second stays within ±1 of the target;</li>
 *  <li>the ping limit comes from the measured place-to-spawn delay (EMA): with one base a new crystal can only be
 *  broken once the server's spawn arrived, so a faster schedule would only send hits at nothing.</li>
 * </ul>
 * A break that comes late (no crystal yet) restarts the clock from that tick instead of building up a debt, so the
 * next break after it is a full period later, never a catch-up burst.
 */
public final class CrystalRate {
   private static final int WINDOW = 20;
   private final int[] ring = new int[128];
   private int head;
   private int size;
   private double offset;
  /** fractional tick at which the next break may go out */
   private double next = Double.NEGATIVE_INFINITY;
  /** place-to-spawn delay in ticks, EMA; 0 = not measured yet */
   private double spawnDelay;

   public void reset() {
      this.head = 0;
      this.size = 0;
      this.offset = 0.0;
      this.next = Double.NEGATIVE_INFINITY;
  // a new world may be a different server with a different ping
      this.spawnDelay = 0.0;
   }

  /** Called once per tick: advances the ±1/s drift. */
   public void tick(int now) {
      this.offset += (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.1;
      if (this.offset > 1.0) {
         this.offset = 2.0 - this.offset;
      } else if (this.offset < -1.0) {
         this.offset = -2.0 - this.offset;
      }
      this.prune(now);
   }

  /** A crystal we placed showed up {@code ticks} after the place packet. */
   public void spawned(int ticks) {
      ticks = Math.max(1, Math.min(ticks, 40));
      this.spawnDelay = this.spawnDelay <= 0.0 ? ticks : this.spawnDelay * 0.7 + ticks * 0.3;
   }

  /** Breaks per second the ping allows with one base: one break per place-to-spawn round trip. */
   public double pingLimit() {
      return this.spawnDelay <= 0.0 ? Double.MAX_VALUE : WINDOW / Math.max(1.0, this.spawnDelay);
   }

   public double spawnDelay() {
      return this.spawnDelay;
   }

   public boolean pingLimited(float target) {
      return target + this.offset > this.pingLimit();
   }

   public double rate(float target) {
      return Math.max(1.0, Math.min(target + this.offset, this.pingLimit()));
   }

   public double period(float target) {
      return WINDOW / this.rate(target);
   }

   public boolean canBreak(int now) {
      return now + 1.0E-6 >= this.next;
   }

   public void record(int now, float target) {
      double period = this.period(target);
  // on time: keep the fractional clock running; late: restart it here (no catch-up burst)
      this.next = this.next + period >= now ? this.next + period : now + period;
      if (this.next < now + period - 1.0) {
         this.next = now + period - 1.0;
      }
      if (this.size == this.ring.length) {
         this.head = (this.head + 1) % this.ring.length;
         this.size--;
      }
      this.ring[(this.head + this.size) % this.ring.length] = now;
      this.size++;
   }

  /** Breaks in the last second (for the module tag / debug). */
   public int lastSecond(int now) {
      this.prune(now);
      return this.size;
   }

   private void prune(int now) {
      while (this.size > 0 && now - this.ring[this.head] >= WINDOW) {
         this.head = (this.head + 1) % this.ring.length;
         this.size--;
      }
   }
}
