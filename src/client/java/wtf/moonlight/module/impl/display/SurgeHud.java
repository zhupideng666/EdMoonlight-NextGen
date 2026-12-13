package wtf.moonlight.module.impl.display;

import java.awt.Color;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.LumenFont;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Surge-NG b50（today.surge）HUD 的公共部分：配色（HUD.getColor）、字体（FontManager）、动画（AnimationUtils / SmoothAnimationTimer）。
 * Surge 的 GlyphPageFontRenderer 与 Lumen 同源，字体都用 LumenFont 画；ttf 子集在 font/lumen/surge_*.ttf，
 * siyuan16 由 _tmp/fluxhud/repack16.py 拆页（只打包了前 5 页 = 拉丁/符号，玩家名够用）。
 * 配色设置放在 Arraylist 的 Surge 样式里，水印 / TabGUI / 坐标 / 药水共用。
 */
public final class SurgeHud implements InstanceAccess {
  /** HudRenderer.potionHeight：Surge 药水列表的高度，Surge 通知从它上面开始堆。 */
   public static float potionHeight;
   private SurgeHud() {
   }

  // ---------------------------------------------------------------- fonts

  /** 统一 Surge 的 BaseFontRender：GlyphPageFontRenderer 或原版字体。 */
   public interface Font {
      int width(String text);

      int height();

      void draw(String text, float x, float y, int color, boolean shadow);
   }

   private static Font glyph(LumenFont f) {
      return new Font() {
         @Override
         public int width(String text) {
            return f.getStringWidth(text);
         }

         @Override
         public int height() {
            return f.getFontHeight();
         }

         @Override
         public void draw(String text, float x, float y, int color, boolean shadow) {
            if ((color >>> 24) < 8 && (color >>> 24) != 0) {
               return;
            }

            f.drawString(text, x, y, color, shadow);
         }
      };
   }

   private static final Font VANILLA = new Font() {
      @Override
      public int width(String text) {
         return mc.font.width(text);
      }

      @Override
      public int height() {
         return 9;
      }

      @Override
      public void draw(String text, float x, float y, int color, boolean shadow) {
         if ((color >>> 24) < 8 && (color >>> 24) != 0) {
            return;
         }

         RenderUtil.drawVanillaString(mc.font, text, x, y, color, shadow);
      }
   };

   public static LumenFont ttf(String file, int size) {
      return LumenFont.ttf(file, size);
   }

  /** fontManager.normal = arialb.ttf 17。 */
   public static LumenFont normal() {
      return LumenFont.ttf("surge_arialb", 17);
   }

  /** fontManager.normalB = arial.ttf 25。 */
   public static LumenFont normalB() {
      return LumenFont.ttf("surge_arial", 25);
   }

   public static LumenFont opensans(int size) {
      return LumenFont.ttf("opensans", size);
   }

   public static LumenFont verdanab20() {
      return LumenFont.ttf("surge_verdanab", 20);
   }

   public static LumenFont icon(int size) {
      return LumenFont.ttf("surge_icon", size);
   }

   public static LumenFont icon2(int size) {
      return LumenFont.ttf("surge_icon2", size);
   }

   public static LumenFont roboto16() {
      return LumenFont.ttf("surge_roboto", 16);
   }

   public static LumenFont wqy18() {
      return LumenFont.ttf("surge_wqy", 18);
   }

   public static LumenFont siyuan16() {
      return LumenFont.cached("siyuan", 16);
   }

   private static ArrayListMod list() {
      return Client.INSTANCE.getModuleManager().getModule(ArrayListMod.class);
   }

  /** HUD.getFontRenderer：Smooth Font 开 = normal，关 = 原版字体。 */
   public static Font font() {
      return list().surgeSmoothFont.get() ? glyph(normal()) : VANILLA;
   }

  /** HUD.getWatermarkFontRenderer。 */
   public static Font watermarkFont() {
      return list().surgeSmoothFont.get() ? glyph(normalB()) : VANILLA;
   }

   public static boolean smooth() {
      return list().surgeSmoothFont.get();
   }

  // ---------------------------------------------------------------- color

  /** HSB(0.1, 1, 1)：Surge HUD Color 的默认值。 */
   public static final Color DEFAULT_COLOR = Color.getHSBColor(0.1F, 1.0F, 1.0F);

  /** HUD.getColor(ms, count, currentMillis)。 */
   public static int color(int count) {
      ArrayListMod mod = list();
      int base = mod.surgeColor.getValue().getRGB() | 0xFF000000;
      long now = System.currentTimeMillis();
      long ms = (long)(mod.surgeFadeSpeed.getValue() * 1000.0F);
      switch (mod.surgeColorMode.getValue()) {
         case "Rainbow": {
  // ColorValue.getColor(count * 10, false)，rainbowSpeed 10：hue = ceil(ms / 5.1 + offset) % 360
            float[] hsb = Color.RGBtoHSB(base >> 16 & 255, base >> 8 & 255, base & 255, null);
            float hue = (float)(Math.ceil(now / 5.1 + count * 10L) % 360.0) / 360.0F;
            return Color.HSBtoRGB(hue, hsb[1], hsb[2]) | 0xFF000000;
         }
         case "Fade": {
            float offset = (now - count * -100L) % ms / (ms / 2.0F);
            return blend(base, darker(base, 60), offset);
         }
         case "Blend": {
            float offset = (now - count * -100L) % ms / (ms / 2.0F);
            return blend(base, mod.surgeSecondColor.getValue().getRGB() | 0xFF000000, offset);
         }
         default:
            return base;
      }
   }

  /** RenderUtils.colorBlendBetween。 */
   public static int blend(int color1, int color2, float offset) {
      if (offset > 1.0F) {
         offset = 1.0F - offset % 1.0F;
      }

      double invert = 1.0 - offset;
      int r = (int)((color1 >> 16 & 0xFF) * invert + (color2 >> 16 & 0xFF) * offset);
      int g = (int)((color1 >> 8 & 0xFF) * invert + (color2 >> 8 & 0xFF) * offset);
      int b = (int)((color1 & 0xFF) * invert + (color2 & 0xFF) * offset);
      int a = (int)((color1 >> 24 & 0xFF) * invert + (color2 >> 24 & 0xFF) * offset);
      return (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
   }

  /** RenderUtils.darker(int, int)。 */
   public static int darker(int hex, int factor) {
      float alpha = hex >> 24 & 255;
      float red = Math.max((hex >> 16 & 255) - (hex >> 16 & 255) / (100.0F / factor), 0.0F);
      float green = Math.max((hex >> 8 & 255) - (hex >> 8 & 255) / (100.0F / factor), 0.0F);
      float blue = Math.max((hex & 255) - (hex & 255) / (100.0F / factor), 0.0F);
      return (int)alpha << 24 | (int)red << 16 | (int)green << 8 | (int)blue;
   }

  /** RenderUtils.reAlpha。 */
   public static int reAlpha(int color, float alpha) {
      int a = Math.max(0, Math.min(255, (int)(alpha * 255.0F)));
      return a << 24 | color & 0xFFFFFF;
   }

  // ---------------------------------------------------------------- animation

  /** Surge.delta：一帧的耗时（毫秒）。一帧里会调用很多次，这里用平均帧率换算（几百帧时逐帧计时不稳）。 */
   public static float delta() {
      return Math.min(100.0F, 1000.0F / Math.max(1, mc.getFps()));
   }

  /** AnimationUtils.getAnimationState。 */
   public static float approach(float animation, float target, float speed) {
      float add = delta() * (speed / 1000.0F);
      if (animation < target) {
         return Math.min(target, animation + add);
      }

      return Math.max(target, animation - add);
   }

  /** AnimationUtils.smoothAnimation。 */
   public static float smooth(float ani, float target, float speed, float scale) {
      return approach(ani, target, Math.max(10.0F, Math.abs(ani - target) * speed) * scale);
   }

  /** SmoothAnimationTimer.update（speed 0.4，初值 -1）。返回新值。 */
   public static float timer(float value, float target, boolean increment) {
      float t = increment ? target : 0.0F;
      return approach(value, t, Math.max(10.0F, Math.abs(value - t) * 40.0F) * 0.4F);
   }

  // ---------------------------------------------------------------- scaffold block count

   private static float blockAlpha;
   private static float blockY;

  /** HudRenderer.renderBlockCount：Scaffold 开着时屏幕下方的 "n blocks" 小黑框 + 向下箭头，开关时淡入淡出、上下滑动。 */
   public static void drawBlockCount(float width, float height, boolean state, int blockCount) {
      blockAlpha = approach(blockAlpha, state ? 0.8F : 0.0F, 10.0F);
      blockY = approach(blockY, state ? 0.0F : 20.0F, Math.max(10.0F, Math.abs(blockY - (state ? 0.0F : 20.0F)) * 50.0F * 0.5F));
      float trueHeight = 70.0F;
      if (blockAlpha <= 0.2F) {
         return;
      }

      String cunt = "  block" + (blockCount > 1 ? "s " : "  ");
      LumenFont font = opensans(16);
      LumenFont font2 = opensans(13);
      String num = Integer.toString(blockCount);
      float length = font.getStringWidth(num) + font2.getStringWidth(cunt);
      int black = reAlpha(-16711423, blockAlpha);
      RenderUtil.drawRoundedRect(width / 2.0F - length / 2.0F, height - trueHeight + blockY, length, 15.0F, 2.0F, black, 0.5F, black);
  // RenderUtils.drawAndRotateArrow(x, y, 10, false)：(0,0) (5,5) (10,0) 的倒三角
      float ax = width / 2.0F - 5.0F;
      float ay = height - (trueHeight - 15.0F) + blockY;
      wtf.moonlight.util.render.engine.Draw2D.triangle(ax, ay, ax + 5.0F, ay + 5.0F, ax + 10.0F, ay, black);
      font.drawString(num, width / 2.0F - (length / 2.0F - 1.0F), height - (trueHeight - 2.0F) + blockY, reAlpha(-65794, Math.min(1.0F, blockAlpha + 0.25F)));
      float a2 = Math.max(0.0F, Math.min(1.0F, blockAlpha - 0.1F));
      if (a2 >= 0.05F) {
         font2.drawString(cunt, width / 2.0F - length / 2.0F + font.getStringWidth(num) - 0.5F, height - (trueHeight - 3.5F) + blockY, reAlpha(-65794, a2));
      }
   }
}
