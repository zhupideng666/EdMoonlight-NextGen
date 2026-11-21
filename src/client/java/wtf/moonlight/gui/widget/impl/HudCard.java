package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * Keybinds / Potions 卡片共用的版式：标题带（图标列 + 标题 + 数量胶囊）、行（图标列 + 名字 + 右侧键帽胶囊）。
 * 图标列中心、名字起点与标题的图标中心、标题起点对齐；行区上下留白相等，行内容垂直居中。
 */
final class HudCard {
   static final float PAD = 6.0F;
   static final float HEADER_H = 18.0F;
   static final float ROW_H = 15.0F;
   /** 分隔线下、最后一行下的留白（相等，行区内容居中）。 */
   static final float LIST_PAD = 3.0F;
   static final float RADIUS = 6.0F;
   /** 图标列宽：图标中心 = x + PAD + ICON_COL / 2，名字/标题起点 = x + PAD + ICON_COL + ICON_GAP。 */
   static final float ICON_COL = 10.0F;
   static final float ICON_GAP = 4.0F;
   static final float TEXT_X = PAD + ICON_COL + ICON_GAP;
   static final float CHIP_H = 10.0F;
   static final float CHIP_PAD = 4.0F;
   static final float SPEED = 16.0F;
   static final float OFF_15 = textOffset(15.0F);
   static final float OFF_14 = textOffset(14.0F);
   static final float OFF_13 = textOffset(13.0F);
   static final float OFF_12 = textOffset(12.0F);

   private HudCard() {
   }

   /** 让一行 cap 高度在给定中线上垂直居中时 drawString 需要的 y 偏移（Inter：capTop = -3.01 + 0.131*size，baseline = -3.02 + 0.507*size）。 */
   static float textOffset(float size) {
      float capTop = -3.01F + 0.131F * size;
      float baseline = -3.02F + 0.507F * size;
      return -(baseline - capTop) / 2.0F - capTop;
   }

   static float approach(float current, float target, float k) {
      float next = current + (target - current) * k;
      return Math.abs(target - next) < 0.01F ? target : next;
   }

   /** 每帧缓动系数；关闭动画时直接到位。lastFrame 由调用方保存。 */
   static float factor(long[] lastFrame, boolean animate) {
      long now = System.nanoTime();
      float dt = lastFrame[0] == 0L ? 0.0F : Math.min(0.1F, (now - lastFrame[0]) / 1.0E9F);
      lastFrame[0] = now;
      return animate ? 1.0F - (float)Math.exp(-SPEED * dt) : 1.0F;
   }

   /** 列表高度：有 n 行时 = 上留白 + n 行 + 下留白，没有行时 0（只剩标题带）。 */
   static float listHeight(float rows) {
      return rows > 0.0F ? LIST_PAD * 2.0F + rows * ROW_H : 0.0F;
   }

   static float rowCenter(float y, float slot) {
      return y + HEADER_H + LIST_PAD + slot * ROW_H + ROW_H / 2.0F;
   }

   static Color base(int bg) {
      return new Color(bg >>> 24 == 0 ? bg : bg | 0xFF000000, true);
   }

   static float pillWidth(String count) {
      return Math.max(9.0F, Fonts.interBold.get(13.0F).getStringWidth(count) + 7.0F);
   }

   static float headerWidth(String title, String count) {
      return TEXT_X + Fonts.interSemiBold.get(15.0F).getStringWidth(title) + 12.0F + pillWidth(count) + PAD;
   }

   /** 标题带：标题 + 数量胶囊 + 下方分隔线（listH>0 时）。图标由调用方画在 iconCenterX/midY。 */
   static void header(float x, float y, float w, float listH, String title, String count, int accent) {
      float midY = y + HEADER_H / 2.0F;
      Fonts.interSemiBold.get(15.0F).drawString(title, x + TEXT_X, midY + OFF_15, -1);
      FontRenderer countFont = Fonts.interBold.get(13.0F);
      float pillW = pillWidth(count);
      float pillX = x + w - PAD - pillW;
      RoundedUtil.drawRound(pillX, midY - 4.5F, pillW, 9.0F, 4.5F, new Color(ColorUtil.swapAlpha(accent, 60.0F), true));
      countFont.drawString(count, pillX + (pillW - countFont.getStringWidth(count)) / 2.0F, midY + OFF_13, light(accent));
      if (listH > 0.5F) {
         float a = Math.min(1.0F, listH / 8.0F);
         RoundedUtil.drawRound(x + PAD, y + HEADER_H - 0.25F, w - PAD * 2.0F, 0.5F, 0.0F, new Color(255, 255, 255, (int)(22.0F * a)));
      }
   }

   static int light(int accent) {
      return ColorUtil.interpolateColor2(new Color(accent | 0xFF000000), Color.WHITE, 0.55F);
   }

   static float iconCenterX(float x) {
      return x + PAD + ICON_COL / 2.0F;
   }

   static float chipWidth(float textW) {
      return Math.max(CHIP_H, textW + CHIP_PAD * 2.0F);
   }

   /**
    * 右对齐的键帽胶囊：深色唇边 + 面 + 顶面高光，面和唇边整体以 cy 为中心。
    * lit 0..1 = 灰 → tint 色（像按下的键）；textColor 已含最终颜色（alpha 由 a 乘）。
    */
   static void chip(float right, float cy, String text, float textW, float lit, int tint, int textColor, float a) {
      float w = chipWidth(textW);
      float cx = right - w;
      float top = cy - (CHIP_H + 1.0F) / 2.0F;
      RoundedUtil.drawRound(cx, top + 1.0F, w, CHIP_H, 3.0F, new Color(0, 0, 0, (int)(70.0F * a)));
      int face = ColorUtil.interpolateColor2(new Color(255, 255, 255, 20), new Color(ColorUtil.swapAlpha(tint, 70.0F), true), lit);
      RoundedUtil.drawRound(cx, top, w, CHIP_H, 3.0F, new Color(ColorUtil.swapAlpha(face, ((face >>> 24) & 0xFF) * a), true));
      RoundedUtil.drawRound(cx + 1.5F, top + 0.6F, w - 3.0F, 0.6F, 0.3F, new Color(255, 255, 255, (int)((14.0F + 20.0F * lit) * a)));
      Fonts.interSemiBold.get(12.0F).drawString(text, cx + (w - textW) / 2.0F, top + CHIP_H / 2.0F + OFF_12, ColorUtil.swapAlpha(textColor, 255.0F * a));
   }

   /** 行区裁剪（按 widget 缩放换算到物理像素）。 */
   static void scissor(wtf.moonlight.gui.widget.Widget w, float x, float top, float width, float bottom, int factor, float scale, int windowH) {
      float sy = w.getRenderY() + (top - w.getRenderY()) * scale;
      float sh = (bottom - top) * scale;
      wtf.moonlight.util.render.RenderUtil.startGlScissorPhysical(
         (int)Math.floor(w.getRenderX() * factor), (int)Math.floor(windowH - (sy + sh) * factor), (int)Math.ceil(width * scale * factor), (int)Math.ceil(sh * factor)
      );
   }
}
