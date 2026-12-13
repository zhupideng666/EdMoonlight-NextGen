// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.cache;



import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import javax.imageio.ImageIO;
import wtf.moonlight.music.core.api.JdkHttpTransport;

/**
 * 封面下载与解码：在 IO 执行器上请求 `?param=NxN` 的缩略图，解码并缩放成 size×size 的 ARGB 像素。
 * 不碰 GL；纹理上传由渲染层的 TextureBridge 在主线程做。内存 LRU，正在下载的同一张图只下一次。
 */
public final class ImageCache {
   public record Pixels(int width, int height, int[] argb) {
   }

   private static final int MAX_ENTRIES = 64;
   private final Executor executor;
   private final HttpClient client;
   private final Map<String, CompletableFuture<Pixels>> entries = new LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, CompletableFuture<Pixels>> eldest) {
         return this.size() > MAX_ENTRIES;
      }
   };

   public ImageCache(Executor executor) {
      this.executor = executor;
      this.client = HttpClient.newBuilder().executor(executor).connectTimeout(Duration.ofSeconds(8L)).followRedirects(HttpClient.Redirect.NORMAL).build();
   }

   public static String key(String url, int size) {
      return url + "#" + size;
   }

  /** 失败的条目会被移除，下次再请求时重试。 */
   public synchronized CompletableFuture<Pixels> get(String url, int size) {
      String key = key(url, size);
      CompletableFuture<Pixels> existing = this.entries.get(key);
      if (existing != null) {
         return existing;
      }

      String sized = url + (url.contains("?") ? "&" : "?") + "param=" + size + "y" + size;
      HttpRequest request = HttpRequest.newBuilder(URI.create(sized)).timeout(Duration.ofSeconds(12L)).header("User-Agent", JdkHttpTransport.UA).GET().build();
      CompletableFuture<Pixels> future = this.client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray())
         .thenApplyAsync(response -> decode(response.body(), size), this.executor);
      this.entries.put(key, future);
      future.whenComplete((pixels, error) -> {
         if (error != null) {
            synchronized (this) {
               this.entries.remove(key, future);
            }
         }
      });
      return future;
   }

   static Pixels decode(byte[] bytes, int size) {
      BufferedImage source;
      try {
         source = ImageIO.read(new ByteArrayInputStream(bytes));
      } catch (IOException e) {
         throw new IllegalStateException("cover decode failed", e);
      }

      if (source == null) {
         throw new IllegalStateException("unsupported cover format");
      }

      BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = scaled.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
  // 居中裁成正方形
      int side = Math.min(source.getWidth(), source.getHeight());
      int sx = (source.getWidth() - side) / 2;
      int sy = (source.getHeight() - side) / 2;
      g.drawImage(source, 0, 0, size, size, sx, sy, sx + side, sy + side, null);
      g.dispose();
      return new Pixels(size, size, scaled.getRGB(0, 0, size, size, null, 0, size));
   }
}
