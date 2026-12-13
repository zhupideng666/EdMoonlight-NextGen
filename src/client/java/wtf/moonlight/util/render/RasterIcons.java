package wtf.moonlight.util.render;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.render.legacy.GlStateManager;

/**
 * 图标光栅化的公共管道：Java2D 位图 → 白色 alpha 纹理 → 一个 quad。
 *
 * <p>按钮图标（播放键、箭头、月亮）都是先把形状光栅成位图再当纹理贴出去，
 * 上传与绘制这两段以前在每个图标类里各写一份，这里收成一处。</p>
 */
public final class RasterIcons {
   private RasterIcons() {
   }

   /**
    * 把 Java2D 画好的 ARGB 位图上传成纹理。
    *
    * <p>RGB 统一写白色，只用 alpha 表示覆盖率：线性过滤时如果保留透明黑，
    * 边缘会被拉暗一圈。</p>
    *
    * @return 新建的纹理 id（调用方负责缓存和删除）
    */
   public static int uploadWhiteAlpha(BufferedImage image) {
      int dim = image.getWidth();
      int[] argb = image.getRGB(0, 0, dim, dim, null, 0, dim);
      ByteBuffer buffer = ByteBuffer.allocateDirect(argb.length * 4);
      for (int pixel : argb) {
         buffer.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) (pixel >>> 24));
      }

      buffer.flip();
      int id = GL11.glGenTextures();
      GlStateManager.bindTexture(id);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
      GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, dim, dim, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
      return id;
   }

   /** 以 (cx, cy) 为中心画边长 2×half 的纹理 quad；绑定纹理、颜色和混合状态由调用方设置。 */
   public static void quad(float cx, float cy, float half) {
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
   }

   /**
    * 以原点为中心画一个 quad（配合 pushMatrix / translate / rotate 用），
    * 调用方已经把坐标系挪到图标中心。
    */
   public static void quadAtOrigin(float half) {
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
   }
}
