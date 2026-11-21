package wtf.moonlight.script;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.Client;

/** storage：每个脚本一个 JSON 文件（scripts/data/<脚本名>.json），改动后 30 秒内或卸载时写盘。 */
final class ScriptStorage {
   private final File file;
   private JsonObject data;
   private boolean dirty;
   private long dirtySince;

   ScriptStorage(File file) {
      this.file = file;
   }

   private JsonObject data() {
      if (this.data == null) {
         this.data = new JsonObject();
         if (this.file.isFile()) {
            try {
               JsonElement e = new JsonParser().parse(new String(Files.readAllBytes(this.file.toPath()), StandardCharsets.UTF_8));
               if (e.isJsonObject()) {
                  this.data = e.getAsJsonObject();
               }
            } catch (Exception e) {
               Client.LOGGER.warn("[Script] could not read {}", this.file, e);
            }
         }
      }

      return this.data;
   }

   synchronized Object get(String key) {
      return Js.of(ScriptJson.toJava(this.data().get(key)));
   }

   synchronized void set(String key, Object v) {
      if (Js.isNil(v)) {
         this.data().remove(key);
      } else {
         this.data().add(key, ScriptJson.toJson(v));
      }

      this.markDirty();
   }

   synchronized Scriptable all() {
      Map<String, Object> values = new LinkedHashMap<>();
      for (Map.Entry<String, JsonElement> e : this.data().entrySet()) {
         values.put(e.getKey(), ScriptJson.toJava(e.getValue()));
      }

      return (Scriptable)Js.of(values);
   }

   synchronized void clear() {
      this.data = new JsonObject();
      this.markDirty();
   }

   private void markDirty() {
      if (!this.dirty) {
         this.dirty = true;
         this.dirtySince = System.currentTimeMillis();
      }
   }

   synchronized void tick() {
      if (this.dirty && System.currentTimeMillis() - this.dirtySince > 30_000L) {
         this.save();
      }
   }

   synchronized void save() {
      if (!this.dirty || this.data == null) {
         return;
      }

      this.dirty = false;
      try {
         File parent = this.file.getParentFile();
         if (parent != null && !parent.isDirectory()) {
            parent.mkdirs();
         }

         Files.write(this.file.toPath(), ScriptJson.PRETTY.toJson(this.data).getBytes(StandardCharsets.UTF_8));
      } catch (Exception e) {
         Client.LOGGER.warn("[Script] could not write {}", this.file, e);
      }
   }
}
