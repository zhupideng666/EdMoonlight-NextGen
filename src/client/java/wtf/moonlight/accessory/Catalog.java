package wtf.moonlight.accessory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.LightCoordsUtil;
import wtf.moonlight.accessory.cape.LunarCapes;
import wtf.moonlight.accessory.wearable.WearableModel;
import wtf.moonlight.accessory.wearable.WearableRenderer;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.MoonPipelines;
import wtf.moonlight.util.render.engine.Offscreen;

/**
 * 可选饰品的目录（头饰 / 翅膀 / 披风 / 宠物），供 ClickGUI 选择器列出、搜索、画缩略图。
 * 头饰和翅膀没有预览图，缩略图直接画 3D 模型；动态披风使用原始动画贴图，其余披风和宠物用打包的预览 PNG。
 */
public final class Catalog {
   public static final class Entry {
      public final String id;
      public final String name;
      /** 小写名字，搜索用。 */
      public final String key;
      /** 头饰 / 翅膀：模型路径（相对 wearable/models/）；宠物：gek 路径；披风：null。 */
      public final String path;
      public final String preview;
      public final LunarCapes.Entry cape;
      public final boolean hasShiny;

      Entry(String id, String name, String path, String preview, LunarCapes.Entry cape, boolean hasShiny) {
         this.id = id;
         this.name = name;
         this.key = name.toLowerCase();
         this.path = path;
         this.preview = preview;
         this.cape = cape;
         this.hasShiny = hasShiny;
      }
   }

   private static final TextureCache PREVIEWS = new TextureCache(400);
   private static final int MODEL_PREVIEW_CAPACITY = 24;
   private static final float MODEL_PREVIEW_SUPERSAMPLING = 2.0F;
   private static final Map<String, Offscreen.Target> MODEL_PREVIEWS = new LinkedHashMap<>(32, 0.75F, true);
   private static Catalog headwear;
   private static Catalog wings;
   private static Catalog capes;
   private static Catalog pets;
   public final String noun;
   public final List<Entry> entries;
   private final Map<String, Entry> byId = new HashMap<>();
   /** 缩略图宽高比（高 / 宽）。 */
   public final float aspect;

   private Catalog(String noun, List<Entry> entries, float aspect) {
      this.noun = noun;
      this.entries = Collections.unmodifiableList(entries);
      this.aspect = aspect;
      for (Entry e : entries) {
         this.byId.put(e.id, e);
      }
   }

   public Entry get(String id) {
      return id == null || id.isEmpty() ? null : this.byId.get(id);
   }

   public static synchronized Catalog headwear() {
      if (headwear == null) {
         List<Entry> list = new ArrayList<>();
         for (String[] r : AccessoryAssets.tsv("headwear.tsv")) {
            if (r.length >= 2) {
               list.add(new Entry(r[0], r[1], r[0] + "/normal", null, null, r.length > 2 && r[2].equals("1")));
            }
         }

         headwear = new Catalog("hats", list, 1.0F);
      }

      return headwear;
   }

   public static synchronized Catalog wings() {
      if (wings == null) {
         List<Entry> list = new ArrayList<>();
         for (String[] r : AccessoryAssets.tsv("wings.tsv")) {
            if (r.length >= 2) {
               list.add(new Entry(r[0], r[1], "wings/" + r[0], null, null, false));
            }
         }

         wings = new Catalog("wings", list, 1.0F);
      }

      return wings;
   }

   public static synchronized Catalog capes() {
      if (capes == null) {
         List<Entry> list = new ArrayList<>();
         for (String[] r : AccessoryAssets.tsv("capes.tsv")) {
            if (r.length >= 6) {
               LunarCapes.Entry c = new LunarCapes.Entry(r[0], r[1], r[2], parse(r[3]), parse(r[4]), parse(r[5]));
               list.add(new Entry(r[0], r[1], null, "previews/capes/" + r[0] + ".png", c, false));
            }
         }

         capes = new Catalog("capes", list, 44.0F / 28.0F);
      }

      return capes;
   }

   public static synchronized Catalog pets() {
      if (pets == null) {
         List<Entry> list = new ArrayList<>();
         for (String[] r : AccessoryAssets.tsv("pets.tsv")) {
            if (r.length >= 3) {
               list.add(new Entry(r[0], r[1], r[2], "previews/pets/" + r[0] + ".png", null, false));
            }
         }

         pets = new Catalog("pets", list, 1.0F);
      }

      return pets;
   }

   private static int parse(String s) {
      try {
         return Integer.parseInt(s.trim());
      } catch (NumberFormatException e) {
         return 0;
      }
   }

   /**
    * 在 (x, y, w, h) 里画缩略图（GUI 坐标，调用方已设裁剪）。spin = 模型转角（度）。
    * 返回 false = 还没加载好（调用方可画占位）。
    */
   public boolean drawThumbnail(Entry e, float x, float y, float w, float h, float alpha, float spin) {
      if (e.cape != null && e.cape.frameTime() > 0) {
         StripTexture animated = LunarCapes.thumbnail(e.cape);
         if (animated != null && drawImage(animated, x, y, w, h, alpha, true)) {
            return true;
         }
      }

      if (e.preview != null) {
         StripTexture t = PREVIEWS.get(e.preview);
         return t == null ? PREVIEWS.failed(e.preview) : drawImage(t, x, y, w, h, alpha, false);
      }

      WearableModel m = WearableRenderer.model(e.path);
      if (m == null) {
         return WearableRenderer.failed(e.path);
      }

      if (!WearableRenderer.ready(m) || alpha < 0.05F) {
         return false;
      }

      float pixels = Math.max(1.0F, DropdownGUI.currentPixelScale()) * MODEL_PREVIEW_SUPERSAMPLING;
      int targetW = Math.max(64, Math.min(1024, (int)Math.ceil(w * pixels)));
      int targetH = Math.max(64, Math.min(1024, (int)Math.ceil(h * pixels)));
      Offscreen.Target target = modelTarget(e.path, targetW, targetH);
      target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
      target.clear();
      Offscreen.begin(target, targetW, targetH);
      try {
         float[] b = m.bounds;
         float size = Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2]));
         float scale = Math.min(targetW, targetH) * 0.78F / Math.max(1.0E-3F, size);
         PoseStack pose = new PoseStack();
         pose.translate(0.0F, 0.0F, -2000.0F);
         pose.translate(targetW / 2.0F, targetH / 2.0F, 150.0F);
         // GUI 的 y 向下：绕 X 转 180°（y、z 同时取反，行列式仍为正，背面剔除不受影响）
         pose.scale(scale, -scale, -scale);
         pose.mulPose(Axis.XP.rotationDegrees(-18.0F));
         pose.mulPose(Axis.YP.rotationDegrees(spin));
         pose.translate(-(b[0] + b[3]) / 2.0F, -(b[1] + b[4]) / 2.0F, -(b[2] + b[5]) / 2.0F);
         Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
         Offscreen.renderFeatures(collector -> WearableRenderer.draw(m, pose, collector, LightCoordsUtil.FULL_BRIGHT));
      } finally {
         Offscreen.end();
      }

      int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
      Draw2D.texture(MoonPipelines.SHAPE_TEX_PREMUL, target.texture(FilterMode.LINEAR), x, y, w, h, 0.0F, 1.0F, 1.0F, 0.0F,
         a << 24 | a << 16 | a << 8 | a);
      return true;
   }

   private static Offscreen.Target modelTarget(String path, int width, int height) {
      Offscreen.Target target = Offscreen.ensure(MODEL_PREVIEWS.get(path), width, height);
      MODEL_PREVIEWS.put(path, target);
      Iterator<Map.Entry<String, Offscreen.Target>> it = MODEL_PREVIEWS.entrySet().iterator();
      while (MODEL_PREVIEWS.size() > MODEL_PREVIEW_CAPACITY && it.hasNext()) {
         it.next().getValue().destroy();
         it.remove();
      }

      return target;
   }

   private static boolean drawImage(StripTexture t, float x, float y, float w, float h, float alpha, boolean cape) {
      var texture = t.bind();
      if (texture == null) {
         return false;
      }

      float imageW = t.canvasW;
      float imageH = t.canvasH;
      if (cape) {
         float scale = Math.max(1.0F, t.canvasW / 64.0F);
         boolean region = Math.abs((float)t.regionW / t.regionH - 22.0F / 17.0F) < 0.02F;
         imageW = region ? t.regionW / 2.0F : Math.min(t.regionW, 11.0F * scale);
         imageH = region ? t.regionH : Math.min(t.regionH, 17.0F * scale);
      }

      float ar = imageH / Math.max(1.0F, imageW);
      float dw = w, dh = w * ar;
      if (dh > h) {
         dh = h;
         dw = h / ar;
      }

      float dx = x + (w - dw) / 2.0F, dy = y + (h - dh) / 2.0F;
      int color = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F) << 24 | 0xFFFFFF;
      Draw2D.texture(RenderUtil.texture(texture), dx, dy, dw, dh, 0.0F, 0.0F, imageW / t.canvasW, imageH / t.canvasH, color);
      return true;
   }
}
