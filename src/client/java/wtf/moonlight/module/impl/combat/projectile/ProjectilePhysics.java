package wtf.moonlight.module.impl.combat.projectile;

/**
 * 弹射物物理。旧版和箭先位移、乘阻力再减重力；26.2 投掷物先减重力、乘阻力再位移。
 * 纯数学、不依赖 mc，方便离线自测。
 */
public final class ProjectilePhysics {
   public static final double DRAG_AIR = 0.99;
   public static final double DRAG_WATER = 0.8;
   public static final double GRAVITY_THROWABLE = 0.03;
   public static final double GRAVITY_ARROW = 0.05;
   public static final double GRAVITY_POTION = 0.05;
   public static final double GRAVITY_EXP_BOTTLE = 0.07;
  /** 雪球/鸡蛋/珍珠的出手速度（EntityThrowable 默认 1.5，inaccuracy 1.0）。 */
   public static final double SPEED_THROWABLE = 1.5;
  /** 满弓箭速（ItemBow：power * 2 * 1.5）。 */
   public static final double SPEED_ARROW_FULL = 3.0;
  /** 原版生成点：眼睛向右手侧 0.16、向下 0.1。 */
   public static final double SPAWN_SIDE = 0.16;
   public static final double SPAWN_DOWN = 0.1;

   private ProjectilePhysics() {
   }

  /** 第 n tick 后的水平位移（n 可为小数，用于反解）。v 为水平初速。 */
   public static double horizontal(double v, double drag, double n) {
      return v * (1.0 - Math.pow(drag, n)) / (1.0 - drag);
   }

  /** 第 n tick 后的竖直位移。v 为竖直初速（向上为正）。 */
   public static double vertical(double v, double gravity, double drag, double n) {
      double k = 1.0 - drag;
      double geo = (1.0 - Math.pow(drag, n)) / k;
      return v * geo - gravity / k * (n - geo);
   }

  /** 水平初速 v 飞到水平距离 d 需要的 tick 数；到不了返回 NaN。 */
   public static double ticksForHorizontal(double v, double drag, double d) {
      if (d <= 0.0) {
         return 0.0;
      }

      double r = 1.0 - d * (1.0 - drag) / v;
      return r <= 1.0E-6 ? Double.NaN : Math.log(r) / Math.log(drag);
   }

  /**
  * 反解三维出手方向，包含射手速度继承。返回 {Minecraft yaw 弧度, 向上为正的仰角, 飞行 tick}。
  * 每 tick 内按原版的直线运动插值，在各段直接解所需发射速度的长度，取最早的正时间解。
  * modernThrowable 表示先重力、再阻力、后位移；旧版投掷物和空气中的箭均传 false。
  */
   public static double[] solveShot(
      double dx, double dy, double dz, double speed, double gravity, double drag, boolean modernThrowable,
      double inheritedX, double inheritedY, double inheritedZ, double maxTicks
   ) {
      if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)
         || !Double.isFinite(speed) || speed <= 0.0 || !Double.isFinite(gravity) || gravity < 0.0
         || !Double.isFinite(drag) || drag <= 0.0 || drag > 1.0
         || !Double.isFinite(inheritedX) || !Double.isFinite(inheritedY) || !Double.isFinite(inheritedZ)
         || !Double.isFinite(maxTicks) || maxTicks <= 0.0 || dx * dx + dy * dy + dz * dz < 1.0E-12) {
         return null;
      }

  // displacement = initialVelocity * gain - (0, drop, 0). Both are linear inside one tick.
      double gain = 0.0;
      double drop = 0.0;
      double stepGain = modernThrowable ? drag : 1.0;
      double gravityStep = gravity * (modernThrowable ? drag : 1.0);
      double stepDrop = modernThrowable ? gravityStep : 0.0;
      double speedSquared = speed * speed;
      for (int tick = 0; tick < maxTicks; tick++) {
         double fractionLimit = Math.min(1.0, maxTicks - tick);
         double nx = dx - inheritedX * gain;
         double ny = dy + drop - inheritedY * gain;
         double nz = dz - inheritedZ * gain;
         double sx = -inheritedX * stepGain;
         double sy = stepDrop - inheritedY * stepGain;
         double sz = -inheritedZ * stepGain;
         double a = sx * sx + sy * sy + sz * sz - speedSquared * stepGain * stepGain;
         double b = 2.0 * (nx * sx + ny * sy + nz * sz - speedSquared * gain * stepGain);
         double c = nx * nx + ny * ny + nz * nz - speedSquared * gain * gain;
         double fraction = firstRoot(a, b, c, fractionLimit);
         if (Double.isFinite(fraction)) {
            double flight = tick + fraction;
            double travelGain = gain + fraction * stepGain;
            if (flight > 1.0E-7 && travelGain > 1.0E-12) {
               double vx = dx / travelGain - inheritedX;
               double vy = (dy + drop + fraction * stepDrop) / travelGain - inheritedY;
               double vz = dz / travelGain - inheritedZ;
               return new double[]{Math.atan2(-vx, vz), Math.atan2(vy, Math.hypot(vx, vz)), flight};
            }
         }

         gain += stepGain;
         drop += stepDrop;
         stepGain *= drag;
         stepDrop = stepDrop * drag + gravityStep;
      }

      return null;
   }

  /** Earliest root inside this tick; the stable quadratic formula also handles near-vertical shots. */
   private static double firstRoot(double a, double b, double c, double limit) {
      if (Math.abs(a) < 1.0E-12 * Math.max(1.0, Math.abs(b))) {
         return Math.abs(b) < 1.0E-14 ? Double.NaN : boundedRoot(-c / b, limit);
      }

      double discriminant = b * b - 4.0 * a * c;
      double tolerance = 1.0E-12 * (b * b + Math.abs(4.0 * a * c));
      if (discriminant < -tolerance) {
         return Double.NaN;
      }

      double q = -0.5 * (b + Math.copySign(Math.sqrt(Math.max(0.0, discriminant)), b));
      if (q == 0.0) {
         return boundedRoot(-b / (2.0 * a), limit);
      }

      double first = boundedRoot(q / a, limit);
      double second = boundedRoot(c / q, limit);
      return Double.isNaN(first) ? second : Double.isNaN(second) ? first : Math.min(first, second);
   }

   private static double boundedRoot(double root, double limit) {
      return root >= -1.0E-9 && root <= limit + 1.0E-9 ? Math.max(0.0, Math.min(limit, root)) : Double.NaN;
   }

  /**
  * Fishing hooks have their own launch and air physics and never inherit the shooter's velocity.
  * Modern casts have horizontal launch speed 0.6 / sqrt(1 + slope^2) + 0.5, with slope clamped
  * to [-5, 5]. The owner-relative spawn offset must already be included in the displacement.
  * Returns {Minecraft yaw, elevation, flight ticks}; only a reachable low arc is accepted.
  */
   public static double[] solveFishingHook(double dx, double dy, double dz, boolean legacy, double maxTicks) {
      if (legacy) {
  // 1.8 moves before gravity, then multiplies all components by 0.92.
         return solveShot(dx, dy, dz, 1.5, 0.04 * 0.92, 0.92, false, 0.0, 0.0, 0.0, maxTicks);
      }
      double distance = Math.hypot(dx, dz);
      if (!Double.isFinite(distance) || distance < 1.0E-5 || !Double.isFinite(dy)
         || !Double.isFinite(maxTicks) || maxTicks <= 0.0) {
         return null;
      }

      double previousTime = 0.0;
      double previousError = Double.POSITIVE_INFINITY;
      for (double time = Math.min(0.25, maxTicks); previousTime < maxTicks; time = Math.min(time + 0.25, maxTicks)) {
         double error = fishingSpeedError(distance, dy, time);
         if (previousError >= 0.0 && error <= 0.0) {
            double lo = previousTime;
            double hi = time;
            for (int iteration = 0; iteration < 30; iteration++) {
               double mid = (lo + hi) * 0.5;
               if (fishingSpeedError(distance, dy, mid) > 0.0) lo = mid;
               else hi = mid;
            }
            double flight = (lo + hi) * 0.5;
            double slope = (dy + fishingDrop(flight)) / distance;
            if (Math.abs(slope) <= 5.0 + 1.0E-8) {
               return new double[]{Math.atan2(-dx, dz), Math.atan(Math.max(-5.0, Math.min(5.0, slope))), flight};
            }
         }
         previousTime = time;
         previousError = error;
      }
      return null;
   }

   private static double fishingSpeedError(double distance, double dy, double ticks) {
      double whole = Math.floor(ticks);
      double power = Math.pow(0.92, whole);
      double gain = (1.0 - power) / 0.08 + (ticks - whole) * power;
      double slope = (dy + fishingDrop(ticks)) / distance;
      return distance / gain - (0.6 / Math.sqrt(1.0 + slope * slope) + 0.5);
   }

  /** Modern hook: gravity before movement, drag after movement, linearly interpolated inside a tick. */
   private static double fishingDrop(double ticks) {
      double whole = Math.floor(ticks);
      double power = Math.pow(0.92, whole);
      double geometric = (1.0 - power) / 0.08;
      return 0.03 / 0.08 * (whole - 0.92 * geometric + (ticks - whole) * (1.0 - 0.92 * power));
   }

  /**
  * 反解出手仰角（弧度，向上为正，只取低弧解）：让弹道在水平距离 dx 处的高度等于 dy。
  * 先 2° 粗扫找第一个变号区间，再二分 maxBisect 次。返回 {仰角, 飞行 tick, 二分次数}；无解返回 null。
  */
   public static double[] solveElevation(double dx, double dy, double speed, double gravity, double drag, int maxBisect, double maxTicks) {
      if (!(dx > 0.05) || !(speed > 0.0) || Double.isNaN(dy) || Double.isInfinite(dy)) {
         return null;
      }

      double prevA = Math.toRadians(-89.0);
      double prevF = heightError(prevA, dx, dy, speed, gravity, drag, maxTicks);
      for (double deg = -87.0; deg <= 89.0; deg += 2.0) {
         double a = Math.toRadians(deg);
         double f = heightError(a, dx, dy, speed, gravity, drag, maxTicks);
         if (!Double.isNaN(prevF) && !Double.isNaN(f) && prevF <= 0.0 && f >= 0.0) {
            double lo = prevA;
            double hi = a;
            int i = 0;
            for (; i < maxBisect && hi - lo > 1.0E-5; i++) {
               double mid = (lo + hi) * 0.5;
               double fm = heightError(mid, dx, dy, speed, gravity, drag, maxTicks);
               if (Double.isNaN(fm) || fm < 0.0) {
                  lo = mid;
               } else {
                  hi = mid;
               }
            }

            double sol = (lo + hi) * 0.5;
            double t = ticksForHorizontal(speed * Math.cos(sol), drag, dx);
            return Double.isNaN(t) ? null : new double[]{sol, t, i};
         }

         prevA = a;
         prevF = f;
      }

      return null;
   }

   private static double heightError(double a, double dx, double dy, double speed, double gravity, double drag, double maxTicks) {
      double t = ticksForHorizontal(speed * Math.cos(a), drag, dx);
      if (Double.isNaN(t) || t > maxTicks) {
         return Double.NaN;
      }

      return vertical(speed * Math.sin(a), gravity, drag, t) - dy;
   }
}
