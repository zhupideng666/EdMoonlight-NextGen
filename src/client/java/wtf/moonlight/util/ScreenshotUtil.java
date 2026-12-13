package wtf.moonlight.util;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import java.awt.image.BufferedImage;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ARGB;

/**
 * 把当前 Minecraft 帧缓冲读成原始像素。
 *
 * <p>必须在客户端渲染线程（addScheduledTask / 事件回调）调用：OpenGL 读回无法搬到工作线程。
 * 图片翻转、裁剪和 PNG 编码交给 {@link Raw#toImage}，由调用方放到 Workers.IO 上执行。</p>
 *
 * <p>读取方式和原版 {@code ScreenShotHelper} 一致（BGRA + UNSIGNED_INT_8_8_8_8_REV），
 * 因此支持 OptiFine 的 framebuffer，也支持 macOS 上 texture 比可视区域大的情况。</p>
 */
public final class ScreenshotUtil {
   private ScreenshotUtil() {
   }

   public static Raw capture() {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getWindow() == null) {
         throw new IllegalStateException("OpenGL context is not available");
      }

      RenderTarget framebuffer = mc.gameRenderer.mainRenderTarget();
      int textureWidth = framebuffer.width;
      int textureHeight = framebuffer.height;
      int imageWidth = Math.min(mc.getWindow().getWidth(), textureWidth);
      int imageHeight = Math.min(mc.getWindow().getHeight(), textureHeight);
      if (imageWidth <= 0 || imageHeight <= 0 || textureWidth <= 0 || textureHeight <= 0) {
         throw new IllegalStateException("Invalid framebuffer size: " + textureWidth + "x" + textureHeight);
      }

      GpuTexture texture = framebuffer.getColorTexture();
      if (texture == null) {
         throw new IllegalStateException("Tried to capture screenshot of an incomplete framebuffer");
      }

      int[] pixels = new int[textureWidth * textureHeight];
      CompletableFuture<Void> ready = new CompletableFuture<>();
      GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "EdMoonlight screenshot buffer", 9, (long) textureWidth * textureHeight * texture.getFormat().blockSize());
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      encoder.copyTextureToBuffer(texture, buffer, 0L, () -> {
         try (com.mojang.blaze3d.buffers.GpuBufferSlice.MappedView view = buffer.map(true, false)) {
            for (int y = 0; y < textureHeight; y++) {
               for (int x = 0; x < textureWidth; x++) {
                  int pixel = view.data().getInt((x + y * textureWidth) * texture.getFormat().blockSize());
                  pixels[x + y * textureWidth] = ARGB.fromABGR(pixel) | 0xFF000000;
               }
            }
            ready.complete(null);
         } catch (Throwable t) {
            ready.completeExceptionally(t);
         } finally {
            buffer.close();
         }
      }, 0, 0, 0, textureWidth, textureHeight);
      return new Raw(pixels, textureWidth, imageWidth, imageHeight, ready);
   }

  /** 一次截图产生的原始像素；不可变，可安全交给工作线程。 */
   public static final class Raw {
      private final int[] pixels;
      private final int textureWidth;
      private final int imageWidth;
      private final int imageHeight;
      private final CompletableFuture<Void> ready;

      private Raw(int[] pixels, int textureWidth, int imageWidth, int imageHeight, CompletableFuture<Void> ready) {
         this.pixels = pixels;
         this.textureWidth = textureWidth;
         this.imageWidth = imageWidth;
         this.imageHeight = imageHeight;
         this.ready = ready;
      }

      public int width() {
         return this.imageWidth;
      }

      public int height() {
         return this.imageHeight;
      }

  /**
  * 取一块区域并转成 BufferedImage。x/y/width/height 都是相对于整张截图的百分比（0-100），
  * 全屏传 (0, 0, 100, 100) 即可。OpenGL 的行是从下往上的，这里会顺便垂直翻转。
  */
      public BufferedImage toImage(float xPercent, float yPercent, float widthPercent, float heightPercent) {
         this.ready.join();
         float x = clamp(xPercent, 0.0F, 100.0F);
         float y = clamp(yPercent, 0.0F, 100.0F);
         float width = clamp(widthPercent, 0.0F, 100.0F);
         float height = clamp(heightPercent, 0.0F, 100.0F);

         int x0 = clamp(Math.round(this.imageWidth * (x / 100.0F)), 0, this.imageWidth - 1);
         int y0 = clamp(Math.round(this.imageHeight * (y / 100.0F)), 0, this.imageHeight - 1);
         int x1 = clamp(Math.round(this.imageWidth * ((x + width) / 100.0F)), x0 + 1, this.imageWidth);
         int y1 = clamp(Math.round(this.imageHeight * ((y + height) / 100.0F)), y0 + 1, this.imageHeight);

         int cropWidth = x1 - x0;
         int cropHeight = y1 - y0;
         BufferedImage image = new BufferedImage(cropWidth, cropHeight, BufferedImage.TYPE_INT_RGB);

         for (int row = 0; row < cropHeight; row++) {
  // 原图第 0 行是屏幕底部；可视区域最上面一行对应 raw 的第 imageHeight-1 行。
  // 逐行写入，避免再复制一整块 int[]（4K 截图可以省下约 33MB）。
            int sourceRow = this.imageHeight - 1 - (y0 + row);
            image.setRGB(0, row, cropWidth, 1, this.pixels, sourceRow * this.textureWidth + x0, cropWidth);
         }

         return image;
      }

      private static float clamp(float value, float min, float max) {
         return Math.max(min, Math.min(max, value));
      }

      private static int clamp(int value, int min, int max) {
         return Math.max(min, Math.min(max, value));
      }
   }
}
