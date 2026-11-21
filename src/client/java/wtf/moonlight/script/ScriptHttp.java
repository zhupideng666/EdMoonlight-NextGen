package wtf.moonlight.script;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import org.mozilla.javascript.Scriptable;

/**
 * http.get / http.post / http.request：后台线程请求，回调在主线程执行：callback(body, status, headers)，
 * 失败时 callback(null, 0, errorMessage)。没有同步版本（会卡住游戏）。
 */
final class ScriptHttp {
   static final ExecutorService POOL = Executors.newFixedThreadPool(3, r -> {
      Thread t = new Thread(r, "EdMoonlight-JS-HTTP");
      t.setDaemon(true);
      return t;
   });

   private ScriptHttp() {
   }

   private static void request(Script script, String method, String url, String body, Object headers, Object callback) {
      Map<String, String> hs = new LinkedHashMap<>();
      if (Js.isObj(headers)) {
         for (Object k : Js.keys(headers)) {
            String key = String.valueOf(k);
            hs.put(key, Js.str(Js.get(headers, key)));
         }
      }

      POOL.submit(() -> {
         Object[] result;
         try {
            HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "EdMoonlight-JS");
            hs.forEach(c::setRequestProperty);
            if (body != null) {
               c.setDoOutput(true);
               try (OutputStream out = c.getOutputStream()) {
                  out.write(body.getBytes(StandardCharsets.UTF_8));
               }
            }

            int status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            if (in != null) {
               try (InputStream i = in) {
                  i.transferTo(buf);
               }
            }

            Map<String, String> rh = new LinkedHashMap<>();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
               if (e.getKey() != null && !e.getValue().isEmpty()) {
                  rh.put(e.getKey().toLowerCase(), e.getValue().get(0));
               }
            }

            result = new Object[]{buf.toString(StandardCharsets.UTF_8), status, rh};
         } catch (Exception e) {
            result = new Object[]{null, 0, e.toString()};
         }

         Object[] r = result;
         if (Js.isFn(callback)) {
            Minecraft.getInstance().execute(() -> {
               if (script.active()) {
                  script.invoke("http callback", callback, null, r, Script.FRAME_BUDGET);
               }
            });
         }
      });
   }

   static Scriptable create(Script script) {
      Scriptable t = Js.obj();
      // get(url, callback, [headers])
      Js.defProc(t, "get", a -> request(script, "GET", a.str(1), null, a.arg(3), a.arg(2)));
      // post(url, body | object(按 JSON 发送), callback, [headers])
      Js.defProc(t, "post", a -> {
         Object body = a.arg(2);
         Scriptable headers = a.isObj(4) ? a.obj(4) : Js.obj();
         String text;
         if (Js.isObj(body)) {
            text = ScriptJson.encode(body, false);
            if (Js.isNil(Js.get(headers, "Content-Type"))) {
               Js.set(headers, "Content-Type", "application/json");
            }
         } else {
            text = a.s(2, "");
         }

         request(script, "POST", a.str(1), text, headers, a.arg(3));
      });
      // request{method="PUT", url=..., body=..., headers={...}, callback=fn}
      Js.defProc(t, "request", a -> {
         Scriptable o = a.obj(1);
         Object body = Js.get(o, "body");
         Object url = Js.get(o, "url");
         if (Js.isNil(url)) {
            throw Js.error("http.request: url expected");
         }

         request(script, Js.s(o, "method", "GET").toUpperCase(), Js.str(url),
            Js.isNil(body) ? null : Js.isObj(body) ? ScriptJson.encode(body, false) : Js.str(body), Js.get(o, "headers"), Js.get(o, "callback"));
      });
      return t;
   }
}
