package wtf.moonlight.util.render.animations;

import java.awt.Color;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * 可复用的界面动画（ChestStealer 的 Silent Chest View 用的就是这些，Lua 的 animation.* 也直接调用）。
 * 进度一律 0..1。
 */
public final class UiEffects {
   /** 点击波纹时长（毫秒）。 */
   public static final long RIPPLE_MS = 420L;
   /** 弹出 / 收回时长（秒）。 */
   public static final float POP_OPEN_TIME = 0.26F;
   public static final float POP_CLOSE_TIME = 0.17F;
   /** 弹出起点 / 收回终点的尺寸（相对完整尺寸）。 */
   public static final float POP_MIN_SCALE = 0.45F;

   private UiEffects() {
   }

   public static float easeOutCubic(float t) {
      float x = clamp(t);
      return 1.0F - (1.0F - x) * (1.0F - x) * (1.0F - x);
   }

   /** 打开曲线：缓出并在结尾轻轻回弹（from 是半途换方向时的起始值）。 */
   public static float popOpen(float from, float t) {
      float u = clamp(t) - 1.0F;
      float back = 1.0F + 2.2F * u * u * u + 1.2F * u * u;
      return from + (1.0F - from) * back;
   }

   /** 收回曲线：先慢后快。 */
   public static float popClose(float from, float t) {
      float x = clamp(t);
      return from * (1.0F - x * x);
   }

   /** 前半段淡入（打开）/ 后半段淡出（关闭），中间不透明。 */
   public static float popAlpha(float value) {
      float f = clamp(value / 0.5F);
      return f * f * (3.0F - 2.0F * f);
   }

   public static float popScale(float value) {
      return POP_MIN_SCALE + (1.0F - POP_MIN_SCALE) * value;
   }

   /**
    * Silent Chest View 的点击波纹：从中心放大的圆角方块，先亮后淡。
    * (cx, cy) 中心，size 完全展开时的边长（槽位是 18），progress 0..1，color 的 alpha 再乘 85/255 的峰值。
    */
   public static void ripple(float cx, float cy, float size, float progress, Color color) {
      float p = clamp(progress);
      float easeOut = easeOutCubic(p);
      float opacity = (float)Math.sin(Math.PI * Math.min(1.0F, p * 1.12F));
      int alpha = Math.round(85.0F * opacity * color.getAlpha() / 255.0F);
      if (alpha <= 0) {
         return;
      }

      float k = size / 18.0F;
      float s = (3.0F + 15.0F * easeOut) * k;
      float radius = Math.min(s / 2.0F, (9.0F - 6.5F * easeOut) * k);
      RoundedUtil.drawRound(cx - s / 2.0F, cy - s / 2.0F, s, s, radius, new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha));
   }

   /** 槽位按下：0..180ms 内缩小再弹回，返回缩放（1 = 原尺寸）。 */
   public static float press(long elapsedMs) {
      float t = Math.min(1.0F, elapsedMs / 180.0F);
      return 1.0F - 0.16F * (float)Math.sin(Math.PI * t);
   }

   private static float clamp(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }
}
