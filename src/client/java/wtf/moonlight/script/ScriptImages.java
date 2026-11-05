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
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/**
 * draw.image 的纹理缓存：脚本目录下的图片文件、http(s) 图片（后台下载，下好之前不画）、
 * 或资源路径（"minecraft:textures/items/apple.png"）。
 */
final class ScriptImages {
   private static final Map<String, Entry> cache = new ConcurrentHashMap<>();

   private static final class Entry {
      volatile ResourceLocation location;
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

      File f = new File(path);
      if (!f.isAbsolute() && script.dir != null) {
         f = new File(script.dir, path);
      }

      if (f.isFile()) {
         try {
            upload(e, ImageIO.read(f), path);
         } catch (Exception ex) {
            e.failed = true;
         }
      } else {
         e.location = new ResourceLocation(path);
      }

      return e;
   }

   private static void upload(Entry e, BufferedImage img, String name) {
      if (img == null) {
         e.failed = true;
         return;
      }

      Runnable r = () -> {
         DynamicTexture tex = new DynamicTexture(img);
         e.width = img.getWidth();
         e.height = img.getHeight();
         e.location = Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("lua_image", tex);
      };
      if (Minecraft.getMinecraft().isCallingFromMinecraftThread()) {
         r.run();
      } else {
         Minecraft.getMinecraft().addScheduledTask(r);
      }
   }

   /** 画图；图片还没下载好 / 读取失败时返回 false。 */
   static boolean draw(Script script, String path, float x, float y, float w, float h, int tint) {
      Entry e = get(script, path);
      if (e.failed || e.location == null) {
         return false;
      }

      GlStateManager.enableBlend();
      GlStateManager.enableTexture2D();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.color((tint >> 16 & 0xFF) / 255.0F, (tint >> 8 & 0xFF) / 255.0F, (tint & 0xFF) / 255.0F, (tint >>> 24) / 255.0F);
      Minecraft.getMinecraft().getTextureManager().bindTexture(e.location);
      Gui.drawModalRectWithCustomSizedTexture(x, y, 0.0F, 0.0F, w, h, w, h);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      return true;
   }

   /** {宽, 高}；未加载好时 nil。 */
   static int[] size(Script script, String path) {
      Entry e = get(script, path);
      return e.location == null ? null : new int[]{e.width, e.height};
   }

   static void release(Script script) {
      cache.entrySet().removeIf(en -> {
         if (en.getValue().owner == script && en.getKey().startsWith(script.name + "|")) {
            ResourceLocation loc = en.getValue().location;
            if (loc != null) {
               Minecraft.getMinecraft().getTextureManager().deleteTexture(loc);
            }

            return true;
         }

         return false;
      });
   }
}
