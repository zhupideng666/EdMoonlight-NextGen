package wtf.moonlight.accessory;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import wtf.moonlight.accessory.image.WebpDecoder;

/** 解码后的 ARGB 像素（非预乘），只在后台线程创建，渲染线程只读。 */
public final class PixelImage {
   public final int width;
   public final int height;
   public final int[] argb;

   public PixelImage(int width, int height, int[] argb) {
      this.width = width;
      this.height = height;
      this.argb = argb;
   }

   /** PNG 或 WebP（无损）。 */
   public static PixelImage decode(byte[] data) throws IOException {
      if (data == null) {
         throw new IOException("no data");
      }

      BufferedImage img = WebpDecoder.isWebp(data) ? WebpDecoder.decode(data) : ImageIO.read(new ByteArrayInputStream(data));
      if (img == null) {
         throw new IOException("unsupported image");
      }

      int w = img.getWidth();
      int h = img.getHeight();
      if (w <= 0 || h <= 0 || (long)w * h > 16_777_216L) {
         throw new IOException("bad image size " + w + "x" + h);
      }

      return new PixelImage(w, h, img.getRGB(0, 0, w, h, null, 0, w));
   }

   /** 从 (x, y) 取 w×h 的子图；越界部分为透明。 */
   public int[] crop(int x, int y, int w, int h) {
      int[] out = new int[w * h];
      for (int j = 0; j < h; j++) {
         int sy = y + j;
         if (sy < 0 || sy >= this.height) {
            continue;
         }

         for (int i = 0; i < w; i++) {
            int sx = x + i;
            if (sx >= 0 && sx < this.width) {
               out[j * w + i] = this.argb[sy * this.width + sx];
            }
         }
      }

      return out;
   }
}
