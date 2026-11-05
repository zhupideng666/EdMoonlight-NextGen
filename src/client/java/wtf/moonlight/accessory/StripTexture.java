package wtf.moonlight.accessory;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * 一张（可能带帧动画的）GL 纹理。像素在后台解码好，第一次 {@link #bind()} 时在渲染线程上传。
 * 动画只上传当前帧到画布的 region 区域（glTexSubImage2D），不为每帧建纹理。
 * 披风用 canvas &gt; region：帧只占画布左上角（原版披风 UV 的 22×17 区域）。
 */
public final class StripTexture {
   private static IntBuffer uploadBuffer;
   public final int canvasW;
   public final int canvasH;
   public final int regionW;
   public final int regionH;
   private final int[][] frames;
   /** 播放顺序：帧下标与持续 tick。 */
   private final int[] order;
   private final int[] times;
   private final int totalTicks;
   private int glId = -1;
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

   /** 绑定到 GL_TEXTURE_2D；需要时分配纹理并上传当前帧。只在渲染线程调用。 */
   public void bind() {
      if (this.deleted) {
         return;
      }

      if (this.glId == -1) {
         this.glId = GlStateManager.generateTexture();
         GlStateManager.bindTexture(this.glId);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
         IntBuffer buf = buffer(this.canvasW * this.canvasH);
         for (int i = 0; i < this.canvasW * this.canvasH; i++) {
            buf.put(0);
         }

         buf.flip();
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, this.canvasW, this.canvasH, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buf);
         this.uploaded = -1;
      } else {
         GlStateManager.bindTexture(this.glId);
      }

      int frame = this.currentFrame();
      if (frame != this.uploaded) {
         IntBuffer buf = buffer(this.regionW * this.regionH);
         buf.put(this.frames[frame], 0, this.regionW * this.regionH);
         buf.flip();
         GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, this.regionW, this.regionH, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buf);
         this.uploaded = frame;
      }
   }

   /** 释放 GL 纹理。只在渲染线程调用；之后 bind() 不再生效。 */
   public void delete() {
      this.deleted = true;
      if (this.glId != -1) {
         GlStateManager.deleteTexture(this.glId);
         this.glId = -1;
      }
   }

   private static IntBuffer buffer(int size) {
      if (uploadBuffer == null || uploadBuffer.capacity() < size) {
         uploadBuffer = BufferUtils.createIntBuffer(Math.max(size, 4096));
      }

      uploadBuffer.clear();
      return uploadBuffer;
   }
}
