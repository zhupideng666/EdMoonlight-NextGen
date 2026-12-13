package wtf.moonlight.script;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import wtf.moonlight.Client;

/** 往脚本的全局作用域里装全部 API（文档见 scripts/API.md）。 */
final class ScriptApi {
   private ScriptApi() {
   }

   static void install(Script s, ScriptableObject g) {
      Scriptable script = Js.obj();
      Js.set(script, "name", s.name);
      Js.set(script, "dir", s.dir == null ? null : s.dir.getAbsolutePath());
      Js.defProc(script, "on", a -> s.listeners.add(a.str(1), a.arg(2)));
      Js.defProc(script, "off", a -> s.listeners.remove(a.str(1), a.arg(2)));
      Js.def(script, "module", a -> ScriptRegister.module(s, a));
      Js.def(script, "hud", a -> ScriptRegister.hud(s, a, null));
      Js.defProc(script, "command", a -> ScriptRegister.command(s, a));
  // info({author, version, description})
      Js.defProc(script, "info", a -> {
         Object o = a.obj(1);
         s.author = Js.s(o, "author", "");
         s.version = Js.s(o, "version", "");
         s.info = Js.s(o, "description", "");
      });
      Js.defProc(script, "log", a -> Client.LOGGER.info("[JS:{}] {}", s.name, concat(a)));
      Js.defProc(script, "error", a -> s.report("script.error", concat(a)));
  // reload() / unload()：在下一次主线程循环里重载 / 卸载自己
      Js.defProc(script, "reload", a -> Minecraft.getInstance().execute(() -> s.manager.reload(s.name, true)));
      Js.defProc(script, "unload", a -> Minecraft.getInstance().execute(() -> s.manager.unload(s.name, true)));
      Js.def(script, "events", a -> Js.strings(ScriptListeners.EVENTS));
      g.put("script", g, script);
  // print 进聊天栏（带脚本名，限频）；format 是 Java 的 String.format（%d 接受 JS 数字）
      g.put("print", g, Js.proc("print", a -> ScriptLog.print(s, concat(a))));
      g.put("format", g, Js.fn("format", a -> format(a)));
      g.put("timer", g, timer(s));
      g.put("storage", g, storage(s));
      g.put("draw", g, ScriptDrawLib.create(s));
      g.put("render", g, ScriptRenderLib.create(s));
      g.put("color", g, ScriptColorLib.create());
      g.put("client", g, ScriptClientLib.create(s));
      g.put("player", g, ScriptPlayerLib.create());
      g.put("world", g, ScriptWorldLib.create());
      g.put("inventory", g, ScriptInventoryLib.create());
      g.put("invmanager", g, ScriptLoadoutLib.create(s));
      g.put("input", g, ScriptInputLib.input());
      g.put("packet", g, ScriptInputLib.packet());
      g.put("modules", g, ScriptModulesLib.modules());
      Scriptable hud = Js.obj();
      ScriptModulesLib.installHud(s, hud);
      g.put("hud", g, hud);
      g.put("util", g, ScriptUtilLib.create(s));
      g.put("json", g, ScriptUtilLib.json());
      g.put("http", g, ScriptHttp.create(s));
      g.put("Java", g, ScriptJavaLib.create(s));
      g.put("mc", g, Js.of(Minecraft.getInstance()));
  // 新接口：战斗 / 转头、界面、脚本间通信、1.9+ 实体和包
      g.put("combat", g, ScriptCombatLib.create(s));
      g.put("gui", g, ScriptScreens.create(s));
      g.put("ipc", g, ScriptIpc.create(s));
      g.put("entity", g, ScriptModernLib.entityLib());
      g.put("packets", g, ScriptModernLib.packetsLib());
  // modules.onToggle(name|"*", fn(name, enabled, module)) / modules.onSetting(module, setting, fn(value, old))
      Scriptable modules = (Scriptable)g.get("modules", g);
      Js.def(modules, "onToggle", a -> {
         String want = a.str(1);
         Function fn = a.fn(2);
         Function wrapper = Js.fn("onToggle", b -> {
            String name = b.str(1);
            if (want.equals("*") || want.equalsIgnoreCase(name) || want.replace(" ", "").equalsIgnoreCase(name.replace(" ", ""))) {
               return Js.call(fn, s.scope, null, new Object[]{b.arg(1), b.arg(2), b.arg(3)});
            }

            return null;
         });
         s.listeners.add("moduleToggle", wrapper);
         return Js.proc("off", b -> s.listeners.remove("moduleToggle", wrapper));
      });
      Js.defProc(modules, "onSetting", a -> {
         wtf.moonlight.module.values.Value v = BriskSupport.value(a.str(1), a.str(2));
         if (v == null) {
            throw Js.error("no setting '" + a.str(2) + "' in module '" + a.str(1) + "'");
         }

         ScriptSettingWatch.watch(s, v, a.fn(3));
      });
  // 给内置模块加模式：Animations → Block Anim、Scaffold → Counter、ChestStealer → View Animation / Click Effect
      Scriptable animations = Js.obj();
      Js.def(animations, "block", a -> ScriptModes.register(s, ScriptModes.blockAnims(), a, "block animation"));
      g.put("animations", g, animations);
      Scriptable scaffold = Js.obj();
      Js.def(scaffold, "counter", a -> ScriptModes.register(s, ScriptModes.counters(), a, "counter"));
      g.put("scaffold", g, scaffold);
      Scriptable chest = Js.obj();
      Js.def(chest, "view", a -> ScriptModes.register(s, ScriptModes.chestViews(), a, "chest view animation"));
      Js.def(chest, "click", a -> ScriptModes.register(s, ScriptModes.chestClicks(), a, "chest click effect"));
      g.put("chest", g, chest);
      g.put("animation", g, ScriptAnimLib.create());
  // hud.style(target, name, fn)：给内置 HUD（island / arraylist / notifications / keybind / ...）加样式
      Js.def(hud, "style", a -> HudStyles.register(s, a));
      Js.def(hud, "styleTargets", a -> Js.strings(new ArrayList<>(HudStyles.targets())));
  // Brisk 的 API（client / render / world / modules / keybinds / gl / config / bridge / util，Vec3 / Json / C03 ... 对象）
      BriskJs.install(g);
  // require(name)：CommonJS 模块，先找脚本自己的目录，再找 scripts/lib
      g.put("require", g, Js.fn("require", a -> require(s, a.str(1))));
   }

   static String concat(Args a) {
      StringBuilder sb = new StringBuilder();
      for (int i = 1; i <= a.n(); i++) {
         if (i > 1) {
            sb.append("  ");
         }

         sb.append(Js.str(a.arg(i)));
      }

      return sb.toString();
   }

  /** Java 的 String.format：JS 的数字按格式符转成 long / double（%d 不会因为 1.0 报错）。 */
   static String format(Args a) {
      String fmt = a.str(1);
      Object[] in = a.sub(2).raw();
      Object[] out = new Object[in.length];
      java.util.regex.Matcher m = java.util.regex.Pattern.compile("%(\\d+\\$)?[-#+ 0,(<]*\\d*(\\.\\d+)?([a-zA-Z%])").matcher(fmt);
      int idx = 0;
      char[] conv = new char[in.length];
      while (m.find()) {
         char c = m.group(3).charAt(0);
         if (c == '%' || c == 'n') {
            continue;
         }

         int at = m.group(1) != null ? Integer.parseInt(m.group(1).substring(0, m.group(1).length() - 1)) - 1 : idx++;
         if (at >= 0 && at < conv.length) {
            conv[at] = c;
         }
      }

      for (int i = 0; i < in.length; i++) {
         Object v = Js.java(in[i]);
         char c = Character.toLowerCase(conv[i]);
         if (v instanceof Number n) {
            v = c == 'd' || c == 'x' || c == 'o' || c == 'c' ? (Object)n.longValue() : c == 'f' || c == 'e' || c == 'g' || c == 'a' ? (Object)n.doubleValue() : v;
         }

         out[i] = v;
      }

      try {
         return String.format(fmt, out);
      } catch (java.util.IllegalFormatException e) {
         throw Js.error("format: " + e.getMessage());
      }
   }

   private static Scriptable timer(Script s) {
      Scriptable t = Js.obj();
  // after(ms, fn) / every(ms, fn) -> id；cancel(id)
      Js.def(t, "after", a -> s.scheduler.add(a.fn(2), a.l(1, 0), 0L));
      Js.def(t, "every", a -> s.scheduler.add(a.fn(2), a.l(1, 50), Math.max(1L, a.l(1, 50))));
      Js.def(t, "cancel", a -> s.scheduler.cancel(a.i(1, -1)));
      Js.def(t, "count", a -> s.scheduler.size());
      Js.def(t, "now", a -> (double)System.currentTimeMillis());
  // stopwatch() -> {elapsed(), reset(), passed(ms)}
      Js.def(t, "stopwatch", a -> {
         long[] start = {System.currentTimeMillis()};
         Scriptable w = Js.obj();
         Js.def(w, "elapsed", b -> (double)(System.currentTimeMillis() - start[0]));
         Js.defProc(w, "reset", b -> start[0] = System.currentTimeMillis());
         Js.def(w, "passed", b -> System.currentTimeMillis() - start[0] >= b.d(1, 0));
         return w;
      });
      return t;
   }

   private static Scriptable storage(Script s) {
      if (s.storage == null) {
         s.storage = new ScriptStorage(new File(s.manager.dataDir, s.name + ".json"));
      }

      ScriptStorage st = s.storage;
      Scriptable t = Js.obj();
  // get(key, default) / set(key, value)：值可以是数字 / 字符串 / 布尔 / 数组 / 对象，自动存盘
      Js.def(t, "get", a -> {
         Object v = st.get(a.str(1));
         return Js.isNil(v) ? a.arg(2) : v;
      });
      Js.defProc(t, "set", a -> st.set(a.str(1), a.arg(2)));
      Js.defProc(t, "remove", a -> st.set(a.str(1), null));
      Js.def(t, "all", a -> st.all());
      Js.defProc(t, "clear", a -> st.clear());
      Js.defProc(t, "save", a -> st.save());
      return t;
   }

  // ---------------------------------------------------------------- require

   private static final Map<Scriptable, Map<String, Object>> MODULES = new ConcurrentHashMap<>();

   private static File resolve(Script s, String name) {
      String n = name.endsWith(".js") ? name : name + ".js";
      List<File> roots = new ArrayList<>();
      if (s.dir != null) {
         roots.add(s.dir);
      }

      roots.add(s.manager.libDir);
      for (File root : roots) {
  // 模块名不能用 .. / 绝对路径跳出脚本目录和 scripts/lib
         File f = ScriptSandbox.resolve(root, n).toFile();
         if (f.isFile()) {
            return f;
         }

         File index = ScriptSandbox.resolve(root, name + "/index.js").toFile();
         if (index.isFile()) {
            return index;
         }
      }

      throw Js.error("require: no module '" + name + "' (looked in the script folder and scripts/lib)");
   }

  /** CommonJS：模块代码包在 function (module, exports, require) 里执行一次，返回 module.exports（每个脚本自己缓存）。 */
   private static Object require(Script s, String name) {
      File f = resolve(s, name);
      String key = f.getAbsolutePath();
  // 按作用域缓存：重载后是新的作用域，模块重新执行
      Map<String, Object> cache = MODULES.computeIfAbsent(s.scope, k -> new ConcurrentHashMap<>());

      Object hit = cache.get(key);
      if (hit != null) {
         return hit;
      }

      String src;
      try {
         src = Script.preprocess(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
      } catch (java.io.IOException e) {
         throw Js.error("require: cannot read " + f + ": " + e.getMessage());
      }

      Scriptable module = Js.obj();
      Scriptable exports = Js.obj();
      Js.set(module, "exports", exports);
      Js.set(module, "id", name);
      Js.set(module, "filename", f.getAbsolutePath());
  // 先放进缓存（循环 require 拿到未完成的 exports，和 Node 一样）
      cache.put(key, exports);
      Context cx = Context.getCurrentContext();
      Function wrapper = cx.compileFunction(s.scope, "function (module, exports, require, __filename) {\n" + src + "\n}", f.getName(), 0, null);
      wrapper.call(cx, s.scope, s.scope, new Object[]{module, exports, ScriptableObject.getProperty(s.scope, "require"), f.getAbsolutePath()});
      Object out = ScriptableObject.getProperty(module, "exports");
      cache.put(key, out);
      return out;
   }

  /** 脚本卸载时清掉它的 require 缓存。 */
   static void release(Script s) {
      if (s.scope != null) {
         MODULES.remove(s.scope);
      }
   }
}
