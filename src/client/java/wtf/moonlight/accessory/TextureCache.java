package wtf.moonlight.accessory;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 按资源路径共享的纹理（同一张图被多个模型引用时只解码 / 上传一次）。
 * 带容量上限：超出时淘汰最久未用的，在渲染线程上释放 GL 纹理。
 */
public final class TextureCache {
   private final int capacity;
   private final Map<String, CompletableFuture<StripTexture>> entries = new LinkedHashMap<>(64, 0.75F, true);

   public TextureCache(int capacity) {
      this.capacity = capacity;
   }

   /** 已就绪返回纹理；还在加载或失败返回 null。只在渲染线程调用。 */
   public StripTexture get(String path) {
      CompletableFuture<StripTexture> f = this.entries.get(path);
      if (f == null) {
         f = AccessoryAssets.async(() -> load(path));
         this.entries.put(path, f);
         this.trim();
      }

      return f.isDone() && !f.isCompletedExceptionally() ? f.getNow(null) : null;
   }

   public boolean failed(String path) {
      CompletableFuture<StripTexture> f = this.entries.get(path);
      return f != null && f.isDone() && (f.isCompletedExceptionally() || f.getNow(null) == null);
   }

   private void trim() {
      Iterator<Map.Entry<String, CompletableFuture<StripTexture>>> it = this.entries.entrySet().iterator();
      while (this.entries.size() > this.capacity && it.hasNext()) {
         CompletableFuture<StripTexture> f = it.next().getValue();
         it.remove();
         f.thenAccept(t -> {
            if (t != null) {
               net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(t::delete);
            }
         });
      }
   }

   private static StripTexture load(String path) {
      try {
         PixelImage img = PixelImage.decode(AccessoryAssets.read(path));
         byte[] meta = AccessoryAssets.read(path + ".mcmeta");
         JsonObject mcmeta = null;
         if (meta != null) {
            mcmeta = new com.google.gson.JsonParser().parse(new String(meta, StandardCharsets.UTF_8)).getAsJsonObject();
         }

         return StripTexture.fromStrip(img, mcmeta);
      } catch (Exception e) {
         AccessoryAssets.LOG.warn("[Accessories] texture {} failed: {}", path, e.toString());
         return null;
      }
   }
}
