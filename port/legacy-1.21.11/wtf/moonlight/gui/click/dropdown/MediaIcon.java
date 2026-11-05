// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown;



import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;

/**
 * 播放控制图标（播放 / 暂停 / 上一首 / 下一首），做法同 ChevronIcon：
 * Java2D 按物理像素光栅成白色 alpha 纹理（按图标与尺寸缓存），三角形用圆角描边 + 填充，尖角是真正的圆角，
 * 绘制时一个 quad、中心对齐物理像素，1 纹素 = 1 像素。
 */
final class MediaIcon {
   enum Kind {
      PLAY,
      PAUSE,
      PREV,
      NEXT
   }

   private static final int MAX_CACHE = 24;
   /** key -> {纹理 id, 边长(物理像素)} */
   private static final Map<Long, int[]> CACHE = new HashMap<>();

   private MediaIcon() {
   }

   /** size：图标高度（虚拟单位）。 */
   static void draw(Kind kind, float cx, float cy, float size, Color color) {
      draw(kind, cx, cy, size, color, 1.0F);
   }

   /** scale：绘制时围绕中心缩放（纹理不重新光栅，用于切换动画）。 */
   static void draw(Kind kind, float cx, float cy, float size, Color color, float scale) {
      float alpha = DropdownStyle.alpha();
      if (alpha <= 0.01F || color.getAlpha() == 0) {
         return;
      }

      float rasterScale = DropdownGUI.textScale() * 2.0F;
      float pixelScale = DropdownGUI.currentPixelScale();
      float offsetY = DropdownGUI.currentOffsetY();
      int[] tex = texture(kind, size, rasterScale);
      float half = tex[1] / rasterScale / 2.0F * scale;
      if (pixelScale > 0.0F) {
         cx = Math.round(cx * pixelScale) / pixelScale;
         cy = Math.round((cy + offsetY) * pixelScale) / pixelScale - offsetY;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.alphaFunc(516, 0.0F);
      GlStateManager.bindTexture(tex[0]);
      GlStateManager.color(color.getRed() / 255.0F, color.getGreen() / 255.0F, color.getBlue() / 255.0F, color.getAlpha() / 255.0F * alpha);
      GL11.glBegin(GL11.GL_QUADS);
      GL11.glTexCoord2f(0.0F, 0.0F);
      GL11.glVertex2f(cx - half, cy - half);
      GL11.glTexCoord2f(0.0F, 1.0F);
      GL11.glVertex2f(cx - half, cy + half);
      GL11.glTexCoord2f(1.0F, 1.0F);
      GL11.glVertex2f(cx + half, cy + half);
      GL11.glTexCoord2f(1.0F, 0.0F);
      GL11.glVertex2f(cx + half, cy - half);
      GL11.glEnd();
      GlStateManager.alphaFunc(516, 0.1F);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static int[] texture(Kind kind, float size, float rasterScale) {
      long key = (long)kind.ordinal() << 40 | (long)Math.round(size * 4.0F) << 20 | Math.round(rasterScale * 100.0F);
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

      float h = size * rasterScale;
      int dim = (int)Math.ceil(h * 1.4F) + 4;
      dim += dim & 1;
      BufferedImage img = new BufferedImage(dim, dim, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.setColor(Color.WHITE);
      float c = dim / 2.0F;
      // 圆角半径约为高度的 18%：描边宽度 = 2 × 圆角，形状向内收半个描边，外轮廓保持 h 高
      float round = Math.max(1.0F, h * 0.18F);
      g.setStroke(new BasicStroke(round * 2.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      switch (kind) {
         case PLAY -> {
            // 视觉重心右移一点，圆形按钮里看起来才居中
            float w = h * 0.9F;
            triangle(g, c - w / 2.0F + h * 0.08F, c, w, h, true, round);
         }
         case PAUSE -> {
            float bw = h * 0.3F;
            float gap = h * 0.24F;
            float r = bw * 0.45F;
            g.fill(new RoundRectangle2D.Float(c - gap / 2.0F - bw, c - h / 2.0F, bw, h, r * 2.0F, r * 2.0F));
            g.fill(new RoundRectangle2D.Float(c + gap / 2.0F, c - h / 2.0F, bw, h, r * 2.0F, r * 2.0F));
         }
         case PREV, NEXT -> {
            boolean right = kind == Kind.NEXT;
            float bar = h * 0.2F;
            float w = h * 0.75F;
            float total = w + bar + h * 0.08F;
            float left = c - total / 2.0F;
            if (right) {
               triangle(g, left, c, w, h, true, round);
               float bx = left + total - bar;
               g.fill(new RoundRectangle2D.Float(bx, c - h / 2.0F, bar, h, bar, bar));
            } else {
               g.fill(new RoundRectangle2D.Float(left, c - h / 2.0F, bar, h, bar, bar));
               triangle(g, left + total - w, c, w, h, false, round);
            }
         }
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

   /** 圆角三角形：外轮廓 left..left+w × cy±h/2，朝右或朝左；先把顶点向内收 round 再描边 + 填充，尖角就是半径 round 的圆弧。 */
   private static void triangle(Graphics2D g, float left, float cy, float w, float h, boolean right, float round) {
      // 内收量：底边方向收 round，尖端方向因夹角小要多收一些
      float inBase = round;
      float inTip = round * 2.0F;
      float inV = round * 1.6F;
      float baseX = right ? left + inBase : left + w - inBase;
      float tipX = right ? left + w - inTip : left + inTip;
      Path2D.Float path = new Path2D.Float();
      path.moveTo(baseX, cy - h / 2.0F + inV);
      path.lineTo(tipX, cy);
      path.lineTo(baseX, cy + h / 2.0F - inV);
      path.closePath();
      g.fill(path);
      g.draw(path);
   }
}
