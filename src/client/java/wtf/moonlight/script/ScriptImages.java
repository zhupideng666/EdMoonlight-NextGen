package wtf.moonlight.script;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * draw.image 的纹理缓存：脚本目录下的图片文件、http(s) 图片（后台下载，下好之前不画）、
 * 或资源路径（"minecraft:textures/items/apple.png"）。
 */
final class ScriptImages {
   private static final Map<String, Entry> cache = new ConcurrentHashMap<>();

   private static final class Entry {
      volatile Identifier location;
      volatile int width = 256;
      volatile int height = 256;
      volatile boolean failed;
      Script owner;
   }

   private ScriptImages() {
   }

   private static Entry get(Script script, String path) {
      String key = path.startsWith("http://") || path.startsWith("https://") || path.contains(":") && !new File(path).isAbsolute()
         ? path
         : script.name + "|" + path;
      return cache.computeIfAbsent(key, k -> load(script, path));
   }

   private static Entry load(Script script, String path) {
      Entry e = new Entry();
      e.owner = script;
      if (path.startsWith("http://") || path.startsWith("https://")) {
         ScriptHttp.POOL.submit(() -> {
            try {
               HttpURLConnection c = (HttpURLConnection)new URL(path).openConnection();
               c.setConnectTimeout(8000);
               c.setReadTimeout(15000);
               c.setRequestProperty("User-Agent", "EdMoonlight");
               try (InputStream in = c.getInputStream()) {
                  upload(e, ImageIO.read(in), path);
               }
            } catch (Exception ex) {
               e.failed = true;
            }
         });
         return e;
      }

  // 本地图片同样只能在沙箱 / 脚本目录里；不是合法相对路径就当资源 id（minecraft:textures/...）
      File f = null;
      if (!path.contains(":")) {
         f = ScriptSandbox.forRead(script, path);
      }

      if (f != null && f.isFile()) {
         if (f.length() > ScriptSandbox.MAX_READ) {
            e.failed = true;
            return e;
         }

         try {
            upload(e, ImageIO.read(f), path);
         } catch (Exception ex) {
            e.failed = true;
         }
      } else {
         e.location = Identifier.tryParse(path);
         e.failed = e.location == null;
      }

      return e;
   }

   private static void upload(Entry e, BufferedImage img, String name) {
      if (img == null) {
         e.failed = true;
         return;
      }

      Runnable r = () -> {
         e.width = img.getWidth();
         e.height = img.getHeight();
         e.location = Legacy18.registerDynamic("js_image", img);
      };
      if (Minecraft.getInstance().isSameThread()) {
         r.run();
      } else {
         Minecraft.getInstance().execute(r);
      }
   }

  /** 画图；图片还没下载好 / 读取失败时返回 false。 */
   static boolean draw(Script script, String path, float x, float y, float w, float h, int tint) {
      Entry e = get(script, path);
      if (e.failed || e.location == null) {
         return false;
      }

      wtf.moonlight.util.render.engine.Draw2D.texture(wtf.moonlight.util.render.RenderUtil.texture(e.location), x, y, w, h, 0.0F, 0.0F, 1.0F, 1.0F, tint);
      return true;
   }

  /** {width, height}；未加载好时 null。 */
   static int[] size(Script script, String path) {
      Entry e = get(script, path);
      return e.location == null ? null : new int[]{e.width, e.height};
   }

   static void release(Script script) {
      cache.entrySet().removeIf(en -> {
         if (en.getValue().owner == script && en.getKey().startsWith(script.name + "|")) {
            Identifier loc = en.getValue().location;
            if (loc != null) {
               if (loc.getNamespace().equals(wtf.moonlight.Client.RESOURCE_ID) && loc.getPath().startsWith("dynamic/")) {
                  Minecraft.getInstance().getTextureManager().release(loc);
               }
            }

            return true;
         }

         return false;
      });
   }
}
