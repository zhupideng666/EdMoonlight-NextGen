// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** 只服务 music.163.com 一个站点，所以只按 cookie 名存值，忽略 Domain/Path。 */
public final class CookieJar {
   private final ConcurrentHashMap<String, String> values = new ConcurrentHashMap<>();

   public String get(String name) {
      return this.values.get(name);
   }

   public Map<String, String> snapshot() {
      return new TreeMap<>(this.values);
   }

   public synchronized void replaceAll(Map<String, String> cookies) {
      this.values.clear();
      cookies.forEach((k, v) -> {
         if (v != null && !v.isEmpty()) {
            this.values.put(k, v);
         }
      });
   }

  /** 合并 Set-Cookie 的结果；值为空串表示服务端要求删除。 */
   public synchronized void apply(Map<String, String> changes) {
      changes.forEach((k, v) -> {
         if (v == null || v.isEmpty()) {
            this.values.remove(k);
         } else {
            this.values.put(k, v);
         }
      });
   }

   public void clear() {
      this.values.clear();
   }

   public boolean isEmpty() {
      return this.values.isEmpty();
   }

   public String header() {
      return this.snapshot().entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("; "));
   }

   public static Map<String, String> parseSetCookies(List<String> setCookieHeaders) {
      Map<String, String> out = new TreeMap<>();
      for (String header : setCookieHeaders) {
         String[] parts = header.split(";");
         int eq = parts[0].indexOf('=');
         if (eq <= 0) {
            continue;
         }

         String name = parts[0].substring(0, eq).trim();
         String value = parts[0].substring(eq + 1).trim();
         for (int i = 1; i < parts.length; i++) {
            if (parts[i].trim().toLowerCase(Locale.ROOT).equals("max-age=0")) {
               value = "";
            }
         }

         out.put(name, value);
      }

      return out;
   }
}
