package wtf.moonlight.util;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import wtf.moonlight.Client;
import wtf.moonlight.util.misc.InstanceAccess;

public class SkinUtil implements InstanceAccess {
   private static final Map<String, Identifier> SKIN_CACHE = new HashMap<>();
  /** Avatars whose download finished and were uploaded (until then the id points at the missing texture). */
   private static final java.util.Set<String> LOADED = java.util.concurrent.ConcurrentHashMap.newKeySet();

   public static boolean isLoaded(String uuid) {
      return LOADED.contains(uuid);
   }

   public static Identifier getResourceLocation(String uuid) {
      if (SKIN_CACHE.containsKey(uuid)) {
         return SKIN_CACHE.get(uuid);
      } else {
         String imageUrl = "https://crafatar.com/avatars/" + uuid + "?overlay=true";
  // 1.8: new ResourceLocation("skins/" + uuid + "?overlay=true")；'?' / '=' 不是合法的 Identifier 字符
         Identifier resourceLocation = Identifier.fromNamespaceAndPath(Client.RESOURCE_ID, "skins/" + uuid);
         SKIN_CACHE.put(uuid, resourceLocation);
  // 1.8 ThreadDownloadImageData：后台下载，下完再上传成纹理
         Workers.IO.execute(() -> {
            try (InputStream input = URI.create(imageUrl).toURL().openStream()) {
  // DynamicTexture 接管 image（不能在这里 close）
               NativeImage image = NativeImage.read(input);
               mc.execute(() -> {
                  mc.getTextureManager().register(resourceLocation, new DynamicTexture(() -> "Crafatar avatar " + uuid, image));
                  LOADED.add(uuid);
               });
            } catch (Exception e) {
               Client.LOGGER.warn("Failed to download skin {}", uuid, e);
            }
         });
         return resourceLocation;
      }
   }
}
