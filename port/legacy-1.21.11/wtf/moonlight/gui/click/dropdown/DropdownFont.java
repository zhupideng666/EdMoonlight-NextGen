// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown;



import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;

/**
 * 按实际显示尺寸光栅化的字体。
 * FontRenderer 用 GL_NEAREST 采样、字形按 size 光栅化后以 0.5 倍绘制，只有 1 虚拟单位 = 2 物理像素时一个纹素正好对应一个像素；
 * 其他缩放（Scale 滑条、Fit Screen）下直接拉伸会发糊/锯齿。这里改为取 size × (pixelScale / 2) 的字体，再按比例缩回虚拟坐标，
 * 对外的位置与宽度仍是原来的虚拟单位，调用方不用改。
 */
public final class DropdownFont {
   private final Fonts family;
   private final float size;

   public DropdownFont(Fonts family, float size) {
      this.family = family;
      this.size = size;
   }

   public float getSize() {
      return this.size;
   }

   /** 光栅字号按 0.25 取整，限制缓存的字体数量。 */
   private float rasterSize() {
      float k = DropdownGUI.textScale();
      float rs = Math.round(this.size * k * 4.0F) / 4.0F;
      return Math.max(4.0F, Math.min(64.0F, rs));
   }

   /**
    * 光栅字体的绘制缩放（虚拟单位 → 光栅单位）。
    * 必须等于 textScale 本身而不是 rasterSize/size：后者带着 0.25 取整误差（最多约 1%），
    * GL_NEAREST 下纹素与物理像素不再 1:1，字形高度上会整行丢掉一行像素（常见于下伸部），看起来像底部被切。
    * 字号被 4..64 夹住时只能退回 rs/size。
    */
   private float drawScale(float rs) {
      float k = DropdownGUI.textScale();
      return Math.abs(this.size * k - rs) <= 0.13F ? k : rs / this.size;
   }

   public void drawString(String text, float x, float y, int color) {
      // FontRenderer 把 alpha=0 当不透明，淡出到底时直接跳过，避免最后一帧闪一下
      if (DropdownStyle.alpha() < 0.06F) {
         return;
      }

      color = DropdownStyle.fade(color);
      float rs = this.rasterSize();
      FontRenderer raster = this.family.get(rs);
      float k = this.drawScale(rs);
      FontRenderer.selfRasterized = true;
      try {
         if (Math.abs(k - 1.0F) < 1.0E-3F) {
            raster.drawString(text, x, y, color);
            return;
         }

         // FontRenderer 内部固定把 y 上移 3 个单位（不随字号缩放），缩放后要补偿：y_inner = 3 - 3k
         GlStateManager.pushMatrix();
         GlStateManager.translate(x, y, 0.0F);
         GlStateManager.scale(1.0F / k, 1.0F / k, 1.0F);
         raster.drawString(text, 0.0F, 3.0F - 3.0F * k, color);
         GlStateManager.popMatrix();
      } finally {
         FontRenderer.selfRasterized = false;
      }
   }

   public float getStringWidth(String text) {
      float rs = this.rasterSize();
      return this.family.get(rs).getStringWidth(text) / this.drawScale(rs);
   }

   /** 调试用：设计字号 -> 光栅字号与绘制缩放。 */
   public String describe() {
      float rs = this.rasterSize();
      return this.size + "->" + rs + " k=" + this.drawScale(rs);
   }
}
