package wtf.moonlight.accessory;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import wtf.moonlight.Client;

/**
 * 一张（可能带帧动画的）纹理。像素在后台解码好，第一次 {@link #bind()} 时在渲染线程上传。
 * 动画只把当前帧写到画布的 region 区域，不为每帧建纹理。
 * 披风用 canvas &gt; region：帧只占画布左上角（原版披风 UV 的 22×17 区域）。
 */
public final class StripTexture {
   private static final AtomicInteger ID_COUNTER = new AtomicInteger();
   public final int canvasW;
   public final int canvasH;
   public final int regionW;
   public final int regionH;
   private final int[][] frames;
  /** 播放顺序：帧下标与持续 tick。 */
   private final int[] order;
   private final int[] times;
   private final int totalTicks;
   private Texture texture;
   private Identifier id;
   private int uploaded = -1;
   private boolean deleted;

   public StripTexture(int canvasW, int canvasH, int regionW, int regionH, int[][] frames, int[] order, int[] times) {
      this.canvasW = canvasW;
      this.canvasH = canvasH;
      this.regionW = regionW;
      this.regionH = regionH;
      this.frames = frames;
      this.order = order;
      this.times = times;
      int total = 0;
      for (int t : times) {
         total += Math.max(1, t);
      }

      this.totalTicks = Math.max(1, total);
   }

   public static StripTexture still(PixelImage img) {
      return new StripTexture(img.width, img.height, img.width, img.height, new int[][]{img.argb}, new int[]{0}, new int[]{1});
   }

  /**
  * 按 .mcmeta（可为 null）切帧。规则同原版：帧宽默认 = 图宽，帧高默认 = 帧宽；
  * mcmeta 里的 width/height 是帧尺寸（Lunar 资源里与实际像素同比例，按图宽换算）。
  */
   public static StripTexture fromStrip(PixelImage img, JsonObject mcmeta) {
      JsonObject anim = mcmeta != null && mcmeta.has("animation") && mcmeta.get("animation").isJsonObject() ? mcmeta.getAsJsonObject("animation") : null;
      if (anim == null) {
         return still(img);
      }

      int fw = img.width;
      int fh = img.width;
      if (anim.has("width") && anim.has("height")) {
         int mw = Math.max(1, anim.get("width").getAsInt());
         int mh = Math.max(1, anim.get("height").getAsInt());
         fw = img.width;
         fh = Math.max(1, Math.round((float)mh * img.width / mw));
      } else if (anim.has("height")) {
         fh = Math.max(1, anim.get("height").getAsInt());
      }

      int count = Math.max(1, img.height / fh);
      if (count <= 1) {
         return still(img);
      }

      int[][] frames = new int[count][];
      for (int i = 0; i < count; i++) {
         frames[i] = img.crop(0, i * fh, fw, fh);
      }

      int defTime = anim.has("frametime") ? Math.max(1, anim.get("frametime").getAsInt()) : 1;
      List<int[]> seq = new ArrayList<>();
      if (anim.has("frames") && anim.get("frames").isJsonArray()) {
         JsonArray arr = anim.getAsJsonArray("frames");
         for (JsonElement e : arr) {
            int index;
            int time = defTime;
            if (e.isJsonObject()) {
               JsonObject o = e.getAsJsonObject();
               index = o.has("index") ? o.get("index").getAsInt() : 0;
               if (o.has("time")) {
                  time = Math.max(1, o.get("time").getAsInt());
               }
            } else {
               index = e.getAsInt();
            }

            if (index >= 0 && index < count) {
               seq.add(new int[]{index, time});
            }
         }
      }

      if (seq.isEmpty()) {
         for (int i = 0; i < count; i++) {
            seq.add(new int[]{i, defTime});
         }
      }

      int[] order = new int[seq.size()];
      int[] times = new int[seq.size()];
      for (int i = 0; i < seq.size(); i++) {
         order[i] = seq.get(i)[0];
         times[i] = seq.get(i)[1];
      }

      return new StripTexture(fw, fh, fw, fh, frames, order, times);
   }

   public boolean animated() {
      return this.order.length > 1;
   }

   private int currentFrame() {
      if (this.order.length == 1) {
         return this.order[0];
      }

      int tick = (int)(System.currentTimeMillis() / 50L % this.totalTicks);
      for (int i = 0; i < this.order.length; i++) {
         tick -= Math.max(1, this.times[i]);
         if (tick < 0) {
            return this.order[i];
         }
      }

      return this.order[0];
   }

  /**
  * 需要时分配纹理并上传当前帧，返回可用于 RenderType / Draw2D 的纹理 id（已删除返回 null）。只在渲染线程调用。
  * <p>
  * 26.2：没有裸 GL 纹理，改为注册到 TextureManager 的 {@link DynamicTexture}（采样器同 1.8：NEAREST + CLAMP_TO_EDGE）；
  * 换帧时把当前帧写进 NativeImage 的 region 区域再整张上传（26.2 的 writeToTexture 没有子区域版本）。
  */
   public Identifier bind() {
      if (this.deleted) {
         return null;
      }

      if (this.texture == null) {
         int n = ID_COUNTER.incrementAndGet();
         this.id = Identifier.fromNamespaceAndPath(Client.RESOURCE_ID, "dynamic/accessory/" + n);
         this.texture = new Texture("EdMoonlight accessory " + n, this.canvasW, this.canvasH);
         Minecraft.getInstance().getTextureManager().register(this.id, this.texture);
         this.uploaded = -1;
      }

      int frame = this.currentFrame();
      if (frame != this.uploaded) {
         NativeImage img = this.texture.getPixels();
         int[] px = this.frames[frame];
         for (int y = 0; y < this.regionH; y++) {
            for (int x = 0; x < this.regionW; x++) {
               img.setPixel(x, y, px[y * this.regionW + x]);
            }
         }

         this.texture.upload();
         this.uploaded = frame;
      }

      return this.id;
   }

  /** 释放纹理。只在渲染线程调用；之后 bind() 不再生效。 */
   public void delete() {
      this.deleted = true;
      if (this.texture != null) {
         Minecraft.getInstance().getTextureManager().release(this.id);
         this.texture = null;
         this.id = null;
      }
   }

  /** 画布全透明初始化（同 1.8 先上传全 0 的画布），采样器为 NEAREST + CLAMP_TO_EDGE。 */
   private static final class Texture extends DynamicTexture {
      Texture(String label, int w, int h) {
         super(() -> label, w, h, true);
         this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
      }
   }
}
