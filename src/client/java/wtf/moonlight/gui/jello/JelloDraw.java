package wtf.moonlight.gui.jello;

import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/** Jello 共用绘制：圆角卡片（可带模糊）、柔影文字、Sigma 的缓动函数。坐标都是 GUI 单位。 */
public final class JelloDraw {
   private JelloDraw() {
   }

   /** Jello 卡片：外圈柔影 + 可选背景模糊 + 面板色（alpha = 面板不透明度）。 */
   public static void card(float x, float y, float w, float h, float radius, boolean blur, int panel, float alpha) {
      Draw2D.shadow(x, y, w, h, radius, 8.0F, JelloTheme.alpha(0x40000000, alpha));
      if (blur) {
         Draw2D.blur(x, y, w, h, radius, alpha);
      }

      Draw2D.round(x, y, w, h, radius, JelloTheme.alpha(panel, alpha));
   }

   /** Sigma ActiveMods / InfoHUD 的文字柔影：文字背后一团很淡的白色模糊光。 */
   public static void textGlow(float x, float y, float w, float h, int color) {
      Draw2D.shadow(x, y + h * 0.15F, w, h * 0.7F, h * 0.35F, h * 0.9F, color);
   }

   /** Coords 用的黑色描影：同一行字往右下偏半像素先画一遍。 */
   public static void shadowText(FontRenderer font, String text, float x, float y, int color, int shadow) {
      font.drawStringNoFormat(text, x + 0.5F, y + 0.5F, shadow, false);
      font.drawStringNoFormat(text, x, y, color, false);
   }

   public static void text(FontRenderer font, String text, float x, float y, int color) {
      font.drawStringNoFormat(text, x, y, color, false);
   }

   public static void scale(float cx, float cy, float s, Runnable draw) {
      RenderUtil.scaleStart(cx, cy, s);
      try {
         draw.run();
      } finally {
         RenderUtil.scaleEnd();
      }
   }

   // ---- Sigma QuadraticEasing / EasingFunctions，参数都归一到 0..1 ----

   public static float easeInOutQuad(float t) {
      t = clamp(t);
      return t < 0.5F ? 2.0F * t * t : -1.0F + (4.0F - 2.0F * t) * t;
   }

   public static float easeInQuad(float t) {
      t = clamp(t);
      return t * t;
   }

   public static float easeOutQuad(float t) {
      t = clamp(t);
      return t * (2.0F - t);
   }

   public static float easeOutBack(float t) {
      t = clamp(t) - 1.0F;
      float s = 1.70158F;
      return t * t * ((s + 1.0F) * t + s) + 1.0F;
   }

   public static float clamp(float t) {
      return t < 0.0F ? 0.0F : t > 1.0F ? 1.0F : t;
   }

   /** Sigma Animation：按毫秒时长朝目标方向推进的 0..1 进度。 */
   public static final class Anim {
      private final long forwardMs;
      private final long backwardMs;
      private float value;
      private boolean forward;
      private long last = System.currentTimeMillis();

      public Anim(long forwardMs, long backwardMs) {
         this.forwardMs = Math.max(1L, forwardMs);
         this.backwardMs = Math.max(1L, backwardMs);
      }

      public Anim(long ms) {
         this(ms, ms);
      }

      public Anim forward(boolean forward) {
         this.tick();
         this.forward = forward;
         return this;
      }

      public boolean isForward() {
         return this.forward;
      }

      public float get() {
         this.tick();
         return this.value;
      }

      public void set(float v) {
         this.value = clamp(v);
         this.last = System.currentTimeMillis();
      }

      private void tick() {
         long now = System.currentTimeMillis();
         long dt = now - this.last;
         this.last = now;
         if (this.forward) {
            this.value = Math.min(1.0F, this.value + dt / (float)this.forwardMs);
         } else {
            this.value = Math.max(0.0F, this.value - dt / (float)this.backwardMs);
         }
      }
   }
}
