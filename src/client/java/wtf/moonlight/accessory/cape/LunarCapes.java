package wtf.moonlight.accessory.cape;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import wtf.moonlight.accessory.AccessoryAssets;
import wtf.moonlight.accessory.PixelImage;
import wtf.moonlight.accessory.StripTexture;

/**
 * Lunar 披风：贴图不随客户端打包，按 SHA-1 从 Lunar 的 CDN 下载并缓存到 &lt;数据目录&gt;/accessories/capes/。
 * 披风图是竖排的帧条，每帧是原版披风 UV 的 22×17 区域按整数倍放大（88×68、176×136、704×544 …）；
 * 合成到 64×32 × 倍数 的画布左上角，原版 LayerCape 的 UV 不用改。
 */
public final class LunarCapes {
   private static final String CDN = "https://textures.lunarclientcdn.com/file/";
   private static final int MAX_BYTES = 32 << 20;
   private static String loadingId;
   private static CompletableFuture<StripTexture> loading;
   private static String activeId;
   private static StripTexture active;
   private static String error;
   private static final int THUMBNAIL_CAPACITY = 24;
   private static final Map<String, CompletableFuture<StripTexture>> THUMBNAILS = new LinkedHashMap<>(32, 0.75F, true);

   private LunarCapes() {
   }

   /** 目录里的一条：id、名字、贴图 SHA-1、帧时长（tick，0 = 静态）、帧宽高（mcmeta，0 = 未知）。 */
   public record Entry(String id, String name, String sha1, int frameTime, int frameW, int frameH) {
   }

   /** 选中的披风纹理；正在下载 / 失败返回 null。只在渲染线程调用。 */
   public static StripTexture texture(Entry e) {
      if (e == null) {
         release();
         return null;
      }

      if (e.id().equals(activeId)) {
         return active;
      }

      if (!e.id().equals(loadingId)) {
         loadingId = e.id();
         error = null;
         loading = AccessoryAssets.async(() -> {
            try {
               return compose(e, PixelImage.decode(fetch(e.sha1())));
            } catch (Exception ex) {
               AccessoryAssets.LOG.warn("[Accessories] cape {} ({}) failed: {}", e.name(), e.sha1(), ex.toString());
               error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
               return null;
            }
         });
      }

      if (loading != null && loading.isDone()) {
         StripTexture t = loading.getNow(null);
         if (active != null) {
            active.delete();
         }

         active = t;
         activeId = loadingId;
         loading = null;
         return active;
      }

      return null;
   }

   /** 目录里的动态披风纹理；各项独立缓存，下载中 / 失败返回 null。只在渲染线程调用。 */
   public static StripTexture thumbnail(Entry e) {
      if (e == null || e.frameTime() <= 0) {
         return null;
      }

      CompletableFuture<StripTexture> f = THUMBNAILS.get(e.id());
      if (f == null) {
         f = AccessoryAssets.async(() -> {
            try {
               return compose(e, PixelImage.decode(fetch(e.sha1())));
            } catch (Exception ex) {
               AccessoryAssets.LOG.warn("[Accessories] cape thumbnail {} ({}) failed: {}", e.name(), e.sha1(), ex.toString());
               return null;
            }
         });
         THUMBNAILS.put(e.id(), f);
         Iterator<Map.Entry<String, CompletableFuture<StripTexture>>> it = THUMBNAILS.entrySet().iterator();
         while (THUMBNAILS.size() > THUMBNAIL_CAPACITY && it.hasNext()) {
            CompletableFuture<StripTexture> evicted = it.next().getValue();
            it.remove();
            evicted.thenAccept(t -> {
               if (t != null) {
                  net.minecraft.client.Minecraft.getInstance().execute(t::delete);
               }
            });
         }
      }

      return f.isDone() ? f.getNow(null) : null;
   }

   /** 状态文字（下载中 / 失败原因），没有返回 null。 */
   public static String status(Entry e) {
      if (e == null) {
         return null;
      } else if (e.id().equals(loadingId) && loading != null) {
         return "Downloading…";
      } else if (e.id().equals(activeId) && active == null) {
         return error == null ? "Failed to load" : "Failed: " + error;
      }

      return null;
   }

   public static void release() {
      if (active != null) {
         active.delete();
      }

      active = null;
      activeId = null;
      loadingId = null;
      loading = null;
   }

   private static byte[] fetch(String sha1) throws IOException {
      if (!sha1.matches("[0-9a-f]{40}")) {
         throw new IOException("bad hash");
      }

      File file = new File(AccessoryAssets.cacheDir("capes"), sha1);
      if (file.isFile()) {
         byte[] data = Files.readAllBytes(file.toPath());
         if (sha1.equals(sha1(data))) {
            return data;
         }
      }

      HttpURLConnection c = (HttpURLConnection)new URL(CDN + sha1).openConnection();
      c.setConnectTimeout(8000);
      c.setReadTimeout(15000);
      // CDN 拒绝没有 UA 的请求（403）
      c.setRequestProperty("User-Agent", "Mozilla/5.0 EdMoonlight");
      if (c.getResponseCode() != 200) {
         throw new IOException("HTTP " + c.getResponseCode());
      }

      byte[] data;
      try (InputStream in = c.getInputStream()) {
         java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
         byte[] buf = new byte[16384];
         int n;
         while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_BYTES) {
               throw new IOException("too large");
            }
         }

         data = out.toByteArray();
      }

      if (!sha1.equals(sha1(data))) {
         throw new IOException("checksum mismatch");
      }

      java.nio.file.Path tmp = Files.createTempFile(file.getParentFile().toPath(), sha1, ".tmp");
      try {
         Files.write(tmp, data);
         Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
         return data;
      } finally {
         Files.deleteIfExists(tmp);
      }
   }

   private static String sha1(byte[] data) {
      try {
         byte[] d = MessageDigest.getInstance("SHA-1").digest(data);
         StringBuilder sb = new StringBuilder();
         for (byte b : d) {
            sb.append(String.format("%02x", b));
         }

         return sb.toString();
      } catch (Exception e) {
         return "";
      }
   }

   /** 切帧并放到 64×32 倍数的画布左上角。帧宽高比不是 22:17 时把整张图当作完整的 64×32 披风贴图。 */
   static StripTexture compose(Entry e, PixelImage img) {
      int w = img.width;
      int frameH = e.frameW() > 0 && e.frameH() > 0 ? Math.max(1, Math.round((float)e.frameH() * w / e.frameW())) : img.height;
      boolean region = Math.abs((float)w / frameH - 22.0F / 17.0F) < 0.02F;
      if (!region) {
         // 普通 64×32 / 64×64 风格的整张贴图（少数自定义披风）
         frameH = e.frameTime() > 0 && e.frameW() > 0 ? frameH : img.height;
         int count = Math.max(1, img.height / frameH);
         return strip(img, w, frameH, w, frameH, count, e.frameTime());
      }

      int scale = Math.max(1, Math.round(w / 22.0F));
      int count = e.frameTime() > 0 ? Math.max(1, img.height / frameH) : 1;
      return strip(img, 64 * scale, 32 * scale, w, frameH, count, e.frameTime());
   }

   private static StripTexture strip(PixelImage img, int canvasW, int canvasH, int fw, int fh, int count, int frameTime) {
      int rw = Math.min(fw, canvasW);
      int rh = Math.min(fh, canvasH);
      int[][] frames = new int[count][];
      int[] order = new int[count];
      int[] times = new int[count];
      for (int i = 0; i < count; i++) {
         frames[i] = img.crop(0, i * fh, rw, rh);
         order[i] = i;
         times[i] = Math.max(1, frameTime);
      }

      return new StripTexture(canvasW, canvasH, rw, rh, frames, order, times);
   }
}
