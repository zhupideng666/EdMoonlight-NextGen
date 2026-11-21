// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;



import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;

/**
 * 把 VictoryBanner 的大标题用 AWT 直接画成一张带金色渐变和柔光的图（纯 Java2D，不碰 GL）。
 * 项目的 FontRenderer 字形格子上限 127px，大字号高清副本建不出来时会退回小纹理最近邻放大、出马赛克，
 * 所以标题按最终像素尺寸单独烘焙，绘制时只缩小。
 */
final class VictoryTitle {
   /** 横向压缩，模仿 CS2 的 Stratum2 Condensed。 */
   private static final float SQUEEZE = 0.9F;
   /** 字距（相对字号）。 */
   private static final float TRACKING = 0.16F;
   /** 柔光半径（相对字号）。 */
   private static final float GLOW = 0.18F;

   static final int TOP = 0xFFF1C4;
   static final int BOTTOM = 0xE2AE3C;
   static final int GLOW_COLOR = 0xF5C04A;

   private static Font baseFont;

   private VictoryTitle() {
   }

   /** 烘焙结果：图像 + 文字（不含柔光边）在图中的宽度，绘制时据此对齐。 */
   static final class Baked {
      final BufferedImage image;
      final float textWidth;

      Baked(BufferedImage image, float textWidth) {
         this.image = image;
         this.textWidth = textWidth;
      }
   }

   /** 生成宽度（不含柔光）约为 targetWidth 像素的标题图；文字外框中心 = 图片中心。 */
   static Baked bake(String text, float targetWidth) throws Exception {
      Font font = loadFont().deriveFont(Font.BOLD, 100.0F);
      Shape outline = layout(text, font);
      Rectangle2D raw = outline.getBounds2D();
      float scale = targetWidth / (float)raw.getWidth();
      float size = 100.0F * scale;
      outline = layout(text, font.deriveFont(size));
      Rectangle2D bounds = outline.getBounds2D();

      int pad = (int)Math.ceil(size * GLOW * 2.0F) + 2;
      int w = (int)Math.ceil(bounds.getWidth()) + pad * 2;
      int h = (int)Math.ceil(bounds.getHeight()) + pad * 2;
      double dx = pad - bounds.getX() + (w - pad * 2 - bounds.getWidth()) / 2.0;
      double dy = pad - bounds.getY() + (h - pad * 2 - bounds.getHeight()) / 2.0;
      Shape placed = AffineTransform.getTranslateInstance(dx, dy).createTransformedShape(outline);
      Rectangle2D pb = placed.getBounds2D();

      // 文字层：竖直渐变（顶部偏白的亮金 → 底部深金）
      BufferedImage fill = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = fill.createGraphics();
      hints(g);
      g.setPaint(new GradientPaint(0.0F, (float)pb.getY(), new java.awt.Color(TOP), 0.0F, (float)pb.getMaxY(), new java.awt.Color(BOTTOM)));
      g.fill(placed);
      g.dispose();

      // 柔光层：文字 alpha 做三次盒式模糊
      int[] glow = new int[w * h];
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            glow[y * w + x] = fill.getRGB(x, y) >>> 24;
         }
      }

      int radius = Math.max(1, Math.round(size * GLOW / 2.0F));
      for (int pass = 0; pass < 3; pass++) {
         glow = boxBlur(glow, w, h, radius, true);
         glow = boxBlur(glow, w, h, radius, false);
      }

      // 合成：柔光在下、文字在上；透明像素也带金色 RGB，线性过滤时边缘不会发黑
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      float gr = (GLOW_COLOR >> 16 & 0xFF) / 255.0F;
      float gg = (GLOW_COLOR >> 8 & 0xFF) / 255.0F;
      float gb = (GLOW_COLOR & 0xFF) / 255.0F;
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            int argb = fill.getRGB(x, y);
            float ta = (argb >>> 24) / 255.0F;
            float ga = Math.min(1.0F, glow[y * w + x] / 255.0F * 0.75F);
            float a = ta + ga * (1.0F - ta);
            float r;
            float gch;
            float b;
            if (a <= 0.0F) {
               r = gr;
               gch = gg;
               b = gb;
            } else {
               r = ((argb >> 16 & 0xFF) / 255.0F * ta + gr * ga * (1.0F - ta)) / a;
               gch = ((argb >> 8 & 0xFF) / 255.0F * ta + gg * ga * (1.0F - ta)) / a;
               b = ((argb & 0xFF) / 255.0F * ta + gb * ga * (1.0F - ta)) / a;
            }

            out.setRGB(x, y, Math.round(a * 255.0F) << 24 | Math.round(r * 255.0F) << 16 | Math.round(gch * 255.0F) << 8 | Math.round(b * 255.0F));
         }
      }

      return new Baked(out, (float)bounds.getWidth());
   }

   /** 逐字排版（加字距）并横向压缩，返回整体轮廓。 */
   private static Shape layout(String text, Font font) {
      FontRenderContext frc = new FontRenderContext(null, true, true);
      Area area = new Area();
      float cursor = 0.0F;
      float tracking = font.getSize2D() * TRACKING;
      for (int i = 0; i < text.length(); i++) {
         GlyphVector glyph = font.createGlyphVector(frc, String.valueOf(text.charAt(i)));
         Shape shape = glyph.getOutline(cursor, 0.0F);
         area.add(new Area(shape));
         cursor += (float)glyph.getGlyphMetrics(0).getAdvance() + tracking;
      }

      return AffineTransform.getScaleInstance(SQUEEZE, 1.0).createTransformedShape(area);
   }

   private static int[] boxBlur(int[] src, int w, int h, int r, boolean horizontal) {
      int[] dst = new int[src.length];
      int len = horizontal ? w : h;
      int lines = horizontal ? h : w;
      int window = r * 2 + 1;
      for (int line = 0; line < lines; line++) {
         int sum = 0;
         for (int i = -r; i <= r; i++) {
            sum += sample(src, w, h, line, i, horizontal);
         }

         for (int i = 0; i < len; i++) {
            int idx = horizontal ? line * w + i : i * w + line;
            dst[idx] = sum / window;
            sum += sample(src, w, h, line, i + r + 1, horizontal) - sample(src, w, h, line, i - r, horizontal);
         }
      }

      return dst;
   }

   private static int sample(int[] src, int w, int h, int line, int i, boolean horizontal) {
      if (i < 0 || i >= (horizontal ? w : h)) {
         return 0;
      }

      return src[horizontal ? line * w + i : i * w + line];
   }

   private static void hints(Graphics2D g) {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
   }

   private static synchronized Font loadFont() throws Exception {
      if (baseFont == null) {
         try (InputStream in = VictoryTitle.class.getResourceAsStream("/assets/" + wtf.moonlight.Client.RESOURCE_ID + "/font/inter/inter_bold.ttf")) {
            if (in == null) {
               throw new IllegalStateException("inter_bold.ttf not found");
            }

            baseFont = Font.createFont(Font.TRUETYPE_FONT, in);
         }
      }

      return baseFont;
   }
}
