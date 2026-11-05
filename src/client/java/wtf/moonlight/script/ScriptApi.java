package wtf.moonlight.script;

import java.io.File;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import wtf.moonlight.Client;

/** 往脚本的 Globals 里装全部 API（文档见 scripts/API.md）。 */
final class ScriptApi {
   private ScriptApi() {
   }

   static void install(Script s, Globals g) {
      LuaTable script = new LuaTable();
      script.set("name", s.name);
      script.set("dir", s.dir == null ? LuaValue.NIL : LuaValue.valueOf(s.dir.getAbsolutePath()));
      script.set("on", Lua.proc("on", a -> s.listeners.add(a.checkjstring(1), a.checkfunction(2))));
      script.set("off", Lua.proc("off", a -> s.listeners.remove(a.checkjstring(1), a.arg(2))));
      script.set("module", Lua.fn("module", a -> ScriptRegister.module(s, a)));
      script.set("hud", Lua.fn("hud", a -> ScriptRegister.hud(s, a, null)));
      script.set("command", Lua.proc("command", a -> ScriptRegister.command(s, a)));
      // info{author=, version=, description=}
      script.set("info", Lua.proc("info", a -> {
         LuaValue o = a.checktable(1);
         s.author = Lua.s(o, "author", "");
         s.version = Lua.s(o, "version", "");
         s.info = Lua.s(o, "description", "");
      }));
      script.set("log", Lua.proc("log", a -> Client.LOGGER.info("[Lua:{}] {}", s.name, concat(g, a))));
      script.set("error", Lua.proc("error", a -> s.report("script.error", concat(g, a))));
      // reload() / unload()：在下一次主线程循环里重载 / 卸载自己
      script.set("reload", Lua.proc("reload", a -> Minecraft.getMinecraft().addScheduledTask(() -> s.manager.reload(s.name, true))));
      script.set("unload", Lua.proc("unload", a -> Minecraft.getMinecraft().addScheduledTask(() -> s.manager.unload(s.name, true))));
      script.set("events", Lua.fn("events", a -> Lua.strings(ScriptListeners.EVENTS)));
      g.set("script", script);
      // print 进聊天栏（带脚本名，限频）
      g.set("print", Lua.proc("print", a -> ScriptLog.print(s, concat(g, a))));
      g.set("timer", timer(s));
      g.set("storage", storage(s));
      g.set("draw", ScriptDrawLib.create(s));
      g.set("render", ScriptRenderLib.create(s));
      g.set("color", ScriptColorLib.create());
      g.set("client", ScriptClientLib.create(s));
      g.set("player", ScriptPlayerLib.create());
      g.set("world", ScriptWorldLib.create());
      g.set("inventory", ScriptInventoryLib.create());
      g.set("input", ScriptInputLib.input());
      g.set("packet", ScriptInputLib.packet());
      g.set("modules", ScriptModulesLib.modules());
      LuaTable hud = new LuaTable();
      ScriptModulesLib.installHud(s, hud);
      g.set("hud", hud);
      g.set("util", ScriptUtilLib.create(s));
      g.set("json", ScriptUtilLib.json());
      g.set("http", ScriptHttp.create(s));
      g.set("java", ScriptJavaLib.create(s));
      g.set("mc", Lua.of(Minecraft.getMinecraft()));
      // 给内置模块加模式：Animations → Block Anim、Scaffold → Counter
      LuaTable animations = new LuaTable();
      animations.set("block", Lua.fn("block", a -> ScriptModes.register(s, ScriptModes.blockAnims(), a, "block animation")));
      g.set("animations", animations);
      LuaTable scaffold = new LuaTable();
      scaffold.set("counter", Lua.fn("counter", a -> ScriptModes.register(s, ScriptModes.counters(), a, "counter")));
      g.set("scaffold", scaffold);
      LuaTable chest = new LuaTable();
      chest.set("view", Lua.fn("view", a -> ScriptModes.register(s, ScriptModes.chestViews(), a, "chest view animation")));
      chest.set("click", Lua.fn("click", a -> ScriptModes.register(s, ScriptModes.chestClicks(), a, "chest click effect")));
      g.set("chest", chest);
      g.set("animation", ScriptAnimLib.create());
      // hud.style(target, name, fn)：给内置 HUD（island / arraylist / notifications / keybind / ...）加样式
      hud.set("style", Lua.fn("style", a -> HudStyles.register(s, a)));
      hud.set("styleTargets", Lua.fn("styleTargets", a -> Lua.strings(new java.util.ArrayList<>(HudStyles.targets()))));
      // Raven B4 的 API（client / render / world / modules / keybinds / gl / config / bridge / util，Vec3 / Json / C03 ... 对象）
      RavenLua.install(g);
      // require：先找脚本自己的目录，再找 scripts/lib
      LuaValue pkg = g.get("package");
      StringBuilder path = new StringBuilder();
      if (s.dir != null) {
         path.append(slash(s.dir)).append("/?.lua;");
      }

      path.append(slash(s.manager.libDir)).append("/?.lua;").append(slash(s.manager.libDir)).append("/?/init.lua");
      pkg.set("path", path.toString());
      prelude(g);
   }

   private static String slash(File f) {
      return f.getAbsolutePath().replace('\\', '/');
   }

   static String concat(Globals g, Varargs a) {
      LuaValue tostring = g.get("tostring");
      StringBuilder sb = new StringBuilder();
      for (int i = 1; i <= a.narg(); i++) {
         if (i > 1) {
            sb.append("  ");
         }

         sb.append(tostring.call(a.arg(i)).tojstring());
      }

      return sb.toString();
   }

   private static LuaTable timer(Script s) {
      LuaTable t = new LuaTable();
      // after(ms, fn) / every(ms, fn) -> id；cancel(id)
      t.set("after", Lua.fn("after", a -> LuaValue.valueOf(s.scheduler.add(a.checkfunction(2), (long)Lua.d(a, 1, 0), 0L))));
      t.set("every", Lua.fn("every", a -> LuaValue.valueOf(s.scheduler.add(a.checkfunction(2), (long)Lua.d(a, 1, 50), Math.max(1L, (long)Lua.d(a, 1, 50))))));
      t.set("cancel", Lua.fn("cancel", a -> LuaValue.valueOf(s.scheduler.cancel(Lua.i(a, 1, -1)))));
      t.set("count", Lua.fn("count", a -> LuaValue.valueOf(s.scheduler.size())));
      t.set("now", Lua.fn("now", a -> LuaValue.valueOf((double)System.currentTimeMillis())));
      // stopwatch() -> {elapsed(), reset(), passed(ms)}
      t.set("stopwatch", Lua.fn("stopwatch", a -> {
         long[] start = {System.currentTimeMillis()};
         LuaTable w = new LuaTable();
         w.set("elapsed", Lua.method(w, "elapsed", b -> LuaValue.valueOf((double)(System.currentTimeMillis() - start[0]))));
         w.set("reset", Lua.method(w, "reset", b -> {
            start[0] = System.currentTimeMillis();
            return LuaValue.NONE;
         }));
         w.set("passed", Lua.method(w, "passed", b -> LuaValue.valueOf(System.currentTimeMillis() - start[0] >= Lua.d(b, 1, 0))));
         return w;
      }));
      return t;
   }

   private static LuaTable storage(Script s) {
      if (s.storage == null) {
         s.storage = new ScriptStorage(new File(s.manager.dataDir, s.name + ".json"));
      }

      ScriptStorage st = s.storage;
      LuaTable t = new LuaTable();
      // get(key, default) / set(key, value)：值可以是数字 / 字符串 / 布尔 / 表，自动存盘
      t.set("get", Lua.fn("get", a -> {
         LuaValue v = st.get(a.checkjstring(1));
         return v.isnil() ? a.arg(2) : v;
      }));
      t.set("set", Lua.proc("set", a -> st.set(a.checkjstring(1), a.arg(2))));
      t.set("remove", Lua.proc("remove", a -> st.set(a.checkjstring(1), LuaValue.NIL)));
      t.set("all", Lua.fn("all", a -> st.all()));
      t.set("clear", Lua.proc("clear", a -> st.clear()));
      t.set("save", Lua.proc("save", a -> st.save()));
      return t;
   }

   private static void prelude(Globals g) {
      try (InputStream in = ScriptApi.class.getResourceAsStream("/assets/minecraft/moonlight/scripts/prelude.lua")) {
         if (in == null) {
            Client.LOGGER.warn("[Script] prelude.lua missing from jar");
            return;
         }

         g.load(in, "prelude.lua", "t", g).call();
      } catch (LuaError e) {
         Client.LOGGER.error("[Script] prelude failed: {}", e.getMessage());
      } catch (Exception e) {
         Client.LOGGER.error("[Script] prelude failed", e);
      }
   }
}
