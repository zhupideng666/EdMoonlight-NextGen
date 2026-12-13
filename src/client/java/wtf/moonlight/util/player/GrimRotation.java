package wtf.moonlight.util.player;

import java.util.ArrayDeque;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * "Grim" smoothing mode: rotations shaped for GrimAC and AntiCheatAddition loaded on the same server.
 *
 * <p>Every sent delta is a whole number of mouse counts, applied with the vanilla float math of
 * {@code MouseHandler.turnPlayer} + {@code Entity.turn}, relative to the last rotation actually sent. The checks it
 * is built against:
 * <ul>
 *  <li>Grim AimProcessor / Baritone: deltas sit on the sensitivity grid (no random GCD jitter).</li>
 *  <li>Grim AimDuplicateLook, ACA EqualRotation: a zero delta is never produced as a rotation.</li>
 *  <li>Grim AimModulo360: yaw stays continuous (wrapped delta added to the unwrapped yaw).</li>
 *  <li>Grim BadPacketsD, ACA IllegalPitch: pitch clamped to [-90, 90].</li>
 *  <li>Grim DuplicateRotPlace: a |delta yaw| above 2 is never repeated within the last three rotations.</li>
 *  <li>ACA AimStep: if one axis moves more than 1 degree the other moves at least one count.</li>
 *  <li>ACA ScaffoldRotation (sudden &gt;35, sum &gt;360/s, squared-deviation sum &gt;70, more than 4 steps &gt;20)
 *  and AutoPotion (pitch jump &gt;40): step capped at 34 degrees, acceleration limited, and while a block is in
 *  hand the last second of sent magnitudes is kept inside those limits.</li>
 *  <li>ACA InventoryRotation: no rotation change while a container screen is open.</li>
 * </ul>
 */
public final class GrimRotation implements InstanceAccess {
   public static final String MODE = "Grim";

   private static final double MAX_STEP = 34.0;
   private static final double FINISH_DISTANCE = 3.0;
   private static final double AIM_STEP_AXIS = 0.9;
   private static final double DUPLICATE_YAW_MIN = 2.0;
   private static final long WINDOW_MS = 1000L;
   private static final double SUM_LIMIT = 330.0;
   private static final double SSE_LIMIT = 55.0;
   private static final double LARGE_STEP = 20.0;
   private static final int LARGE_STEP_LIMIT = 4;

  /** {time ms, great-circle magnitude} of each rotation packet sent within the last second. */
   private static final ArrayDeque<double[]> window = new ArrayDeque<>();
   private static final float[] recentAbsYaw = new float[]{-1.0F, -1.0F, -1.0F};
   private static int sentCount;
   private static int easeFor = -1;
   private static double ease;
   private static int yawNudgeDir = 1;
   private static int pitchNudgeDir = 1;
   private static int nudges;

   private GrimRotation() {
   }

   public static synchronized float[] step(float[] passedCurrent, float[] target, float hSpeed, float vSpeed) {
      float[] base = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2 ? RotationUtil.serverRotation : passedCurrent;
      if (mc.player == null || base == null || base.length < 2) {
         return new float[]{target[0], Mth.clamp(target[1], -90.0F, 90.0F)};
      }

      float[] hold = new float[]{base[0], base[1]};
      if (mc.gui.screen() instanceof AbstractContainerScreen<?>) {
         return hold;
      }

      double dYaw = Mth.wrapDegrees(target[0] - base[0]);
      double dPitch = Mth.clamp(target[1], -90.0F, 90.0F) - base[1];
      double dist = Math.hypot(dYaw, dPitch);
      double unit = unitStep();
      if (dist < unit * 0.5) {
         return hold;
      }

      double m = dist > FINISH_DISTANCE ? dist * ease() : dist;
      m = Math.min(m, MAX_STEP);
      m = Math.min(m, accelLimit());
      double sx = dYaw * m / dist;
      double sy = dPitch * m / dist;

      double k = 1.0;
      double hCap = Math.max(1.0F, hSpeed);
      double vCap = Math.max(1.0F, vSpeed);
      if (Math.abs(sx) > hCap) k = Math.min(k, hCap / Math.abs(sx));
      if (Math.abs(sy) > vCap) k = Math.min(k, vCap / Math.abs(sy));
      sx *= k;
      sy *= k;

  // While a block is in hand, keep the last second of magnitudes inside ACA ScaffoldRotation's limits.
      double cap = MAX_STEP;
      if (holdingBlock()) {
         double[] budget = placeBudget();
         cap = Math.min(cap, budget[1]);
         double want = Math.hypot(sx, sy);
         if (want < budget[0]) {
  // A step this small would push the squared-deviation sum over; take the smallest allowed step instead
  // (never past the target), or wait for the window to drain.
            if (dist < budget[0] || budget[0] > cap) {
               return hold;
            }
            double grow = budget[0] / Math.max(want, 1.0E-6);
            sx *= grow;
            sy *= grow;
         }
      }
      if (cap <= unit * 0.5) {
         return hold;
      }

      int ny = (int)Math.round(sx / unit);
      int np = (int)Math.round(sy / unit);
      for (int i = 0; i < 8; i++) {
         double mag = magnitude(base[0], base[1], apply(base[0], ny, unit), clampPitch(apply(base[1], np, unit)));
         if (mag <= cap && Math.abs(ny * unit) < MAX_STEP) break;
         double f = Math.min(cap / Math.max(mag, 1.0E-6), (MAX_STEP - 0.01) / Math.max(Math.abs(ny * unit), 1.0E-6));
         f = Math.min(f, 0.999);
         ny = (int)(ny * f);
         np = (int)(np * f);
      }

  // Grim DuplicateRotPlace: |delta yaw| above 2 must not repeat a recent one.
      for (int i = 0; i < 4 && Math.abs(ny * unit) > DUPLICATE_YAW_MIN && isRecentYaw(Math.abs(apply(base[0], ny, unit) - base[0])); i++) {
         ny -= Integer.signum(ny);
      }

  // ACA AimStep: never move one axis by more than 1 degree while the other stays still.
      float pitchAfter = clampPitch(apply(base[1], np, unit));
      if (Math.abs(ny * unit) > AIM_STEP_AXIS && pitchAfter == base[1] && Math.abs(base[1]) < 90.0F) {
         int dir = dPitch != 0.0 ? (int)Math.signum(dPitch) : pitchNudgeDir;
         if (Math.abs(clampPitch(apply(base[1], dir, unit))) >= 90.0F) dir = -dir;
         np = dir;
         nudge();
      }
      if (Math.abs(np * unit) > AIM_STEP_AXIS && ny == 0) {
         ny = dYaw != 0.0 ? (int)Math.signum(dYaw) : yawNudgeDir;
         nudge();
      }

      if (ny == 0 && np == 0) {
         return hold;
      }
      return new float[]{apply(base[0], ny, unit), clampPitch(apply(base[1], np, unit))};
   }

  /** Called for every outgoing movement packet carrying a rotation, with the previously sent rotation. */
   public static synchronized void onRotationSent(float[] previous, float yaw, float pitch) {
      if (previous == null || previous.length < 2) return;
      double mag = magnitude(previous[0], previous[1], yaw, pitch);
      if (mag <= 0.0) return;
      long now = System.currentTimeMillis();
      window.addLast(new double[]{now, mag});
      prune(now);
      recentAbsYaw[2] = recentAbsYaw[1];
      recentAbsYaw[1] = recentAbsYaw[0];
      recentAbsYaw[0] = Math.abs(yaw - previous[0]);
      sentCount++;
   }

   public static synchronized void reset() {
      window.clear();
      recentAbsYaw[0] = recentAbsYaw[1] = recentAbsYaw[2] = -1.0F;
   }

  /** Vanilla: yaw += (float)(counts * sens) * 0.15F with sens = (s * 0.6 + 0.2)^3 * 8. */
   private static double unitStep() {
      double s = mc.options.sensitivity().get() * 0.6F + 0.2F;
      return (float)(s * s * s * 8.0) * 0.15F;
   }

   private static float apply(float value, int counts, double unit) {
      if (counts == 0) return value;
      double s = mc.options.sensitivity().get() * 0.6F + 0.2F;
      float delta = (float)(counts * (s * s * s * 8.0)) * 0.15F;
      return value + delta;
   }

   private static float clampPitch(float pitch) {
      return Mth.clamp(pitch, -90.0F, 90.0F);
   }

  /** Same per-tick ease factor between two sent rotations, so repeated calls in one tick agree. */
   private static double ease() {
      if (easeFor != sentCount) {
         easeFor = sentCount;
         ease = ThreadLocalRandom.current().nextDouble(0.55, 0.8);
      }
      return ease;
   }

   private static double accelLimit() {
      prune(System.currentTimeMillis());
      double last = 0.0;
      double[] e = window.peekLast();
      if (e != null && System.currentTimeMillis() - (long)e[0] <= 150L) last = e[1];
      return Math.max(last, 4.0) * 1.8 + 4.0;
   }

  /** {smallest, largest} next magnitude that keeps the last second inside ACA ScaffoldRotation's limits. */
   private static double[] placeBudget() {
      prune(System.currentTimeMillis());
      int n = 0;
      int large = 0;
      double s1 = 0.0;
      double s2 = 0.0;
      for (double[] e : window) {
         n++;
         s1 += e[1];
         s2 += e[1] * e[1];
         if (e[1] > LARGE_STEP) large++;
      }
      double cap = SUM_LIMIT - s1;
      double low = 0.0;
      if (large >= LARGE_STEP_LIMIT) cap = Math.min(cap, LARGE_STEP - 0.5);
      if (n > 0) {
  // SSE(window + m) = s2 + m^2 - (s1 + m)^2 / (n + 1) <= limit
         double a = (double)n / (n + 1);
         double b = -2.0 * s1 / (n + 1);
         double c = s2 - s1 * s1 / (n + 1) - SSE_LIMIT;
         double disc = b * b - 4.0 * a * c;
         if (disc < 0.0) {
  // Already over: the mean is the step that lowers the deviation sum the most.
            low = s1 / n;
            cap = Math.min(cap, low);
         } else {
            low = Math.max(0.0, (-b - Math.sqrt(disc)) / (2.0 * a));
            cap = Math.min(cap, (-b + Math.sqrt(disc)) / (2.0 * a));
         }
      }
      return new double[]{low, Math.max(0.0, cap)};
   }

   private static void prune(long now) {
      while (!window.isEmpty() && now - (long)window.peekFirst()[0] > WINDOW_MS) {
         window.pollFirst();
      }
   }

   private static boolean isRecentYaw(float absYaw) {
      for (float f : recentAbsYaw) {
         if (f >= 0.0F && Math.abs(f - absYaw) < 1.0E-4F) return true;
      }
      return false;
   }

   private static void nudge() {
      if (++nudges % 8 == 0) {
         yawNudgeDir = -yawNudgeDir;
         pitchNudgeDir = -pitchNudgeDir;
      }
   }

   private static boolean holdingBlock() {
      return mc.player.getMainHandItem().getItem() instanceof BlockItem || mc.player.getOffhandItem().getItem() instanceof BlockItem;
   }

  /** Great-circle angle between two rotations, as AntiCheatAddition computes it. */
   private static double magnitude(float yaw1, float pitch1, float yaw2, float pitch2) {
      double yawDelta = Mth.wrapDegrees((double)yaw2 - yaw1);
      if (yawDelta == 0.0 && pitch1 == pitch2) return 0.0;
      double p1 = Math.toRadians(pitch1);
      double p2 = Math.toRadians(pitch2);
      double dot = Math.cos(p1) * Math.cos(p2) * Math.cos(Math.toRadians(yawDelta)) + Math.sin(p1) * Math.sin(p2);
      return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
   }
}
