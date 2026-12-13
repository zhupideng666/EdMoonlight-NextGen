package wtf.moonlight.script;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.gui.hud.HudManager;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.RangeValue;

/**
 * scripts-state.json：哪些脚本被禁用、自动重载开关，以及每个脚本的模块（开关 / 按键 / 隐藏 / 设置）
 * 和 HUD 元素（位置 / 显示 / 设置）。没加载的脚本的记录原样保留。
 */
final class ScriptState {
   private final File file;
   private JsonObject root = new JsonObject();
   private String lastWritten = "";
   boolean dirty;
  /** 正在恢复的脚本记录是 1.8 版存的（LWJGL2 键码）；26.2 写的记录带 "keys": "glfw"。 */
   private boolean legacyKeys;

   ScriptState(File file) {
      this.file = file;
   }

   void load() {
      try {
         if (this.file.isFile()) {
            JsonElement e = new JsonParser().parse(new String(Files.readAllBytes(this.file.toPath()), StandardCharsets.UTF_8));
            if (e.isJsonObject()) {
               this.root = e.getAsJsonObject();
            }
         }
      } catch (Exception e) {
         Client.LOGGER.warn("[Script] could not read {}", this.file, e);
      }
   }

   void save() {
      String text = ScriptJson.PRETTY.toJson(this.root);
      this.dirty = false;
      if (text.equals(this.lastWritten)) {
         return;
      }

      try {
         Files.write(this.file.toPath(), text.getBytes(StandardCharsets.UTF_8));
         this.lastWritten = text;
      } catch (Exception e) {
         Client.LOGGER.warn("[Script] could not write {}", this.file, e);
      }
   }

   boolean autoReload() {
      return !this.root.has("autoReload") || this.root.get("autoReload").getAsBoolean();
   }

   void setAutoReload(boolean on) {
      this.root.addProperty("autoReload", on);
      this.save();
   }

   private JsonArray disabledList() {
      if (!this.root.has("disabled") || !this.root.get("disabled").isJsonArray()) {
         this.root.add("disabled", new JsonArray());
      }

      return this.root.getAsJsonArray("disabled");
   }

   boolean disabled(String name) {
      for (JsonElement e : this.disabledList()) {
         if (e.getAsString().equalsIgnoreCase(name)) {
            return true;
         }
      }

      return false;
   }

   void setDisabled(String name, boolean disabled) {
      JsonArray list = new JsonArray();
      for (JsonElement e : this.disabledList()) {
         if (!e.getAsString().equalsIgnoreCase(name)) {
            list.add(e);
         }
      }

      if (disabled) {
         list.add(new com.google.gson.JsonPrimitive(name));
      }

      this.root.add("disabled", list);
   }

   private JsonObject script(String scriptName) {
      if (!this.root.has("scripts")) {
         this.root.add("scripts", new JsonObject());
      }

      JsonObject scripts = this.root.getAsJsonObject("scripts");
      if (!scripts.has(scriptName)) {
         scripts.add(scriptName, new JsonObject());
      }

      return scripts.getAsJsonObject(scriptName);
   }

   private boolean legacyKeys(String scriptName) {
      JsonObject s = this.script(scriptName);
      return !s.has("keys") || !"glfw".equals(s.get("keys").getAsString());
   }

   private JsonObject section(String scriptName, String kind) {
      JsonObject s = this.script(scriptName);
      if (!s.has(kind)) {
         s.add(kind, new JsonObject());
      }

      return s.getAsJsonObject(kind);
   }

   private static JsonObject values(List<Value> values) {
      JsonObject o = new JsonObject();
      for (Value v : values) {
         if (v instanceof wtf.moonlight.module.values.impl.LabelValue) {
            continue;
         }

         if (v instanceof wtf.moonlight.module.values.impl.KeyValue k) {
            o.addProperty(v.getName(), k.get());
         } else if (v instanceof RangeValue r) {
            JsonObject range = new JsonObject();
            range.addProperty("Low", r.getLow());
            range.addProperty("High", r.getHigh());
            o.add(v.getName(), range);
         } else {
            HudManager.writeValue(o, v);
         }
      }

      return o;
   }

   private int key(int stored) {
      return this.legacyKeys ? Legacy18.toGlfw(stored) : stored;
   }

   private void readValues(List<Value> values, JsonObject o) {
      if (o == null) {
         return;
      }

      for (Value v : values) {
         if (!o.has(v.getName())) {
            continue;
         }

         try {
            if (v instanceof wtf.moonlight.module.values.impl.KeyValue k) {
               k.set(this.key(o.get(v.getName()).getAsInt()));
            } else if (v instanceof RangeValue r) {
               JsonObject range = o.getAsJsonObject(v.getName());
               r.setRange(range.get("Low").getAsFloat(), range.get("High").getAsFloat());
            } else {
               HudManager.readValue(v, o.get(v.getName()));
            }
         } catch (Exception ignored) {
         }
      }
   }

  /** 脚本加到内置模块上的模式设置（scripts.<名字>.modeValues.<模块>/<模式>）。 */
   void applyMode(Script s, ScriptModes.Slot slot, ScriptModes.Entry e) {
      if (s.file == null) {
         return;
      }

      JsonObject all = this.section(s.name, "modeValues");
      String key = slot.module.getName() + "/" + e.name;
      if (all.has(key)) {
         this.legacyKeys = this.legacyKeys(s.name);
         try {
            readValues(e.values, all.getAsJsonObject(key));
         } finally {
            this.legacyKeys = false;
         }
      }
   }

   private void captureModes(Script s) {
      JsonObject all = this.section(s.name, "modeValues");
      for (Object[] o : s.modes) {
         ScriptModes.Slot slot = (ScriptModes.Slot)o[0];
         ScriptModes.Entry e = (ScriptModes.Entry)o[1];
         all.add(slot.module.getName() + "/" + e.name, values(e.values));
      }
   }

  /** 脚本卸载前：记下模块和 HUD 的当前状态。 */
   void capture(Script s) {
      if (s.file == null) {
         return;
      }

      boolean legacy = this.legacyKeys(s.name);
      JsonObject mods = this.section(s.name, "modules");
      if (legacy) {
  // 这个脚本的旧记录（1.8 键码）：模块键码转一次；设置里的 Key 值分不出类型，只在 apply 读的时候转
         this.legacyKeys = true;
         for (String k : mods.keySet()) {
            JsonObject o = mods.getAsJsonObject(k);
            if (o.has("key")) {
               o.addProperty("key", this.key(o.get("key").getAsInt()));
            }
         }

         this.legacyKeys = false;
      }

      this.script(s.name).addProperty("keys", "glfw");
      for (ScriptModule m : s.modules) {
         JsonObject o = new JsonObject();
         o.addProperty("enabled", m.isEnabled());
         o.addProperty("key", m.getKeyBind());
         o.addProperty("hidden", m.isHidden());
         o.add("values", values(m.getValues()));
         mods.add(m.getName(), o);
      }

      this.captureModes(s);
      JsonObject huds = this.section(s.name, "huds");
      for (ScriptHud h : s.huds) {
         JsonObject o = new JsonObject();
         o.addProperty("x", h.x);
         o.addProperty("y", h.y);
         o.addProperty("shown", h.shown);
         o.add("values", values(h.values));
         huds.add(h.name, o);
      }
   }

  /** 脚本加载后：恢复保存的状态；从没保存过的模块按 enabled 默认值开关。 */
   void apply(Script s) {
      if (s.file == null) {
         return;
      }

      this.legacyKeys = this.legacyKeys(s.name);
      JsonObject huds = this.section(s.name, "huds");
      for (ScriptHud h : s.huds) {
         JsonObject o = huds.has(h.name) ? huds.getAsJsonObject(h.name) : null;
         if (o != null) {
            h.x = o.has("x") ? o.get("x").getAsFloat() : h.x;
            h.y = o.has("y") ? o.get("y").getAsFloat() : h.y;
            h.shown = !o.has("shown") || o.get("shown").getAsBoolean();
            readValues(h.values, o.getAsJsonObject("values"));
         }
      }

      JsonObject mods = this.section(s.name, "modules");
      boolean quiet = Module.quietToggle;
      Module.quietToggle = true;
      try {
         for (ScriptModule m : s.modules) {
            JsonObject o = mods.has(m.getName()) ? mods.getAsJsonObject(m.getName()) : null;
            if (o == null) {
               if (m.defaultEnabled) {
                  m.setEnabled(true);
               }

               continue;
            }

            readValues(m.getValues(), o.getAsJsonObject("values"));
            m.setKeyBind(o.has("key") ? this.key(o.get("key").getAsInt()) : m.getKeyBind());
            m.setHidden(o.has("hidden") && o.get("hidden").getAsBoolean());
            if (o.has("enabled") && o.get("enabled").getAsBoolean()) {
               m.setEnabled(true);
            }
         }
      } finally {
         Module.quietToggle = quiet;
         this.legacyKeys = false;
      }
   }
}
