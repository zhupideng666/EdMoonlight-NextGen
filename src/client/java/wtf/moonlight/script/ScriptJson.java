package wtf.moonlight.script;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JS 对象 / 数组 ↔ JSON；JSON 读取结果是 Map / List 等普通 Java 数据，再由 Js.of 转成当前作用域的 JS 值。 */
final class ScriptJson {
   static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

   private ScriptJson() {
   }

   static JsonElement toJson(Object v) {
      return toJson(v, 0);
   }

   private static JsonElement toJson(Object v, int depth) {
      if (depth > 64) {
         throw Js.error("json: object nested too deep (cycle?)");
      }

      if (Js.isNil(v)) {
         return JsonNull.INSTANCE;
      }

      if (v instanceof Boolean b) {
         return new JsonPrimitive(b);
      }

      if (v instanceof Number n) {
         return new JsonPrimitive(n);
      }

      if (v instanceof CharSequence s) {
         return new JsonPrimitive(s.toString());
      }

      if (Js.isArr(v)) {
         JsonArray a = new JsonArray();
         for (Object x : Js.list(v)) {
            a.add(toJson(x, depth + 1));
         }

         return a;
      }

      if (Js.isObj(v)) {
         JsonObject o = new JsonObject();
         for (Object k : Js.keys(v)) {
            String key = String.valueOf(k);
            o.add(key, toJson(Js.get(v, key), depth + 1));
         }

         return o;
      }

      return new JsonPrimitive(Js.str(v));
   }

   static Object toJava(JsonElement e) {
      if (e == null || e.isJsonNull()) {
         return null;
      }

      if (e.isJsonPrimitive()) {
         JsonPrimitive p = e.getAsJsonPrimitive();
         if (p.isBoolean()) {
            return p.getAsBoolean();
         }

         if (p.isNumber()) {
            return p.getAsDouble();
         }

         return p.getAsString();
      }

      if (e.isJsonArray()) {
         List<Object> out = new ArrayList<>();
         for (JsonElement x : e.getAsJsonArray()) {
            out.add(toJava(x));
         }

         return out;
      }

      Map<String, Object> out = new LinkedHashMap<>();
      for (Map.Entry<String, JsonElement> x : e.getAsJsonObject().entrySet()) {
         out.put(x.getKey(), toJava(x.getValue()));
      }

      return out;
   }

   static String encode(Object v, boolean pretty) {
      return (pretty ? PRETTY : COMPACT).toJson(toJson(v));
   }

   static Object decode(String s) {
      try {
         return Js.of(toJava(new JsonParser().parse(s)));
      } catch (Exception e) {
         throw Js.error("json: " + e.getMessage());
      }
   }
}
