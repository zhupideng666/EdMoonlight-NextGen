package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.ScaledResolution;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import wtf.moonlight.Client;
import wtf.moonlight.command.impl.ModuleCommand;
import wtf.moonlight.module.Categor;

/** script.module / script.hud / script.command：注册客户端模块、HUD 元素、.命令。 */
final class ScriptRegister {
   private ScriptRegister() {
   }

   static Categor category(String name) {
      if (name == null) {
         return Categor.Scripts;
      }

      for (Categor c : Categor.values()) {
         if ((c.name().equalsIgnoreCase(name) || c.getName().equalsIgnoreCase(name)) && c != Categor.Search && c != Categor.Config) {
            return c;
         }
      }

      throw new LuaError("unknown category '" + name + "' (Combat, Movement, Player, Misc, Visual, Display, Scripts ...)");
   }

   /** 选项表里的 onXxx 函数抄到句柄上（ScriptModule / ScriptHud 分发时按 handle.onXxx 查）。 */
   private static void copyHandlers(LuaValue opts, LuaTable handle) {
      if (!opts.istable()) {
         return;
      }

      for (Varargs k = opts.next(LuaValue.NIL); !k.arg1().isnil(); k = opts.next(k.arg1())) {
         String key = k.arg1().tojstring();
         if ((key.startsWith("on") || key.equals("draw")) && k.arg(2).isfunction()) {
            handle.rawset(key, k.arg(2));
         }
      }
   }

   /** script.module{name=, category=, key=, description=, enabled=} 或 script.module(name, category, key)。 */
   static LuaValue module(Script script, Varargs a) {
      LuaValue o = a.arg1().istable() ? a.arg1() : LuaValue.NIL;
      String name = o.istable() ? o.get("name").checkjstring() : a.checkjstring(1);
      String cat = o.istable() ? Lua.s(o, "category", null) : Lua.s(a, 2, null);
      LuaValue keyV = o.istable() ? o.get("key") : a.arg(3);
      int key = keyV.isnil() ? 0 : ScriptInputLib.key(keyV);
      String desc = o.istable() ? Lua.s(o, "description", "") : "";
      LuaTable h = new LuaTable();
      ScriptModule m = new ScriptModule(script, name, category(cat), key, desc, h);
      m.defaultEnabled = o.istable() && Lua.b(o, "enabled", false);
      if (!Client.INSTANCE.getModuleManager().addModule(m)) {
         throw new LuaError("a module named '" + name + "' already exists");
      }

      script.modules.add(m);
      h.set("name", name);
      h.set("raw", Lua.of(m));
      h.set("enabled", Lua.method(h, "enabled", b -> LuaValue.valueOf(m.isEnabled())));
      h.set("setEnabled", Lua.method(h, "setEnabled", b -> {
         m.setEnabled(Lua.b(b, 1, true));
         return LuaValue.NONE;
      }));
      h.set("toggle", Lua.method(h, "toggle", b -> {
         m.toggle();
         return LuaValue.NONE;
      }));
      h.set("on", Lua.method(h, "on", b -> {
         m.listeners.add(b.checkjstring(1), b.checkfunction(2));
         return h;
      }));
      h.set("off", Lua.method(h, "off", b -> {
         m.listeners.remove(b.checkjstring(1), b.arg(2));
         return LuaValue.NONE;
      }));
      h.set("setTag", Lua.method(h, "setTag", b -> {
         m.setTag(b.optjstring(1, ""));
         return LuaValue.NONE;
      }));
      h.set("key", Lua.method(h, "key", b -> LuaValue.valueOf(m.getKeyBind())));
      h.set("setKey", Lua.method(h, "setKey", b -> {
         m.setKeyBind(b.arg1().isnil() ? 0 : ScriptInputLib.key(b.arg1()));
         return LuaValue.NONE;
      }));
      // m:hud{...}：绑定到这个模块的 HUD 元素（模块开着才显示）
      h.set("hud", Lua.method(h, "hud", b -> hud(script, b, m)));
      ScriptValues.install(script, h, m.getValues());
      copyHandlers(o, h);
      return h;
   }

   /** script.hud{name=, x=, y=, width=, height=, draw=function(self, w, h) ... end} 或 script.hud(name, drawFn)。 */
   static LuaValue hud(Script script, Varargs a, ScriptModule owner) {
      LuaValue o = a.arg1().istable() ? a.arg1() : LuaValue.NIL;
      String name = o.istable() ? Lua.s(o, "name", owner != null ? owner.getName() : null) : a.optjstring(1, owner != null ? owner.getName() : null);
      if (name == null) {
         throw new LuaError("hud name expected");
      }

      for (ScriptHud x : script.huds) {
         if (x.name.equalsIgnoreCase(name)) {
            throw new LuaError("hud '" + name + "' already exists in this script");
         }
      }

      LuaTable h = new LuaTable();
      ScriptHud hud = new ScriptHud(script, name, h, owner);
      hud.title = o.istable() ? Lua.s(o, "title", name) : name;
      h.set("width", LuaValue.valueOf(o.istable() ? Lua.f(o, "width", 80) : 80));
      h.set("height", LuaValue.valueOf(o.istable() ? Lua.f(o, "height", 20) : 20));
      ScaledResolution sr = ScriptDraw.res();
      hud.x = frac(o.istable() ? Lua.f(o, "x", 4) : 4, sr.getScaledWidth(), (float)h.get("width").todouble());
      hud.y = frac(o.istable() ? Lua.f(o, "y", 40) : 40, sr.getScaledHeight(), (float)h.get("height").todouble());
      hud.shown = !o.istable() || Lua.b(o, "visible", true);
      if (!o.istable() && a.arg(2).isfunction()) {
         h.rawset("draw", a.arg(2));
      }

      copyHandlers(o, h);
      h.set("name", name);
      h.set("raw", Lua.of(hud));
      h.set("pos", Lua.method(h, "pos", b -> {
         float[] r = hud.bounds();
         return r == null ? LuaValue.NIL : LuaValue.varargsOf(LuaValue.valueOf(r[0]), LuaValue.valueOf(r[1]));
      }));
      h.set("setPos", Lua.method(h, "setPos", b -> {
         hud.setPixel(Lua.f(b, 1, 0), Lua.f(b, 2, 0));
         return LuaValue.NONE;
      }));
      h.set("setSize", Lua.method(h, "setSize", b -> {
         h.set("width", LuaValue.valueOf(Lua.f(b, 1, 80)));
         h.set("height", LuaValue.valueOf(Lua.f(b, 2, 20)));
         return LuaValue.NONE;
      }));
      h.set("visible", Lua.method(h, "visible", b -> LuaValue.valueOf(hud.visible())));
      h.set("setVisible", Lua.method(h, "setVisible", b -> {
         hud.setVisible(Lua.b(b, 1, true));
         return LuaValue.NONE;
      }));
      h.set("scale", Lua.method(h, "scale", b -> LuaValue.valueOf(hud.scale.getValue())));
      ScriptValues.install(script, h, hud.values);
      script.huds.add(hud);
      return h;
   }

   /** 初始位置：0..1 是屏幕比例；大于 1 是像素；负数从右 / 下边算。 */
   private static float frac(float v, float screen, float size) {
      if (v >= 0.0F && v <= 1.0F) {
         return v;
      }

      float px = v < 0.0F ? screen + v - size : v;
      return Math.max(0.0F, Math.min(1.0F, px / Math.max(1.0F, screen)));
   }

   /** script.command{name=, aliases=, usage=, run=fn(args, line), complete=fn(args)} 或 script.command(name, fn)。 */
   static void command(Script script, Varargs a) {
      LuaValue o = a.arg1().istable() ? a.arg1() : LuaValue.NIL;
      List<String> names = new ArrayList<>();
      names.add(o.istable() ? o.get("name").checkjstring() : a.checkjstring(1));
      if (o.istable()) {
         for (LuaValue v : Lua.array(o.get("aliases"))) {
            names.add(v.tojstring());
         }
      }

      LuaValue fn = o.istable() ? o.get("run") : a.arg(2);
      if (!fn.isfunction()) {
         throw new LuaError("command '" + names.get(0) + "' needs a run function");
      }

      for (wtf.moonlight.command.Command c : Client.INSTANCE.getCommandManager().cmd) {
         for (String alias : c.getAliases()) {
            if (names.contains(alias.toLowerCase())) {
               throw new LuaError("command ." + alias + " already exists");
            }
         }
      }

      String usage = o.istable() ? Lua.s(o, "usage", names.get(0)) : names.get(0);
      ScriptCommand c = new ScriptCommand(script, names.toArray(new String[0]), usage, fn, o.istable() ? o.get("complete") : LuaValue.NIL);
      Client.INSTANCE.getCommandManager().cmd.add(c);
      script.commands.add(c);
   }

   /** 加载完成后：给有设置的脚本模块加 .模块名 命令（和内置模块一样）。 */
   static void moduleCommands(Script script) {
      for (ScriptModule m : script.modules) {
         if (!m.getValues().isEmpty()) {
            ModuleCommand c = new ModuleCommand(m, m.getValues());
            Client.INSTANCE.getCommandManager().cmd.add(c);
            script.commands.add(c);
         }
      }
   }
}
