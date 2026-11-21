package wtf.moonlight.util.click;

import java.util.Arrays;
import java.util.Random;

/**
 * Spreads a target clicks-per-second figure over server ticks and shapes the distribution with a clicking technique.
 *
 * <p>Vanilla counts clicks until it handles every input in a tick ({@code Minecraft.handleKeybinds}:
 * {@code while (keyAttack.consumeClick()) startAttack();}), so a clicker that fires once per tick tops out at 20 CPS,
 * and one that dumps a whole second of clicks at once sends them all in a single tick. This scheduler keeps a rolling
 * two second buffer: one half is consumed a tick at a time while the other is filled with the next second, so a burst
 * stays inside the second that produced it. Every call returns the clicks of the current tick.
 */
public final class ClickScheduler {
   public enum Technique {
      /** Equal gaps, the remainder spread over the second. */
      STABILIZED("Stabilized"),
      /** Never two clicks on neighbouring ticks. */
      EFFICIENT("Efficient"),
      /** Uniformly random ticks. */
      SPAMMING("Spamming"),
      /** Gaussian gaps around the requested rate. */
      NORMAL("Normal"),
      /** A mouse with a double click button: every click lands twice in the same tick. */
      DOUBLE_CLICK("Double Click"),
      /** Drag clicking: clicks only on the way down the button, the finger then travels back up. */
      DRAG("Drag"),
      /** Butterfly clicking: one or two clicks on otherwise unused ticks. */
      BUTTERFLY("Butterfly");

      public final String label;

      Technique(String label) {
         this.label = label;
      }
   }

   /** Ticks in a second: the length of one buffer half. */
   private static final int TICKS = 20;

   private final int[] buffer = new int[TICKS * 2];
   private final int[] scratch = new int[TICKS];
   private final Random random = new Random();
   private int head;
   private boolean filled;

   /** Clicks for this tick; the settings are only read when a second of the buffer is filled. */
   public int next(int lowCps, int highCps, Technique technique, boolean humanize) {
      if (!this.filled) {
         this.fill(0, lowCps, highCps, technique, humanize);
         this.fill(TICKS, lowCps, highCps, technique, humanize);
         this.filled = true;
      }
      int clicks = this.buffer[this.head];
      if (++this.head >= TICKS * 2) {
         this.head = 0;
      }
      if (this.head == TICKS) {
         this.fill(TICKS, lowCps, highCps, technique, humanize);
      } else if (this.head == 0) {
         this.fill(0, lowCps, highCps, technique, humanize);
      }
      return clicks;
   }

   public void reset() {
      this.head = 0;
      this.filled = false;
      Arrays.fill(this.buffer, 0);
   }

   private void fill(int offset, int lowCps, int highCps, Technique technique, boolean humanize) {
      int low = Math.max(1, Math.min(lowCps, highCps));
      int high = Math.max(low, Math.max(lowCps, highCps));
      int total = low + (high > low ? this.random.nextInt(high - low + 1) : 0);
      if (humanize && total > 4 && this.random.nextFloat() < 0.15F) {
         // one second where the hand slows down, instead of the same count every second
         total = Math.max(2, Math.round(total * (0.6F + this.random.nextFloat() * 0.2F)));
      }

      Arrays.fill(this.scratch, 0);
      switch (technique) {
         case EFFICIENT -> this.efficient(total);
         case SPAMMING -> this.spamming(total);
         case NORMAL -> this.normal(total);
         case DOUBLE_CLICK -> this.doubleClick(total);
         case DRAG -> this.drag(total);
         case BUTTERFLY -> this.butterfly(total);
         default -> this.stabilized(total);
      }
      System.arraycopy(this.scratch, 0, this.buffer, offset, TICKS);
   }

   private void stabilized(int total) {
      int interval = TICKS / total;
      int remainder = TICKS % total;
      int index = 0;
      for (int i = 0; i < total; i++) {
         this.scratch[index % TICKS]++;
         index += Math.max(interval, 1);
         if (remainder > 0) {
            index++;
            remainder--;
         }
      }
   }

   private void efficient(int total) {
      // below half the tick rate the even spacing would leave wide gaps, so fall back to the steady pattern
      if (total < TICKS / 2) {
         this.stabilized(total);
         return;
      }
      for (int i = 0; i < total; i++) {
         this.scratch[i * 2 % TICKS]++;
      }
   }

   private void spamming(int total) {
      for (int i = 0; i < total; i++) {
         this.scratch[this.random.nextInt(TICKS)]++;
      }
   }

   private void normal(int total) {
      if (total <= 0) {
         return;
      }
      // Gaussian gaps around the mean gap, then scaled back to the second so the count survives the rounding
      double mean = (double)TICKS / total;
      double deviation = Math.max(0.4, mean * 0.3);
      double[] gaps = new double[total];
      double sum = 0.0;
      for (int i = 0; i < total; i++) {
         gaps[i] = Math.max(0.25, mean + this.random.nextGaussian() * deviation);
         sum += gaps[i];
      }
      double scale = TICKS / sum;
      double position = 0.0;
      for (int i = 0; i < total; i++) {
         position += gaps[i] * scale;
         int tick = (int)Math.min(TICKS - 1, Math.max(0.0, Math.floor(position)));
         this.scratch[tick]++;
      }
   }

   private void doubleClick(int total) {
      for (int i = 0; i < total; i++) {
         this.scratch[this.random.nextInt(TICKS)] += 2;
      }
   }

   private void drag(int total) {
      // the finger holds the button down the whole travel and cannot click on the way back up
      int travel = 17 + this.random.nextInt(2);
      for (int i = 0; i < total; i++) {
         int best = 0;
         for (int tick = 1; tick < travel; tick++) {
            if (this.scratch[tick] < this.scratch[best]) {
               best = tick;
            }
         }
         this.scratch[best]++;
      }
   }

   private void butterfly(int total) {
      int placed = 0;
      while (placed < total) {
         int free = 0;
         for (int tick = 0; tick < TICKS; tick++) {
            if (this.scratch[tick] == 0) {
               free++;
            }
         }
         if (free == 0) {
            this.scratch[this.random.nextInt(TICKS)]++;
            placed++;
            continue;
         }
         int pick = this.random.nextInt(free);
         for (int tick = 0; tick < TICKS; tick++) {
            if (this.scratch[tick] == 0 && pick-- == 0) {
               // a butterfly click sometimes counts twice; never past the second's total
               int clicks = placed + 2 <= total ? 1 + this.random.nextInt(2) : 1;
               this.scratch[tick] += clicks;
               placed += clicks;
               break;
            }
         }
      }
   }
}
