// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown;



import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;

/**
 * 展开箭头（›）。
 * 以前用 GL_LINE_STRIP 画两段线：固定管线的线段没有端点/拐角处理，尖端是两条线各自的方头叠在一起，
 * 加上 GL_LINE_SMOOTH 的半透明边缘，看起来就是两根线拼出来的。
 * 现在用 Java2D 的圆头圆角描边按物理像素光栅成一张小纹理（按尺寸缓存，只生成一次），绘制时是一个旋转的 quad：
 * 尖端是真正的圆角连接，旋转动画用线性过滤保持平滑，静止时中心对齐物理像素，1 纹素 = 1 像素。
 */
final class ChevronIcon {
   /** 描边粗细（虚拟单位）。 */
   private static final float STROKE = 1.25F;
   private static final int MAX_CACHE = 24;
   /** key -> {纹理 id, 边长(物理像素)} */
   private static final Map<Integer, int[]> CACHE = new HashMap<>();

   private ChevronIcon() {
   }

   /**
    * @param size        箭头高度（指向右时的竖直跨度，虚拟单位），宽度为其一半，尖角 90°
    * @param rotation    0 指向右，1 指向下（中间值为旋转过渡）
    * @param rasterScale 光栅倍率：1 虚拟单位对应的物理像素数（用目标缩放，避免缩放过渡时每帧生成纹理）
    * @param pixelScale  当前实际的 1 虚拟单位物理像素数，用于把中心对齐到像素
    * @param offsetY     当前绘制矩阵上的纵向平移（虚拟单位），对齐像素时要算进去
    */
   static void draw(float cx, float cy, float size, float rotation, Color color, float alpha, float rasterScale, float pixelScale, float offsetY) {
      if (alpha <= 0.01F || color.getAlpha() == 0) {
         return;
      }

      int[] tex = texture(size, rasterScale);
      float half = tex[1] / rasterScale / 2.0F;
      // 纹理边长为偶数：中心落在整像素上时四个角也都在整像素上
      if (pixelScale > 0.0F) {
         cx = Math.round(cx * pixelScale) / pixelScale;
         cy = Math.round((cy + offsetY) * pixelScale) / pixelScale - offsetY;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      // 抗锯齿边缘的低透明度像素不要被 GUI 默认的 alpha test(0.1) 丢掉
      GlStateManager.alphaFunc(516, 0.0F);
      GlStateManager.bindTexture(tex[0]);
      GlStateManager.color(color.getRed() / 255.0F, color.getGreen() / 255.0F, color.getBlue() / 255.0F, color.getAlpha() / 255.0F * alpha);
      GlStateManager.pushMatrix();
      GlStateManager.translate(cx, cy, 0.0F);
      if (rotation != 0.0F) {
         GlStateManager.rotate(90.0F * rotation, 0.0F, 0.0F, 1.0F);
      }

      GL11.glBegin(GL11.GL_QUADS);
      GL11.glTexCoord2f(0.0F, 0.0F);
      GL11.glVertex2f(-half, -half);
      GL11.glTexCoord2f(0.0F, 1.0F);
      GL11.glVertex2f(-half, half);
      GL11.glTexCoord2f(1.0F, 1.0F);
      GL11.glVertex2f(half, half);
      GL11.glTexCoord2f(1.0F, 0.0F);
      GL11.glVertex2f(half, -half);
      GL11.glEnd();
      GlStateManager.popMatrix();
      GlStateManager.alphaFunc(516, 0.1F);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static int[] texture(float size, float rasterScale) {
      int key = Math.round(size * 4.0F) * 100000 + Math.round(rasterScale * 100.0F);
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
      float w = h / 2.0F;
      float stroke = STROKE * rasterScale;
      // 正方形、偶数边长，留 2px 透明边，旋转后也不会被裁
      int dim = (int)Math.ceil(Math.max(w, h) + stroke) + 4;
      dim += dim & 1;
      BufferedImage img = new BufferedImage(dim, dim, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      float c = dim / 2.0F;
      Path2D.Float path = new Path2D.Float();
      path.moveTo(c - w / 2.0F, c - h / 2.0F);
      path.lineTo(c + w / 2.0F, c);
      path.lineTo(c - w / 2.0F, c + h / 2.0F);
      g.draw(path);
      g.dispose();
      int[] argb = img.getRGB(0, 0, dim, dim, null, 0, dim);
      ByteBuffer buffer = ByteBuffer.allocateDirect(argb.length * 4);
      for (int p : argb) {
         // RGB 统一写白色，只用 alpha 表示覆盖率；否则线性过滤时透明黑会把边缘拉暗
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
