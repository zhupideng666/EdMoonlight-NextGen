package wtf.moonlight.module.impl.combat.projectile;

/** Tick-based RTT estimate shared by prediction callers; never sends or intercepts packets. */
public final class PredictionLatency {
   private static final long SAMPLE_INTERVAL = 20L;
   private static final long STALE_INTERVAL = 200L;
   private static final double MAX_RTT_TICKS = 20.0;
   private static final double SMOOTHING = 0.2;
   private boolean initialized;
   private long lastObservedTick;
   private long lastSampleTick;
   private double roundTrip;
   private double deviation;

  /**
  * Accepts at most one sample per second of game ticks. Player-list ping values update slowly,
  * so repeated calls in the same tick or the intervening ticks must not speed up the filter.
  * A fresh clock or a long gap discards the stale estimate; invalid samples leave it untouched.
  */
   public void sample(long tick, double roundTripTicks) {
      if (tick < 0L || !Double.isFinite(roundTripTicks) || roundTripTicks < 0.0) {
         return;
      }

      if (this.initialized && (tick < this.lastObservedTick || tick - this.lastSampleTick > STALE_INTERVAL)) {
         this.reset();
      }
      this.lastObservedTick = tick;
      if (this.initialized && tick - this.lastSampleTick < SAMPLE_INTERVAL) {
         return;
      }

      double sample = Math.min(MAX_RTT_TICKS, roundTripTicks);
      if (!this.initialized) {
         this.roundTrip = sample;
         this.deviation = 0.0;
         this.initialized = true;
      } else {
         double error = sample - this.roundTrip;
         this.deviation += (Math.abs(error) - this.deviation) * SMOOTHING;
         this.roundTrip += error * SMOOTHING;
      }
      this.lastSampleTick = tick;
   }

   public double roundTripTicks() {
      return this.roundTrip;
   }

  /** Smoothed absolute RTT deviation, in ticks, for reducing confidence when latency varies. */
   public double uncertaintyTicks() {
      return this.deviation;
   }

   public void reset() {
      this.initialized = false;
      this.lastObservedTick = 0L;
      this.lastSampleTick = 0L;
      this.roundTrip = 0.0;
      this.deviation = 0.0;
   }

  /** Own RTT accounts for the observed position's inbound trip and the shot's outbound trip. */
   public static double leadTicks(double releaseDelay, double rtt, double factor) {
      double release = Math.min(10.0, nonnegative(releaseDelay));
      double latency = Math.min(20.0, nonnegative(rtt) * nonnegative(factor));
      return release + latency;
   }

   private static double nonnegative(double value) {
      return Double.isFinite(value) ? Math.max(0.0, value) : 0.0;
   }
}
