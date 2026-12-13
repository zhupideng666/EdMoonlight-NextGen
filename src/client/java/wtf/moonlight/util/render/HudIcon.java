package wtf.moonlight.util.render;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import wtf.moonlight.module.Categor;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.render.legacy.GlStateManager;

/**
 * HUD 自绘图标：24×24 设计网格，统一 2.2 线宽、圆头圆角描边。
 * 做法同 dropdown 的 MediaIcon：Java2D 按物理像素 ×2 光栅成白色 alpha 纹理（按图标 + 尺寸 + GUI 缩放缓存），
 * 绘制时一个 quad 并用顶点色着色，所以任意颜色只占一张纹理。
 */
public final class HudIcon {
   public enum Kind {
      KEYBOARD,
      FLASK,
      USER,
      GAUGE,
      CLOCK,
      PIN,
      SIGNAL,
      MOON,
      INFO,
      BELL,
      WARNING,
      CHECK,
      SWORD,
      CHEVRONS,
      GRID,
      EYE,
      SPARKLE,
      MONITOR,
      DOT
   }

   private static final float GRID = 24.0F;
   private static final float STROKE = 2.2F;
   private static final int MAX_CACHE = 64;
  /** key -> {纹理 id, 边长(像素)} */
   private static final Map<Long, int[]> CACHE = new HashMap<>();

   private HudIcon() {
   }

  /** 以 (cx, cy) 为中心画边长 size（虚拟单位）的图标。 */
   public static void draw(Kind kind, float cx, float cy, float size, int argb) {
      int alpha = argb >>> 24;
      if (alpha == 0 || size <= 0.0F) {
         return;
      }

      float raster = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()) * 2.0F;
      int[] tex = texture(kind, size, raster);
      float half = tex[1] / raster / 2.0F;
      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.alphaFunc(516, 0.0F);
      GlStateManager.bindTexture(tex[0]);
      GlStateManager.color((argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, alpha / 255.0F);
      RasterIcons.quad(cx, cy, half);
      GlStateManager.alphaFunc(516, 0.1F);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   public static void draw(Kind kind, float cx, float cy, float size, Color color) {
      draw(kind, cx, cy, size, color.getRGB());
   }

   public static Kind of(Categor category) {
      if (category == null) {
         return Kind.DOT;
      }

      return switch (category) {
         case Combat -> Kind.SWORD;
         case Movement -> Kind.CHEVRONS;
         case Player -> Kind.USER;
         case Visual -> Kind.EYE;
         case Accessories -> Kind.SPARKLE;
         case Display -> Kind.MONITOR;
         default -> Kind.GRID;
      };
   }

   public static Kind of(wtf.moonlight.gui.notification.NotificationType type) {
      return switch (type) {
         case INFO -> Kind.INFO;
         case NOTIFY -> Kind.BELL;
         case WARNING -> Kind.WARNING;
         case OKAY -> Kind.CHECK;
      };
   }

   private static int[] texture(Kind kind, float size, float raster) {
      long key = (long)kind.ordinal() << 40 | (long)Math.round(size * 8.0F) << 16 | Math.round(raster * 10.0F);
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

      float px = size * raster;
      int dim = (int)Math.ceil(px) + 4;
      dim += dim & 1;
      BufferedImage img = new BufferedImage(dim, dim, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.setColor(Color.WHITE);
      float s = px / GRID;
      g.translate((dim - px) / 2.0, (dim - px) / 2.0);
      g.scale(s, s);
      g.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      paint(g, kind);
      g.dispose();
      int id = RasterIcons.uploadWhiteAlpha(img);
      int[] entry = new int[]{id, dim};
      CACHE.put(key, entry);
      return entry;
   }

   private static void paint(Graphics2D g, Kind kind) {
      switch (kind) {
         case KEYBOARD -> {
            g.draw(rrect(2.5F, 5.5F, 19.0F, 13.0F, 4.0F));
            dot(g, 6.8F, 10.2F, 1.15F);
            dot(g, 10.3F, 10.2F, 1.15F);
            dot(g, 13.7F, 10.2F, 1.15F);
            dot(g, 17.2F, 10.2F, 1.15F);
            line(g, 7.0F, 14.6F, 17.0F, 14.6F);
         }
         case FLASK -> {
  // 圆底烧瓶：瓶颈 + 球身合成一个轮廓，下半球填充液面
            Area body = new Area(new Ellipse2D.Float(5.0F, 8.5F, 14.0F, 13.0F));
            body.add(new Area(new RoundRectangle2D.Float(9.5F, 2.5F, 5.0F, 9.0F, 1.5F, 1.5F)));
            g.draw(body);
            Shape clip = g.getClip();
            g.clip(new Rectangle2D.Float(0.0F, 15.2F, GRID, GRID));
            g.fill(new Ellipse2D.Float(7.6F, 11.1F, 8.8F, 7.8F));
            g.setClip(clip);
            line(g, 8.0F, 2.5F, 16.0F, 2.5F);
         }
         case USER -> {
            g.draw(new Ellipse2D.Float(8.0F, 3.5F, 8.0F, 8.0F));
            g.draw(new Arc2D.Float(4.5F, 14.5F, 15.0F, 12.0F, 15.0F, 150.0F, Arc2D.OPEN));
         }
         case GAUGE -> {
            g.draw(new Arc2D.Float(3.0F, 4.5F, 18.0F, 18.0F, -30.0F, 240.0F, Arc2D.OPEN));
            line(g, 12.0F, 13.5F, 16.0F, 9.5F);
            dot(g, 12.0F, 13.5F, 1.8F);
         }
         case CLOCK -> {
            g.draw(new Ellipse2D.Float(3.0F, 3.0F, 18.0F, 18.0F));
            Path2D.Float hands = new Path2D.Float();
            hands.moveTo(12.0F, 7.5F);
            hands.lineTo(12.0F, 12.0F);
            hands.lineTo(15.2F, 14.2F);
            g.draw(hands);
         }
         case PIN -> {
            Path2D.Float pin = new Path2D.Float();
            pin.moveTo(12.0F, 21.0F);
            pin.curveTo(8.5F, 17.5F, 5.0F, 14.0F, 5.0F, 10.0F);
            pin.curveTo(5.0F, 6.0F, 8.2F, 3.0F, 12.0F, 3.0F);
            pin.curveTo(15.8F, 3.0F, 19.0F, 6.0F, 19.0F, 10.0F);
            pin.curveTo(19.0F, 14.0F, 15.5F, 17.5F, 12.0F, 21.0F);
            pin.closePath();
            g.draw(pin);
            g.draw(new Ellipse2D.Float(9.6F, 7.6F, 4.8F, 4.8F));
         }
         case SIGNAL -> {
            float[] heights = {5.0F, 9.0F, 13.0F, 17.0F};
            for (int i = 0; i < heights.length; i++) {
               g.fill(rrect(3.0F + i * 5.0F, 20.5F - heights[i], 3.2F, heights[i], 3.2F));
            }
         }
         case MOON -> {
            Area moon = new Area(new Ellipse2D.Float(3.0F, 3.0F, 18.0F, 18.0F));
            moon.subtract(new Area(new Ellipse2D.Float(9.0F, 0.5F, 15.0F, 15.0F)));
            g.fill(moon);
         }
         case INFO -> {
            g.draw(new Ellipse2D.Float(3.0F, 3.0F, 18.0F, 18.0F));
            dot(g, 12.0F, 8.2F, 1.35F);
            line(g, 12.0F, 11.5F, 12.0F, 16.2F);
         }
         case BELL -> {
            Path2D.Float bell = new Path2D.Float();
            bell.moveTo(4.5F, 17.0F);
            bell.lineTo(19.5F, 17.0F);
            bell.curveTo(18.0F, 15.5F, 17.5F, 14.0F, 17.5F, 11.0F);
            bell.curveTo(17.5F, 7.0F, 15.2F, 4.0F, 12.0F, 4.0F);
            bell.curveTo(8.8F, 4.0F, 6.5F, 7.0F, 6.5F, 11.0F);
            bell.curveTo(6.5F, 14.0F, 6.0F, 15.5F, 4.5F, 17.0F);
            bell.closePath();
            g.draw(bell);
            line(g, 10.2F, 20.5F, 13.8F, 20.5F);
         }
         case WARNING -> {
            Path2D.Float tri = new Path2D.Float();
            tri.moveTo(12.0F, 3.8F);
            tri.lineTo(20.8F, 19.3F);
            tri.lineTo(3.2F, 19.3F);
            tri.closePath();
            g.draw(tri);
            line(g, 12.0F, 9.6F, 12.0F, 13.4F);
            dot(g, 12.0F, 16.4F, 1.3F);
         }
         case CHECK -> {
            g.draw(new Ellipse2D.Float(3.0F, 3.0F, 18.0F, 18.0F));
            Path2D.Float tick = new Path2D.Float();
            tick.moveTo(8.2F, 12.3F);
            tick.lineTo(10.9F, 15.0F);
            tick.lineTo(16.0F, 9.6F);
            g.draw(tick);
         }
         case SWORD -> {
            Path2D.Float blade = new Path2D.Float();
            blade.moveTo(9.0F, 15.0F);
            blade.lineTo(18.5F, 5.5F);
            blade.lineTo(19.5F, 4.5F);
            blade.lineTo(19.5F, 7.0F);
            blade.lineTo(10.5F, 16.0F);
            g.draw(blade);
            line(g, 6.0F, 12.5F, 11.5F, 18.0F);
            line(g, 4.5F, 19.5F, 8.0F, 16.0F);
         }
         case CHEVRONS -> {
            Path2D.Float c = new Path2D.Float();
            c.moveTo(5.5F, 6.5F);
            c.lineTo(11.0F, 12.0F);
            c.lineTo(5.5F, 17.5F);
            c.moveTo(12.5F, 6.5F);
            c.lineTo(18.0F, 12.0F);
            c.lineTo(12.5F, 17.5F);
            g.draw(c);
         }
         case GRID -> {
            g.draw(rrect(4.0F, 4.0F, 6.5F, 6.5F, 2.5F));
            g.draw(rrect(13.5F, 4.0F, 6.5F, 6.5F, 2.5F));
            g.draw(rrect(4.0F, 13.5F, 6.5F, 6.5F, 2.5F));
            g.draw(rrect(13.5F, 13.5F, 6.5F, 6.5F, 2.5F));
         }
         case EYE -> {
            Path2D.Float eye = new Path2D.Float();
            eye.moveTo(2.5F, 12.0F);
            eye.curveTo(5.0F, 7.5F, 8.3F, 5.5F, 12.0F, 5.5F);
            eye.curveTo(15.7F, 5.5F, 19.0F, 7.5F, 21.5F, 12.0F);
            eye.curveTo(19.0F, 16.5F, 15.7F, 18.5F, 12.0F, 18.5F);
            eye.curveTo(8.3F, 18.5F, 5.0F, 16.5F, 2.5F, 12.0F);
            eye.closePath();
            g.draw(eye);
            g.draw(new Ellipse2D.Float(9.0F, 9.0F, 6.0F, 6.0F));
         }
         case SPARKLE -> {
            Path2D.Float star = new Path2D.Float();
            star.moveTo(12.0F, 3.5F);
            star.quadTo(13.0F, 11.0F, 20.5F, 12.0F);
            star.quadTo(13.0F, 13.0F, 12.0F, 20.5F);
            star.quadTo(11.0F, 13.0F, 3.5F, 12.0F);
            star.quadTo(11.0F, 11.0F, 12.0F, 3.5F);
            star.closePath();
            g.fill(star);
            g.draw(star);
         }
         case MONITOR -> {
            g.draw(rrect(3.0F, 4.0F, 18.0F, 12.5F, 3.5F));
            line(g, 12.0F, 16.5F, 12.0F, 20.0F);
            line(g, 8.5F, 20.0F, 15.5F, 20.0F);
         }
         case DOT -> g.fill(new Ellipse2D.Float(7.5F, 7.5F, 9.0F, 9.0F));
      }
   }

   private static RoundRectangle2D.Float rrect(float x, float y, float w, float h, float r) {
      return new RoundRectangle2D.Float(x, y, w, h, r * 2.0F, r * 2.0F);
   }

   private static void dot(Graphics2D g, float x, float y, float r) {
      g.fill(new Ellipse2D.Float(x - r, y - r, r * 2.0F, r * 2.0F));
   }

   private static void line(Graphics2D g, float x1, float y1, float x2, float y2) {
      g.draw(new Line2D.Float(x1, y1, x2, y2));
   }
}
