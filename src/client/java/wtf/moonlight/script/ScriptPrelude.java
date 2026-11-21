package wtf.moonlight.script;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.Client;

/** 每个作用域都有的 JS 辅助：polyfill（Java 风格的 list.size() / s.equals() ...）和 prelude.js（dump、console、setTimeout、task ...）。 */
final class ScriptPrelude {
   /**
    * Raven 的 Java 脚本习惯写 list.size()、list.get(i)、s.equals("x")：给 JS 的数组 / 字符串补上这些方法（不可枚举）。
    * 公用作用域和脚本作用域都装（事件参数里的数组可能是公用作用域建的）。
    */
   private static final String POLYFILL = String.join("\n",
      "(function () {",
      "  function d(o, n, f) { if (!Object.prototype.hasOwnProperty.call(o, n)) Object.defineProperty(o, n, {value: f, writable: true, configurable: true, enumerable: false}); }",
      "  d(Array.prototype, 'size', function () { return this.length; });",
      "  d(Array.prototype, 'get', function (i) { return this[i]; });",
      "  d(Array.prototype, 'isEmpty', function () { return this.length === 0; });",
      "  d(Array.prototype, 'contains', function (x) { return this.indexOf(x) >= 0; });",
      "  d(String.prototype, 'equals', function (x) { return String(this) === String(x); });",
      "  d(String.prototype, 'equalsIgnoreCase', function (x) { return String(this).toLowerCase() === String(x).toLowerCase(); });",
      "  d(String.prototype, 'contains', function (x) { return String(this).indexOf(String(x)) >= 0; });",
      "  d(String.prototype, 'isEmpty', function () { return this.length === 0; });",
      "})();"
   );
   private static String prelude;

   private ScriptPrelude() {
   }

   static void polyfill(Context cx, Scriptable scope) {
      cx.evaluateString(scope, POLYFILL, "polyfill.js", 1, null);
   }

   static void run(Context cx, Scriptable scope) {
      String src = source();
      if (src == null) {
         return;
      }

      try {
         cx.evaluateString(scope, src, "prelude.js", 1, null);
      } catch (RhinoException e) {
         Client.LOGGER.error("[Script] prelude failed: {}", Script.message(e));
      }
   }

   private static String source() {
      if (prelude == null) {
         try (InputStream in = ScriptPrelude.class.getResourceAsStream(ScriptResources.ROOT + "prelude.js")) {
            if (in == null) {
               Client.LOGGER.warn("[Script] prelude.js missing from jar");
               return null;
            }

            prelude = new String(in.readAllBytes(), StandardCharsets.UTF_8);
         } catch (Exception e) {
            Client.LOGGER.error("[Script] prelude failed", e);
            return null;
         }
      }

      return prelude;
   }
}
