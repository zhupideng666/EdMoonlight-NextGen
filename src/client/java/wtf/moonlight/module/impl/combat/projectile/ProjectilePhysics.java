package wtf.moonlight.module.impl.combat.projectile;

/**
 * 原版 1.8 弹射物物理（与 Trajectories.simulate 同一模型）：每 tick 先按当前速度位移，再乘阻力（空气 0.99 / 水 0.8），再减重力。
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
