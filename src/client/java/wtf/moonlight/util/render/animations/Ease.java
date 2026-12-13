package wtf.moonlight.util.render.animations;

import static wtf.moonlight.util.MathUtil.clamp01;

/** 界面动画用的缓动曲线。输入先夹到 0..1，返回值在 t=0 为 0、t=1 为 1。 */
public final class Ease {
   private static final float BACK_OVERSHOOT = 1.70158F;

   private Ease() {
   }

   public static float easeOutCubic(float t) {
      float u = 1.0F - clamp01(t);
      return 1.0F - u * u * u;
   }

   public static float easeInOutCubic(float t) {
      t = clamp01(t);
      return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 3.0) / 2.0F;
   }

  /** Hermite smoothstep：3t² - 2t³。 */
   public static float smoothstep(float t) {
      t = clamp01(t);
      return t * t * (3.0F - 2.0F * t);
   }

  /** 缓出并在结尾冲过 1 再回落（标准回弹量 1.70158）。 */
   public static float easeOutBack(float t) {
      return easeOutBack(t, BACK_OVERSHOOT);
   }

   public static float easeOutBack(float t, float overshoot) {
      float u = clamp01(t) - 1.0F;
      return 1.0F + (overshoot + 1.0F) * u * u * u + overshoot * u * u;
   }
}
