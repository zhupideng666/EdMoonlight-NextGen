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

   public static Identifier getResourceLocation(String uuid) {
      if (SKIN_CACHE.containsKey(uuid)) {
         return SKIN_CACHE.get(uuid);
      } else {
         String imageUrl = "http://crafatar.com/avatars/" + uuid + "?overlay=true";
         Identifier resourceLocation = Identifier.fromNamespaceAndPath(Client.RESOURCE_ID, "skins/" + uuid);
         SKIN_CACHE.put(uuid, resourceLocation);
         Workers.IO.execute(() -> {
            try (InputStream input = URI.create(imageUrl).toURL().openStream(); NativeImage image = NativeImage.read(input)) {
               mc.execute(() -> mc.getTextureManager().register(resourceLocation, new DynamicTexture(() -> "Crafatar avatar " + uuid, image)));
            } catch (Exception e) {
               Client.LOGGER.warn("Failed to download skin {}", uuid, e);
            }
         });
         return resourceLocation;
      }
   }
}
