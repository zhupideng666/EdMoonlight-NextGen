package wtf.moonlight.ingameime.gui;

import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * 局内输入法外观（参考系统输入法候选条）：白色圆角卡片 + 发丝描边 + 柔和投影，灰色序号、深色候选、蓝色胶囊标出当前项。
 * 颜色按透明度缓存，稳态绘制不分配。
 */
final class ImeStyle {
   static final float FONT_SIZE = 18.0F;
   static final int CARD = 0xFFFFFF;
   static final int CARD_ALPHA = 250;
   static final int BORDER = 0x000000;
   static final int BORDER_ALPHA = 22;
   static final int SHADOW = 0x000000;
   static final int ACCENT = 0x4F7CF7;
   static final int TEXT = 0x202124;
   static final int INDEX = 0x8A8F98;
   static final int SELECTED_TEXT = 0xFFFFFF;
   static final int PREEDIT = 0xFFFFFF;
   private static final Color[][] cache = new Color[8][];
   private static final int[] cacheRgb = {CARD, BORDER, SHADOW, ACCENT, 0x1E1F24, INDEX, 0, 0};
   private static FontRenderer font;
   static float hair = 0.5F;

   private ImeStyle() {
   }

   static FontRenderer font() {
      if (font == null) {
         font = Fonts.interMedium.get(FONT_SIZE);
      }

      return font;
   }

   /** 每帧开始时算一次：1 物理像素对应的 GUI 单位（发丝线用） */
   static void beginFrame() {
      Minecraft mc = Minecraft.getInstance();
      ScaledResolution sr = new ScaledResolution(mc);
      hair = 1.0F / Math.max(1, sr.getScaleFactor());
   }

   /** Inter 实测度量：让字形视觉中线落在 cy 上的 drawString y（capTop=-3.01+0.131s，baseline=-3.02+0.507s） */
   static float textY(float cy) {
      return cy + 3.015F - 0.319F * FONT_SIZE;
   }

   /** 基线位置（画下划线） */
   static float baseline(float y) {
      return y - 3.02F + 0.507F * FONT_SIZE;
   }

   static int argb(int rgb, float alpha) {
      int a = Math.round(255.0F * Math.max(0.0F, Math.min(1.0F, alpha)));
      return a < 4 ? 0 : a << 24 | rgb;
   }

   /** slot 对应 cacheRgb 里的颜色，alpha 为最终 0..255 */
   static Color color(int slot, int alpha) {
      if (alpha < 3) {
         return null;
      }

      Color[] row = cache[slot];
      if (row == null) {
         row = cache[slot] = new Color[256];
      }

      Color c = row[alpha];
      if (c == null) {
         int rgb = cacheRgb[slot];
         c = row[alpha] = new Color(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, alpha);
      }

      return c;
   }

   static final int SLOT_CARD = 0;
   static final int SLOT_BORDER = 1;
   static final int SLOT_SHADOW = 2;
   static final int SLOT_ACCENT = 3;
   static final int SLOT_DARK = 4;
   static final int SLOT_INDEX = 5;

   /** 白卡片：几层低透明圆角叠出的柔和投影 + 发丝描边 */
   static void card(float x, float y, float w, float h, float r, float a) {
      for (int i = 3; i >= 1; i--) {
         Color s = color(SLOT_SHADOW, Math.round(a * (5 + (3 - i) * 4)));
         if (s != null) {
            RoundedUtil.drawRound(x - i, y - i + 1.0F, w + i * 2, h + i * 2, r + i, s);
         }
      }

      Color bg = color(SLOT_CARD, Math.round(a * CARD_ALPHA));
      Color bd = color(SLOT_BORDER, Math.round(a * BORDER_ALPHA));
      if (bg != null) {
         RoundedUtil.drawRoundOutline(x, y, w, h, r, hair, bg, bd != null ? bd : bg);
      }
   }

   /** 向下的小箭头（候选条末尾的展开提示）：两根旋转 ±35° 的圆头短杆，用和卡片一样的 RoundedUtil 画 */
   static void chevron(float cx, float cy, float size, int slotAlpha) {
      Color c = color(SLOT_INDEX, slotAlpha);
      GuiGraphicsExtractor graphics = RenderContext.graphics();
      if (c == null || graphics == null) {
         return;
      }

      float len = size * 1.25F;
      float t = 1.1F;
      for (int side = -1; side <= 1; side += 2) {
         graphics.pose().pushMatrix();
         // 两臂在箭头尖端（下方中点）相交
         graphics.pose().translate(cx + side * size * 0.5F, cy);
         graphics.pose().rotate((float)Math.toRadians(side * -35.0F));
         RoundedUtil.drawRound(-len / 2.0F, -t / 2.0F, len, t, t / 2.0F, c);
         graphics.pose().popMatrix();
      }
   }

   static float easeOutCubic(float t) {
      float u = 1.0F - Math.max(0.0F, Math.min(1.0F, t));
      return 1.0F - u * u * u;
   }
}
