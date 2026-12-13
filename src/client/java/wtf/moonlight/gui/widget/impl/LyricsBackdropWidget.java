package wtf.moonlight.gui.widget.impl;

import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.display.LyricsHud;
import wtf.moonlight.util.render.engine.Draw2D;
import static wtf.moonlight.util.render.ColorUtil.withAlpha;

/**
 * Lyrics 的全屏频谱（Fullscreen Visualizer）：铺满屏幕下半部分，低频在中间、高频往两边（左右镜像）。
 * 在 WidgetManager 里最先注册，所以画在其它 HUD 元素下面。数据、颜色、淡入淡出都来自 LyricsWidget，这里只负责画。
 * 宽高为 0：编辑器和拖动都碰不到它。
 */
public class LyricsBackdropWidget extends Widget {
  /** 大约每隔这么宽一根条（GUI 单位）。 */
   private static final float PITCH = 7.0F;
   private static final float GAP = 2.0F;
  /** 全屏铺开面积大，同样的不透明度看起来更重：整体再打个折。 */
   private static final float OPACITY_SCALE = 0.8F;
   private float[] bars = new float[0];

   public LyricsBackdropWidget() {
      super("Lyrics Backdrop");
      this.width = 0.0F;
      this.height = 0.0F;
   }

   private LyricsHud hud() {
      return INSTANCE.getModuleManager().getModule(LyricsHud.class);
   }

   private LyricsWidget lyrics() {
      return INSTANCE.getWidgetManager().get(LyricsWidget.class);
   }

   @Override
   protected void updateSize() {
      this.width = 0.0F;
      this.height = 0.0F;
   }

   @Override
   public boolean shouldRender() {
      LyricsHud hud = this.hud();
      LyricsWidget lyrics = this.lyrics();
      return hud != null && lyrics != null && hud.visualizer.get() && hud.fullscreenViz.get() && lyrics.shouldRender() && lyrics.visibility() > 0.004F;
   }

   @Override
   public void onShader(Shader2DEvent event) {
   }

   @Override
   public void render() {
      LyricsHud hud = this.hud();
      LyricsWidget lyrics = this.lyrics();
      float opacity = hud.vizOpacity.getValue() * OPACITY_SCALE * lyrics.visibility();
      if (opacity <= 0.004F || this.sr == null) {
         return;
      }

      float sw = this.sr.getScaledWidth();
      float sh = this.sr.getScaledHeight();
      float maxH = sh / 2.0F;
      float[] levels = lyrics.vizLevels();
  // 半边的条数：每边从中间（最低频）排到边缘（最高频）
      int half = Math.max(8, Math.round(sw / 2.0F / PITCH));
      float bw = (sw - GAP * (half * 2 - 1)) / (half * 2);
      if (bw <= 0.5F) {
         return;
      }

      int rgb = lyrics.vizRgb(hud);
      int base = withAlpha(rgb, opacity);
      int top = withAlpha(rgb, 0.0F);
      float r = bw / 2.0F;
      float center = sw / 2.0F;
      if (this.bars.length < half * 10) {
         this.bars = new float[half * 10];
      }
      int count = 0;
      for (int i = 0; i < half; i++) {
         float level = sample(levels, half == 1 ? 0.0F : (float)i / (half - 1) * (levels.length - 1));
         float bh = maxH * level;
         if (bh < 0.8F) {
            continue;
         }

         float y = sh - bh;
  // 往下多画一个圆头，底端的圆角落在屏幕外
         float rightX = center + GAP / 2.0F + i * (bw + GAP);
         float leftX = center - GAP / 2.0F - (i + 1) * bw - i * GAP;
         int o = count++ * 5;
         this.bars[o] = rightX;
         this.bars[o + 1] = y;
         this.bars[o + 2] = bw;
         this.bars[o + 3] = bh + r;
         this.bars[o + 4] = r;
         o = count++ * 5;
         this.bars[o] = leftX;
         this.bars[o + 1] = y;
         this.bars[o + 2] = bw;
         this.bars[o + 3] = bh + r;
         this.bars[o + 4] = r;
      }
      Draw2D.roundGradientBars(this.bars, count, top, base);
   }

  /** Catmull-Rom 插值：24 个频段铺成上百根条时是一条平滑的轮廓，不会一段一段地台阶。 */
   private static float sample(float[] v, float pos) {
      int i = (int)Math.floor(pos);
      float t = pos - i;
      float p0 = v[Math.max(0, i - 1)];
      float p1 = v[Math.max(0, Math.min(v.length - 1, i))];
      float p2 = v[Math.min(v.length - 1, i + 1)];
      float p3 = v[Math.min(v.length - 1, i + 2)];
      float t2 = t * t;
      float t3 = t2 * t;
      float out = 0.5F * (2.0F * p1 + (p2 - p0) * t + (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * t2 + (3.0F * p1 - p0 - 3.0F * p2 + p3) * t3);
      return Math.max(0.0F, Math.min(1.0F, out));
   }

}
