package wtf.moonlight.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public final class JsonUtil {
   private JsonUtil() {
   }

  /** o[key] 是字符串/数字/布尔时返回其字符串形式；o 为 null、键不存在或不是基本类型时返回 ""。 */
   public static String str(JsonObject o, String key) {
      return str(o, key, "");
   }

   public static String str(JsonObject o, String key, String fallback) {
      JsonElement e = o == null ? null : o.get(key);
      return e != null && e.isJsonPrimitive() ? e.getAsString() : fallback;
   }
}
