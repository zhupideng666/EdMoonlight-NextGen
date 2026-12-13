package wtf.moonlight.gui.hud;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.render.ColorUtil;

/**
 * HUD 实例与可移动内置元素的管理：渲染、类型注册、保存（elements.json 的 "$huds"）。
 * 编辑器通过 items() 拿到所有元素（自定义实例 + 内置元素适配器，见 BuiltinHuds）。
 */
public final class HudManager {
  /** 可添加的类型（HUD 面板“添加”里的顺序）。 */
   public static final List<String> TYPES = Arrays.asList("Watermark", "Text", "Clock", "FPS", "Ping", "Coordinates", "Speed", "Server");
   private static HudManager instance;
   private final Minecraft mc = Minecraft.getInstance();
   private final List<HudInstance> instances = new ArrayList<>();
   public final HudTransform notifications = new HudTransform();
   public final HudTransform arraylist = new HudTransform();
  /** AutoPlay 胜利横幅（VictoryBanner）：HUD 编辑器里的位置偏移与缩放，缩放范围放宽到 50%–600%。 */
   public final HudTransform victory = new HudTransform(0.5F, 6.0F);
   private boolean loaded;
   private int nextId = 1;

   private HudManager() {
      Client.INSTANCE.getEventManager().register(this);
   }

   public static HudManager get() {
      if (instance == null) {
         instance = new HudManager();
      }

      return instance;
   }

   public List<HudInstance> instances() {
      return this.instances;
   }

   public boolean anyWatermark(String style) {
      for (HudInstance i : this.instances) {
         if (i instanceof WatermarkHud w && w.style.is(style)) {
            return true;
         }
      }

      return false;
   }

   private HudInstance create(String type, String uid) {
      return type.equals("Watermark") ? new WatermarkHud(uid) : new InfoHud(uid, type);
   }

  /** 新建实例：同类型第二个起标题带序号（Text 2、Text 3）。 */
   public HudInstance add(String type) {
      HudInstance hud = this.create(type, "hud" + this.nextId++);
      int same = 0;
      for (HudInstance i : this.instances) {
         if (i.type.equals(type)) {
            same++;
         }
      }

      if (same > 0) {
         hud.title = type + " " + (same + 1);
      }

      this.instances.add(hud);
      return hud;
   }

   public void remove(HudInstance hud) {
      this.instances.remove(hud);
   }

   public HudItem find(String id) {
      for (HudItem item : this.items()) {
         if (item.id().equals(id)) {
            return item;
         }
      }

      return null;
   }

  /** 编辑器里的全部元素：自定义实例在前，内置元素在后。 */
   public List<HudItem> items() {
      List<HudItem> list = new ArrayList<>(this.instances);
      list.addAll(wtf.moonlight.script.ScriptManager.hudItems());
      list.addAll(BuiltinHuds.items(this));
      return list;
   }

  // ---------------------------------------------------------------- 渲染

   private boolean canRender() {
      return this.mc.player != null && this.mc.level != null && !this.mc.debugEntries.isOverlayVisible();
   }

  /** 实例在屏幕上的区域（夹在屏幕内）。 */
   private float[] place(HudInstance hud, ScaledResolution sr) {
      float[] s = hud.size();
      float k = hud.scale.getValue();
      float w = s[0] * k;
      float h = s[1] * k;
      float x = Math.max(0.0F, Math.min(sr.getScaledWidth() - w, hud.x * sr.getScaledWidth()));
      float y = Math.max(0.0F, Math.min(sr.getScaledHeight() - h, hud.y * sr.getScaledHeight()));
      return new float[]{x, y, w, h};
   }

   private void begin(float[] b, float k) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(b[0], b[1], 0.0F);
      GlStateManager.scale(k, k, 1.0F);
      if (Math.abs(k - 1.0F) > 1.0E-3F) {
         FontRenderer.linearFilter = true;
      }
   }

   private void end() {
      FontRenderer.linearFilter = false;
      GlStateManager.popMatrix();
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (!this.canRender()) {
         return;
      }

      this.ensureDefaults();
      this.syncWatermarkStyle();
      ScaledResolution sr = event.scaledResolution();
      for (HudInstance hud : this.instances) {
         if (!hud.visible()) {
            hud.setLastBounds(null);
            continue;
         }

         float[] b = this.place(hud, sr);
         hud.setLastBounds(b);
         this.begin(b, hud.scale.getValue());
         try {
            hud.draw();
         } finally {
            this.end();
         }
      }

      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (!this.canRender() || event.getShaderType() == Shader2DEvent.ShaderType.GLOW) {
         return;
      }

      ScaledResolution sr = new ScaledResolution(this.mc);
      for (HudInstance hud : this.instances) {
         if (hud.visible()) {
            float[] b = this.place(hud, sr);
            this.begin(b, hud.scale.getValue());
            try {
               hud.drawMask(event.getShaderType() == Shader2DEvent.ShaderType.BLUR);
            } finally {
               this.end();
            }
         }
      }
   }

  // ---------------------------------------------------------------- 保存 / 读取

  /**
  * 旧配置迁移：第一次运行时按 Watermark 模块原来的样式建一个水印实例。
  * 为确保用户看到水印，每次打开 HUD 编辑器时都检查：没有水印实例就建一个 EdMoonlight 的。
  */
   private void ensureDefaults() {
      if (this.loaded) {
         return;
      }

      this.loaded = true;
      if (this.instances.isEmpty()) {
         this.createDefaultWatermark();
      }
   }

  /** HUD 编辑器打开时调用：没有水印实例就建一个 EdMoonlight 样式的，并开启 Watermark 模块。 */
   public void ensureWatermark() {
      boolean hasWatermark = false;
      for (HudInstance i : this.instances) {
         if (i instanceof WatermarkHud) {
            hasWatermark = true;
            break;
         }
      }

      if (!hasWatermark) {
         this.createDefaultWatermark();
  // 开启 Watermark 模块（总开关）
         if (!WatermarkHud.module().isEnabled()) {
            WatermarkHud.module().setEnabled(true);
         }
      }
   }

  /** ClickGUI 的 Watermark Mode ↔ 第一个水印实例的样式；没有实例时在 ClickGUI 里改样式就建一个。 */
   private void syncWatermarkStyle() {
      WatermarkHud first = null;
      for (HudInstance i : this.instances) {
         if (i instanceof WatermarkHud w) {
            first = w;
            break;
         }
      }

      if (first == null && WatermarkHud.module().styleChangedWithoutInstance()) {
         this.createDefaultWatermark();
         return;
      }

      WatermarkHud.module().syncStyle(first);
   }

   private void createDefaultWatermark() {
      WatermarkHud hud = (WatermarkHud)this.add("Watermark");
      String style = WatermarkHud.module().watemarkMode.getValue();
      hud.style.setValue(style);
      ScaledResolution sr = new ScaledResolution(this.mc);
      if (style.equals("NeverLose")) {
         wtf.moonlight.gui.widget.Widget nl = Client.INSTANCE.getWidgetManager().get("Watermark");
         hud.x = nl == null ? 0.004F : nl.x + 2.0F / sr.getScaledWidth();
         hud.y = nl == null ? 0.008F : nl.y + 0.5F / sr.getScaledHeight();
      } else {
  // 原样式画在固定坐标，保持原来的位置
         float[] box = WatermarkHud.module().styleBounds(style);
         hud.x = box[0] / sr.getScaledWidth();
         hud.y = box[1] / sr.getScaledHeight();
      }
   }

   public JsonObject save() {
      JsonObject root = new JsonObject();
      JsonArray list = new JsonArray();
      for (HudInstance hud : this.instances) {
         JsonObject o = new JsonObject();
         o.addProperty("id", hud.uid);
         o.addProperty("type", hud.type);
         o.addProperty("title", hud.title);
         o.addProperty("x", hud.x);
         o.addProperty("y", hud.y);
         o.addProperty("shown", hud.shown);
         JsonObject values = new JsonObject();
         for (Value v : hud.values()) {
  // nlOptions / edOptions 是模块的值，随模块配置保存
            if (v != WatermarkHud.module().nlOptions && v != WatermarkHud.module().edOptions) {
               writeValue(values, v);
            }
         }

         o.add("values", values);
         list.add(o);
      }

      root.add("instances", list);
      root.add("notifications", saveTransform(this.notifications));
      root.add("arraylist", saveTransform(this.arraylist));
      root.add("victory", saveTransform(this.victory));
      return root;
   }

   public void load(JsonObject root) {
      this.loaded = true;
      this.instances.clear();
      if (root.has("instances")) {
         for (JsonElement e : root.getAsJsonArray("instances")) {
            JsonObject o = e.getAsJsonObject();
            String type = o.get("type").getAsString();
            if (!TYPES.contains(type)) {
               continue;
            }

            String uid = o.get("id").getAsString();
            HudInstance hud = this.create(type, uid);
            hud.title = o.has("title") ? o.get("title").getAsString() : type;
            hud.x = o.get("x").getAsFloat();
            hud.y = o.get("y").getAsFloat();
            hud.shown = !o.has("shown") || o.get("shown").getAsBoolean();
            if (o.has("values")) {
               JsonObject values = o.getAsJsonObject("values");
               for (Value v : hud.values()) {
                  if (values.has(v.getName())) {
                     readValue(v, values.get(v.getName()));
                  }
               }
            }

            this.instances.add(hud);
            try {
               this.nextId = Math.max(this.nextId, Integer.parseInt(uid.replace("hud", "")) + 1);
            } catch (NumberFormatException var9) {
            }
         }
      }

      loadTransform(this.notifications, root.getAsJsonObject("notifications"));
      loadTransform(this.arraylist, root.getAsJsonObject("arraylist"));
      loadTransform(this.victory, root.getAsJsonObject("victory"));
   }

   private static JsonObject saveTransform(HudTransform t) {
      JsonObject o = new JsonObject();
      o.addProperty("dx", t.offsetX);
      o.addProperty("dy", t.offsetY);
      o.addProperty("scale", t.scale.getValue());
      return o;
   }

   private static void loadTransform(HudTransform t, JsonObject o) {
      if (o != null) {
         t.offsetX = o.has("dx") ? o.get("dx").getAsFloat() : 0.0F;
         t.offsetY = o.has("dy") ? o.get("dy").getAsFloat() : 0.0F;
         t.scale.setValue(o.has("scale") ? o.get("scale").getAsFloat() : 1.0F);
      }
   }

   public static void writeValue(JsonObject o, Value v) {
      if (v instanceof SliderValue s) {
         o.addProperty(v.getName(), s.getValue());
      } else if (v instanceof BoolValue b) {
         o.addProperty(v.getName(), b.get());
      } else if (v instanceof ListValue l) {
         o.addProperty(v.getName(), l.getValue());
      } else if (v instanceof StringValue s) {
         o.addProperty(v.getName(), s.getValue());
      } else if (v instanceof ColorValue c) {
         JsonObject color = new JsonObject();
         color.addProperty("RGB", c.getValue().getRGB());
         color.addProperty("Alpha", c.getAlpha());
         o.add(v.getName(), color);
      } else if (v instanceof MultiBoolValue m) {
         JsonObject opts = new JsonObject();
         for (BoolValue b : m.getValues()) {
            opts.addProperty(b.getName(), b.get());
         }

         o.add(v.getName(), opts);
      }
   }

   public static void readValue(Value v, JsonElement e) {
      try {
         if (v instanceof SliderValue s) {
            s.setValue(e.getAsFloat());
         } else if (v instanceof BoolValue b) {
            b.set(e.getAsBoolean());
         } else if (v instanceof ListValue l) {
            l.setValue(e.getAsString());
         } else if (v instanceof StringValue s) {
            s.setText(e.getAsString());
         } else if (v instanceof ColorValue c) {
            JsonObject color = e.getAsJsonObject();
            c.setValue(ColorUtil.applyOpacity(new Color(color.get("RGB").getAsInt()), color.get("Alpha").getAsFloat()));
         } else if (v instanceof MultiBoolValue m) {
            JsonObject opts = e.getAsJsonObject();
            for (BoolValue b : m.getValues()) {
               if (opts.has(b.getName())) {
                  b.set(opts.get(b.getName()).getAsBoolean());
               }
            }
         }
      } catch (Exception var3) {
  // 类型对不上（旧版本或手改过的文件）时保留默认值
      }
   }
}
