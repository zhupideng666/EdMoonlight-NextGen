// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.render;



import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.TextureUtil;
import wtf.moonlight.util.render.legacy.GL11;
// EdMoonlight-PORT: 1.8 import org.lwjgl.opengl.GL12
import wtf.moonlight.music.core.cache.ImageCache;

/**
 * 像素 → GL 纹理。下载与解码在 IO 线程完成（ImageCache），这里只在主线程上传，
 * 每 10ms 最多传一张，避免一次进来好几张封面时某一帧卡住。
 * 所有方法只能在主线程（渲染线程）调用。
 */
public final class TextureBridge {
   public static final TextureBridge INSTANCE = new TextureBridge();
   private static final int MAX_TEXTURES = 16;
   private static final long UPLOAD_INTERVAL_NS = 10_000_000L;

   private record Ready(String key, ImageCache.Pixels pixels, boolean linear) {
   }

   private final Map<String, Integer> textures = new LinkedHashMap<>(16, 0.75F, true);
   private final Set<String> requested = ConcurrentHashMap.newKeySet();
   private final ConcurrentLinkedQueue<Ready> ready = new ConcurrentLinkedQueue<>();
   private long lastUpload;

   private TextureBridge() {
   }

  /** 已就绪返回 GL 纹理 id；否则发起加载（只发一次）并返回 -1。 */
   public int get(String key, Supplier<CompletableFuture<ImageCache.Pixels>> loader, boolean linear) {
      this.pump();
      Integer id = this.textures.get(key);
      if (id != null) {
         return id;
      }

      if (this.requested.add(key)) {
         loader.get().whenComplete((pixels, error) -> {
            if (error != null) {
  // 失败后允许下次重试
               this.requested.remove(key);
            } else {
               this.ready.add(new Ready(key, pixels, linear));
            }
         });
      }

      return -1;
   }

  /** 立即上传（小图，例如二维码）；同 key 会替换旧纹理。 */
   public int put(String key, ImageCache.Pixels pixels, boolean linear) {
      Integer old = this.textures.remove(key);
      if (old != null) {
         TextureUtil.deleteTexture(old);
      }

      this.requested.add(key);
      return this.upload(key, pixels, linear);
   }

   public boolean has(String key) {
      return this.textures.containsKey(key);
   }

   private void pump() {
      long now = System.nanoTime();
      if (now - this.lastUpload < UPLOAD_INTERVAL_NS) {
         return;
      }

      Ready next = this.ready.poll();
      if (next != null) {
         this.lastUpload = now;
         this.upload(next.key(), next.pixels(), next.linear());
      }
   }

   private int upload(String key, ImageCache.Pixels pixels, boolean linear) {
      int id = TextureUtil.glGenTextures();
      TextureUtil.allocateTexture(id, pixels.width(), pixels.height());
      TextureUtil.uploadTexture(id, pixels.argb(), pixels.width(), pixels.height());
      wtf.moonlight.util.render.legacy.LegacyTextures.setLinear(id, linear);
      this.textures.put(key, id);
      this.evict();
      return id;
   }

   private void evict() {
      Iterator<Map.Entry<String, Integer>> it = this.textures.entrySet().iterator();
      while (this.textures.size() > MAX_TEXTURES && it.hasNext()) {
         Map.Entry<String, Integer> eldest = it.next();
         TextureUtil.deleteTexture(eldest.getValue());
         this.requested.remove(eldest.getKey());
         it.remove();
      }
   }
}
