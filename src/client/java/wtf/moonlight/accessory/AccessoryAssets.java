package wtf.moonlight.accessory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 饰品资源：类路径读取（/assets/moonlight/accessories/...；1.8 在 /assets/minecraft/moonlight/ 下，26.2 资源命名空间是 moonlight）、后台加载线程、下载缓存目录。
 * 所有解析 / 解码都放到后台线程，GL 上传留给渲染线程（见 {@link StripTexture}）。
 */
public final class AccessoryAssets {
   public static final Logger LOG = LogManager.getLogger("EdMoonlight Accessories");
   public static final String ROOT = "/assets/" + wtf.moonlight.Client.RESOURCE_ID + "/accessories/";
   private static final ExecutorService WORKER = Executors.newFixedThreadPool(2, r -> {
      Thread t = new Thread(r, "EdMoonlight Accessories");
      t.setDaemon(true);
      t.setPriority(Thread.NORM_PRIORITY - 1);
      return t;
   });

   private AccessoryAssets() {
   }

   public static <T> CompletableFuture<T> async(Supplier<T> task) {
      return CompletableFuture.supplyAsync(task, WORKER);
   }

  /** 相对 ROOT 的路径；拒绝 ".." 与绝对路径。不存在时返回 null。 */
   public static byte[] read(String path) {
      if (path == null || path.contains("..") || path.startsWith("/") || path.contains("\\")) {
         return null;
      }

      try (InputStream in = AccessoryAssets.class.getResourceAsStream(ROOT + path)) {
         if (in == null) {
            return null;
         }

         ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, in.available()));
         byte[] buf = new byte[16384];
         int n;
         while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
         }

         return out.toByteArray();
      } catch (IOException e) {
         return null;
      }
   }

   public static JsonObject json(String path) {
      byte[] data = read(path);
      if (data == null) {
         return null;
      }

      try (Reader r = new InputStreamReader(new java.io.ByteArrayInputStream(data), StandardCharsets.UTF_8)) {
         JsonElement e = JsonParser.parseReader(r);
         return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
      } catch (Exception e) {
         AccessoryAssets.LOG.warn("[Accessories] bad json {}: {}", path, e.toString());
         return null;
      }
   }

  /** 制表符分隔的目录文件，每行一个 String[]（跳过空行）。 */
   public static List<String[]> tsv(String path) {
      List<String[]> rows = new ArrayList<>();
      byte[] data = read(path);
      if (data == null) {
         AccessoryAssets.LOG.warn("[Accessories] missing catalog {}", path);
         return rows;
      }

      for (String line : new String(data, StandardCharsets.UTF_8).split("\n")) {
         line = line.replace("\r", "");
         if (!line.isEmpty()) {
            rows.add(line.split("\t", -1));
         }
      }

      return rows;
   }

  /** 下载缓存：<数据目录>/accessories/<sub>。 */
   public static File cacheDir(String sub) {
      File dir = new File(new File(wtf.moonlight.Client.INSTANCE.getMainDir(), "accessories"), sub);
      if (!dir.isDirectory()) {
         dir.mkdirs();
      }

      return dir;
   }
}
