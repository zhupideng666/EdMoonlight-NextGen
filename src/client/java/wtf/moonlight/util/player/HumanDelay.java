package wtf.moonlight.util.player;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 像真人的点击间隔：人点鼠标的间隔集中在中间、偶尔很快或很慢（截断正态），
 * 时不时还会停下来看一眼（Pause Chance / Pause Time）。均匀随机的间隔分布是平的，反作弊统计里一眼能看出来。
 */
public final class HumanDelay {
   private HumanDelay() {
   }

   /** [lo, hi] 内的截断正态，均值在中点、标准差为区间的 1/4（约 95% 落在区间内，越界重抽）。 */
   public static double gaussian(double lo, double hi) {
      if (hi <= lo) {
         return lo;
      }

      ThreadLocalRandom random = ThreadLocalRandom.current();
      double mid = (lo + hi) / 2.0;
      double sd = (hi - lo) / 4.0;
      for (int i = 0; i < 8; i++) {
         double v = mid + random.nextGaussian() * sd;
         if (v >= lo && v <= hi) {
            return v;
         }
      }

      return random.nextDouble(lo, hi);
   }

   /** 以 center 为中心、±jitter 的截断正态，结果不小于 0。 */
   public static long around(double center, double jitter) {
      return Math.max(0L, Math.round(jitter <= 0.0 ? center : gaussian(center - jitter, center + jitter)));
   }

   /** 按 chancePercent 的概率返回一段 [lo, hi] 的停顿，否则 0。 */
   public static long pause(double chancePercent, double lo, double hi) {
      if (chancePercent <= 0.0 || ThreadLocalRandom.current().nextDouble(100.0) >= chancePercent) {
         return 0L;
      }

      return Math.round(gaussian(Math.min(lo, hi), Math.max(lo, hi)));
   }

   /** 把延迟按 [0.85, 1.35] 倍随机拉伸（开箱、关箱这类"反应时间"）。 */
   public static long reaction(double base) {
      return base <= 0.0 ? 0L : Math.round(base * gaussian(0.85, 1.35));
   }

   public static boolean chance(double percent) {
      return percent > 0.0 && ThreadLocalRandom.current().nextDouble(100.0) < percent;
   }
}
