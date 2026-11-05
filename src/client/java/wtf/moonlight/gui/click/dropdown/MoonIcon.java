// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown;



import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;

/**
 * 三栏 ClickGUI 左上角的月牙与柔光。
 * 与 {@link ChevronIcon} 同一做法：Java2D 按物理像素光栅成白色纹理（只用 alpha），按尺寸缓存，绘制时染色。
 * 两个圆相减得到的月牙边缘是真正的抗锯齿曲线；柔光是径向渐变，不用逐帧画同心圆。
 */
public final class MoonIcon {
   private static final int MAX_CACHE = 16;
   /** key -> {纹理 id, 边长(物理像素)} */
   private static final Map<Integer, int[]> CACHE = new HashMap<>();

   private MoonIcon() {
   }

   /** 月牙：以 (cx, cy) 为中心、直径 size（虚拟单位）。 */
   public static void drawCrescent(float cx, float cy, float size, Color color) {
      draw(texture(0, size), cx, cy, color);
   }

   /** 柔光：中心最亮，向外平滑衰减到 0；直径 size。 */
   public static void drawGlow(float cx, float cy, float size, Color color) {
      draw(texture(1, size), cx, cy, color);
   }

   /** 椭圆柔光：同一张径向渐变纹理拉伸到 w×h，边缘四周都平滑衰减到 0。 */
   public static void drawGlow(float cx, float cy, float w, float h, Color color) {
      // 纹理按固定 64 单位光栅后线性拉伸，柔光本身没有细节，拉伸看不出来，也避免每帧换尺寸生成纹理
      int[] tex = texture(1, 64.0F);
      float k = tex[1] / rasterScale() / 64.0F;
      drawQuad(tex, cx, cy, w / 2.0F * k, h / 2.0F * k, color);
   }

   private static float rasterScale() {
      return DropdownGUI.textScale() * 2.0F;
   }

   private static void draw(int[] tex, float cx, float cy, Color color) {
      float alpha = DropdownStyle.alpha();
      if (alpha <= 0.01F || color.getAlpha() == 0) {
         return;
      }

      float half = tex[1] / rasterScale() / 2.0F;
      drawQuad(tex, cx, cy, half, half, color);
   }

   private static void drawQuad(int[] tex, float cx, float cy, float hw, float hh, Color color) {
      float alpha = DropdownStyle.alpha();
      if (alpha <= 0.01F || color.getAlpha() == 0) {
         return;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.alphaFunc(516, 0.0F);
      GlStateManager.bindTexture(tex[0]);
      GlStateManager.color(color.getRed() / 255.0F, color.getGreen() / 255.0F, color.getBlue() / 255.0F, color.getAlpha() / 255.0F * alpha);
      GL11.glBegin(GL11.GL_QUADS);
      GL11.glTexCoord2f(0.0F, 0.0F);
      GL11.glVertex2f(cx - hw, cy - hh);
      GL11.glTexCoord2f(0.0F, 1.0F);
      GL11.glVertex2f(cx - hw, cy + hh);
      GL11.glTexCoord2f(1.0F, 1.0F);
      GL11.glVertex2f(cx + hw, cy + hh);
      GL11.glTexCoord2f(1.0F, 0.0F);
      GL11.glVertex2f(cx + hw, cy - hh);
      GL11.glEnd();
      GlStateManager.alphaFunc(516, 0.1F);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static int[] texture(int kind, float size) {
      float raster = rasterScale();
      int key = kind * 10000000 + Math.round(size * 4.0F) * 1000 + Math.round(raster * 100.0F) % 1000;
      int[] cached = CACHE.get(key);
      if (cached != null) {
         return cached;
      }

      if (CACHE.size() >= MAX_CACHE) {
         for (int[] old : CACHE.values()) {
            GlStateManager.deleteTexture(old[0]);
         }

         CACHE.clear();
      }

      int dim = (int)Math.ceil(size * raster) + 4;
      dim += dim & 1;
      BufferedImage img = new BufferedImage(dim, dim, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      float c = dim / 2.0F;
      float d = size * raster;
      if (kind == 0) {
         // 月牙：整圆减去向右上偏移的圆
         Area moon = new Area(new Ellipse2D.Float(c - d / 2.0F, c - d / 2.0F, d, d));
         float cut = d * 0.86F;
         moon.subtract(new Area(new Ellipse2D.Float(c - d / 2.0F + d * 0.34F, c - d / 2.0F - d * 0.12F, cut, cut)));
         g.setColor(Color.WHITE);
         g.fill(moon);
      } else {
         float r = d / 2.0F;
         g.setPaint(new RadialGradientPaint(c, c, r, new float[]{0.0F, 0.35F, 1.0F},
            new Color[]{new Color(255, 255, 255, 255), new Color(255, 255, 255, 110), new Color(255, 255, 255, 0)}));
         g.fill(new Ellipse2D.Float(c - r, c - r, d, d));
      }

      g.dispose();
      int[] argb = img.getRGB(0, 0, dim, dim, null, 0, dim);
      ByteBuffer buffer = ByteBuffer.allocateDirect(argb.length * 4);
      for (int p : argb) {
         buffer.put((byte)255).put((byte)255).put((byte)255).put((byte)(p >>> 24));
      }

      buffer.flip();
      int id = GL11.glGenTextures();
      GlStateManager.bindTexture(id);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
      GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, dim, dim, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
      int[] entry = new int[]{id, dim};
      CACHE.put(key, entry);
      return entry;
   }
}
