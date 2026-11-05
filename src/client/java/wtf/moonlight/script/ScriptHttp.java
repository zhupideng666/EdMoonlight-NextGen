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
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

/**
 * http.get / http.post / http.request：后台线程请求，回调在主线程执行：callback(body, status, headers)，
 * 失败时 callback(nil, 0, errorMessage)。没有同步版本（会卡住游戏）。
 */
final class ScriptHttp {
   static final ExecutorService POOL = Executors.newFixedThreadPool(3, r -> {
      Thread t = new Thread(r, "EdMoonlight-Lua-HTTP");
      t.setDaemon(true);
      return t;
   });

   private ScriptHttp() {
   }

   private static void request(Script script, String method, String url, String body, LuaValue headers, LuaValue callback) {
      Map<String, String> hs = new LinkedHashMap<>();
      if (headers.istable()) {
         for (Varargs k = headers.next(LuaValue.NIL); !k.arg1().isnil(); k = headers.next(k.arg1())) {
            hs.put(k.arg1().tojstring(), k.arg(2).tojstring());
         }
      }

      POOL.submit(() -> {
         LuaValue[] result;
         try {
            HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "EdMoonlight-Lua");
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

            LuaTable rh = new LuaTable();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
               if (e.getKey() != null && !e.getValue().isEmpty()) {
                  rh.set(e.getKey().toLowerCase(), e.getValue().get(0));
               }
            }

            result = new LuaValue[]{LuaValue.valueOf(buf.toString(StandardCharsets.UTF_8)), LuaValue.valueOf(status), rh};
         } catch (Exception e) {
            result = new LuaValue[]{LuaValue.NIL, LuaValue.valueOf(0), LuaValue.valueOf(e.toString())};
         }

         LuaValue[] r = result;
         if (callback.isfunction()) {
            Minecraft.getMinecraft().addScheduledTask(() -> {
               if (script.active()) {
                  script.invoke("http callback", callback, LuaValue.varargsOf(r));
               }
            });
         }
      });
   }

   static LuaTable create(Script script) {
      LuaTable t = new LuaTable();
      // get(url, callback, [headers])
      t.set("get", Lua.proc("get", a -> request(script, "GET", a.checkjstring(1), null, a.arg(3), a.arg(2))));
      // post(url, body | table(按 JSON 发送), callback, [headers])
      t.set("post", Lua.proc("post", a -> {
         LuaValue body = a.arg(2);
         LuaValue headers = a.arg(4).istable() ? a.arg(4) : new LuaTable();
         String text;
         if (body.istable()) {
            text = ScriptJson.encode(body, false);
            if (headers.get("Content-Type").isnil()) {
               headers.set("Content-Type", "application/json");
            }
         } else {
            text = body.optjstring("");
         }

         request(script, "POST", a.checkjstring(1), text, headers, a.arg(3));
      }));
      // request{method="PUT", url=..., body=..., headers={...}, callback=fn}
      t.set("request", Lua.proc("request", a -> {
         LuaValue o = a.checktable(1);
         LuaValue body = o.get("body");
         request(script, Lua.s(o, "method", "GET").toUpperCase(), o.get("url").checkjstring(),
            body.isnil() ? null : body.istable() ? ScriptJson.encode(body, false) : body.tojstring(), o.get("headers"), o.get("callback"));
      }));
      return t;
   }
}
