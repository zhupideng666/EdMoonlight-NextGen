// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.component.impl;



import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownSpring;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.util.render.MouseUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 颜色设置：名称 + 十六进制 + 色块；点击这一行展开 饱和度/亮度 面板、色相条、透明度条。
 * 三块左右对齐、圆角一致，手柄始终留在各自范围内；展开用与模块设置相同的弹簧。
 */
public class ColorPickerComponent extends Component {
   private static final float ROW_H = DropdownStyle.SET_ROW_H;
   private static final float SV_H = 52.0F;
   private static final float BAR_H = 6.0F;
   private static final float GAP = 6.0F;
   private static final float TOP = 3.0F;
   private static final float BOTTOM = 6.0F;
   private static final float EXPANDED = TOP + SV_H + GAP + BAR_H + GAP + BAR_H + BOTTOM;
   private static final float SWATCH_W = 18.0F;
   private static final float SWATCH_H = 10.0F;
   private static final float HANDLE = 8.0F;
   private final ColorValue setting;
   private final DropdownSpring open = new DropdownSpring(19.0F, 0.9F, false);
   private boolean opened;
   private boolean pickingHue;
   private boolean pickingOthers;
   private boolean pickingAlpha;

   public ColorPickerComponent(ColorValue setting) {
      this.setting = setting;
   }

   private float openAmount() {
      this.open.setTarget(this.opened);
      return Math.min(1.0F, this.open.get());
   }

   @Override
   public float getHeight() {
      return ROW_H + EXPANDED * this.openAmount();
   }

   /** 展开 / 收起动画结束后的高度（外层容器按它定尺寸，不跟着动画逐帧变化）。 */
   public float getTargetHeight() {
      return ROW_H + (this.opened ? EXPANDED : 0.0F);
   }

   private float innerX() {
      return this.getX() + DropdownStyle.SET_PAD;
   }

   private float innerW() {
      return this.getWidth() - DropdownStyle.SET_PAD * 2.0F;
   }

   private float svY() {
      return this.getY() + ROW_H + TOP;
   }

   private float hueY() {
      return this.svY() + SV_H + GAP;
   }

   private float alphaY() {
      return this.hueY() + BAR_H + GAP;
   }

   private float swatchX() {
      return this.getX() + this.getWidth() - DropdownStyle.SET_PAD - SWATCH_W;
   }

   private float swatchY() {
      return this.getY() + (ROW_H - SWATCH_H) / 2.0F;
   }

   /** 条上手柄能走的范围：两端各留半个手柄，手柄不会伸出圆角。 */
   private float trackX() {
      return this.innerX() + HANDLE / 2.0F;
   }

   private float trackW() {
      return this.innerW() - HANDLE;
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private String hex() {
      Color c = this.setting.getValue();
      String rgb = String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
      return c.getAlpha() < 255 ? rgb + " " + Math.round(c.getAlpha() / 2.55F) + "%" : rgb;
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      float t = this.openAmount();
      float x = this.innerX();
      float w = this.innerW();
      if (this.opened) {
         if (this.pickingOthers) {
            this.setting.setSaturation(clamp01((mouseX - (x + HANDLE / 2.0F)) / (w - HANDLE)));
            this.setting.setBrightness(clamp01(1.0F - (mouseY - (this.svY() + HANDLE / 2.0F)) / (SV_H - HANDLE)));
         }

         if (this.pickingHue) {
            this.setting.setHue(clamp01((mouseX - this.trackX()) / this.trackW()));
         }

         if (this.pickingAlpha) {
            this.setting.setAlpha(clamp01((mouseX - this.trackX()) / this.trackW()));
         }
      }

      boolean hover = DropdownStyle.hovered(this.getX(), this.getY(), this.getWidth(), ROW_H, mouseX, mouseY);
      DropdownFont font = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      String hex = this.hex();
      float hexW = small.getStringWidth(hex);
      float hexX = this.swatchX() - 6.0F - hexW;
      font.drawString(
         DropdownStyle.trim(font, this.setting.getName(), hexX - x - 6.0F),
         x,
         DropdownStyle.textY(font, this.getY() + ROW_H / 2.0F),
         (hover || this.opened ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB()
      );
      // 十六进制只在展开或悬停时显示，平时不占视觉
      float hexA = Math.max(t, hover ? 1.0F : 0.0F);
      if (hexA > 0.05F) {
         Color hc = DropdownStyle.TEXT_FAINT;
         small.drawString(hex, hexX, DropdownStyle.textY(small, this.getY() + ROW_H / 2.0F), new Color(hc.getRed(), hc.getGreen(), hc.getBlue(), Math.round(255 * hexA)).getRGB());
      }

      Color value = this.setting.getValue();
      Color opaque = new Color(value.getRed(), value.getGreen(), value.getBlue());
      if (value.getAlpha() < 250) {
         this.drawChecker(this.swatchX(), this.swatchY(), SWATCH_W, SWATCH_H, SWATCH_H / 2.0F);
      }

      DropdownStyle.round(this.swatchX(), this.swatchY(), SWATCH_W, SWATCH_H, SWATCH_H / 2.0F, value);
      if (t <= 0.01F) {
         return;
      }

      // 展开内容按当前高度裁剪，自上而下揭开
      wtf.moonlight.Client.INSTANCE.getDropdownGUI().scissor(this.getX(), this.getY() + ROW_H, this.getWidth(), EXPANDED * t);
      try {
         float hue = this.setting.getHue();
         // 饱和度 / 亮度
         float svY = this.svY();
         DropdownStyle.gradientRound(x, svY, w, SV_H, 5.0F, Color.BLACK, Color.WHITE, Color.BLACK, Color.getHSBColor(hue, 1.0F, 1.0F));
         float px = x + HANDLE / 2.0F + (w - HANDLE) * this.setting.getSaturation();
         float py = svY + HANDLE / 2.0F + (SV_H - HANDLE) * (1.0F - this.setting.getBrightness());
         this.drawHandle(px, py, opaque, this.pickingOthers);
         // 色相：两端圆角，中间分段渐变
         float hy = this.hueY();
         this.drawHueBar(x, hy, w);
         this.drawHandle(this.trackX() + this.trackW() * hue, hy + BAR_H / 2.0F, Color.getHSBColor(hue, 1.0F, 1.0F), this.pickingHue);
         // 透明度：棋盘底 + 透明到不透明
         float ay = this.alphaY();
         this.drawChecker(x, ay, w, BAR_H, BAR_H / 2.0F);
         DropdownStyle.gradientRound(
            x, ay, w, BAR_H, BAR_H / 2.0F,
            new Color(opaque.getRed(), opaque.getGreen(), opaque.getBlue(), 0), new Color(opaque.getRed(), opaque.getGreen(), opaque.getBlue(), 0), opaque, opaque
         );
         this.drawHandle(this.trackX() + this.trackW() * this.setting.getAlpha(), ay + BAR_H / 2.0F, value, this.pickingAlpha);
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

   /**
    * 色相条：色相 0 和 1 都是红色，所以先画一条红色的圆角底（两端的圆角就是它），
    * 再把 6 段直角渐变裁剪在去掉两端半圆的矩形里画上去，没有分段接缝。
    */
   private void drawHueBar(float x, float y, float w) {
      float r = BAR_H / 2.0F;
      DropdownStyle.round(x, y, w, BAR_H, r, Color.RED);
      wtf.moonlight.Client.INSTANCE.getDropdownGUI().scissor(x + r, y, w - r * 2.0F, BAR_H);
      int segments = 6;
      float inner = w - r * 2.0F;
      float seg = inner / segments;
      for (int i = 0; i < segments; i++) {
         DropdownStyle.gradientRect(
            x + r + seg * i, y, seg + 0.05F, BAR_H, true, Color.HSBtoRGB((float)i / segments, 1.0F, 1.0F), Color.HSBtoRGB((float)(i + 1) / segments, 1.0F, 1.0F)
         );
      }

      RenderUtil.stopGlScissor();
      GlStateManager.resetColor();
   }

   /** 白色圆环 + 当前颜色，外面一圈淡淡的暗边保证在浅色背景上也看得清；拖动时稍微放大。 */
   private void drawHandle(float cx, float cy, Color fill, boolean active) {
      float s = active ? HANDLE + 1.5F : HANDLE;
      float ring = s + 1.5F;
      DropdownStyle.round(cx - ring / 2.0F, cy - ring / 2.0F, ring, ring, ring / 2.0F, DropdownStyle.black(90));
      DropdownStyle.round(cx - s / 2.0F, cy - s / 2.0F, s, s, s / 2.0F, Color.WHITE);
      float inner = s - 3.0F;
      DropdownStyle.round(cx - inner / 2.0F, cy - inner / 2.0F, inner, inner, inner / 2.0F, new Color(fill.getRed(), fill.getGreen(), fill.getBlue()));
   }

   /** 透明度底纹：浅灰圆角底 + 方格，方格只画在圆角内侧。 */
   private void drawChecker(float x, float y, float w, float h, float radius) {
      DropdownStyle.round(x, y, w, h, radius, new Color(205, 205, 210));
      float cell = h / 2.0F;
      int dark = new Color(150, 150, 158).getRGB();
      // 用裁剪把方格限制在去掉两端圆角的矩形里，圆角处只留浅灰底
      wtf.moonlight.Client.INSTANCE.getDropdownGUI().scissor(x + radius, y, w - radius * 2.0F, h);
      int cols = (int)Math.ceil(w / cell);
      for (int i = 0; i < cols; i++) {
         for (int j = 0; j < 2; j++) {
            if ((i + j) % 2 == 1) {
               DropdownStyle.rect(x + i * cell, y + j * cell, Math.min(cell, w - i * cell), cell, dark);
            }
         }
      }

      RenderUtil.stopGlScissor();
      GlStateManager.resetColor();
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      if (mouseButton != 0) {
         return;
      }

      // 整行都能展开 / 收起
      if (MouseUtil.isHovered2(this.getX(), this.getY(), this.getWidth(), ROW_H, mouseX, mouseY)) {
         this.opened = !this.opened;
         return;
      }

      if (this.opened && this.open.get() > 0.9F) {
         float x = this.innerX();
         float w = this.innerW();
         if (MouseUtil.isHovered2(x - 2.0F, this.svY() - 2.0F, w + 4.0F, SV_H + 4.0F, mouseX, mouseY)) {
            this.pickingOthers = true;
         } else if (MouseUtil.isHovered2(x - 2.0F, this.hueY() - 3.0F, w + 4.0F, BAR_H + 6.0F, mouseX, mouseY)) {
            this.pickingHue = true;
         } else if (MouseUtil.isHovered2(x - 2.0F, this.alphaY() - 3.0F, w + 4.0F, BAR_H + 6.0F, mouseX, mouseY)) {
            this.pickingAlpha = true;
         }
      }
   }

   @Override
   public void mouseReleased(int mouseX, int mouseY, int state) {
      if (state == 0) {
         this.pickingHue = false;
         this.pickingOthers = false;
         this.pickingAlpha = false;
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
