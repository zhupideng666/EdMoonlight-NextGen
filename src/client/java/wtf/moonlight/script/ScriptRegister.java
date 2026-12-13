package wtf.moonlight.script;

import org.mozilla.javascript.Scriptable;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.ScaledResolution;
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

      throw Js.error("unknown category '" + name + "' (Combat, Movement, Player, Misc, Visual, Display, Scripts ...)");
   }

  /** 选项对象里的 onXxx / draw 函数抄到句柄上（ScriptModule / ScriptHud 分发时按 handle.onXxx 查）。 */
   private static void copyHandlers(Object opts, Scriptable handle) {
      if (!Js.isObj(opts)) {
         return;
      }

      for (Object k : Js.keys(opts)) {
         String key = String.valueOf(k);
         Object fn = Js.get(opts, key);
         if ((key.startsWith("on") || key.equals("draw")) && Js.isFn(fn)) {
            Js.set(handle, key, fn);
         }
      }
   }

  /** script.module({name, category, key, description, enabled}) 或 script.module(name, category, key)。 */
   static Scriptable module(Script script, Args a) {
      Object o = a.isObj(1) ? a.arg1() : null;
      String name = o != null ? Js.s(o, "name", null) : a.str(1);
      if (name == null || name.isEmpty()) {
         throw Js.error("module name expected");
      }

      String cat = o != null ? Js.s(o, "category", null) : a.s(2, null);
      Object keyV = o != null ? Js.get(o, "key") : a.arg(3);
      int key = Js.isNil(keyV) ? 0 : ScriptInputLib.key(keyV);
      String desc = o != null ? Js.s(o, "description", "") : "";
      Scriptable h = Js.obj();
      ScriptModule m = new ScriptModule(script, name, category(cat), key, desc, h);
      m.defaultEnabled = o != null && Js.b(o, "enabled", false);
      if (!Client.INSTANCE.getModuleManager().addModule(m)) {
         throw Js.error("a module named '" + name + "' already exists");
      }

      script.modules.add(m);
      Js.set(h, "name", name);
      Js.set(h, "description", desc);
      Js.set(h, "raw", m);
      Js.def(h, "enabled", b -> m.isEnabled());
      Js.defProc(h, "setEnabled", b -> m.setEnabled(b.b(1, true)));
      Js.defProc(h, "toggle", b -> m.toggle());
      Js.def(h, "on", b -> {
         m.listeners.add(b.str(1), b.fn(2));
         return h;
      });
      Js.defProc(h, "off", b -> m.listeners.remove(b.str(1), b.arg(2)));
      Js.defProc(h, "setTag", b -> m.setTag(b.s(1, "")));
      Js.def(h, "tag", b -> m.getTag());
      Js.def(h, "key", b -> m.getKeyBind());
      Js.def(h, "keyName", b -> m.getKeyBind() <= 0 ? "" : wtf.moonlight.util.input.Keyboard.getKeyName(m.getKeyBind()));
      Js.defProc(h, "setKey", b -> m.setKeyBind(b.nil(1) ? 0 : ScriptInputLib.key(b.arg1())));
      Js.defProc(h, "setHidden", b -> m.setHidden(b.b(1, true)));
  // m.hud({...})：绑定到这个模块的 HUD 元素（模块开着才显示）
      Js.def(h, "hud", b -> hud(script, b, m));
      ScriptValues.install(script, h, m.getValues());
      copyHandlers(o, h);
      return h;
   }

  /** script.hud({name, x, y, width, height, draw(w, h) {...}}) 或 script.hud(name, drawFn)。draw 里的 this 是 HUD 句柄。 */
   static Scriptable hud(Script script, Args a, ScriptModule owner) {
      Object o = a.isObj(1) ? a.arg1() : null;
      String name = o != null ? Js.s(o, "name", owner != null ? owner.getName() : null) : a.s(1, owner != null ? owner.getName() : null);
      if (name == null) {
         throw Js.error("hud name expected");
      }

      for (ScriptHud x : script.huds) {
         if (x.name.equalsIgnoreCase(name)) {
            throw Js.error("hud '" + name + "' already exists in this script");
         }
      }

      Scriptable h = Js.obj();
      ScriptHud hud = new ScriptHud(script, name, h, owner);
      hud.title = o != null ? Js.s(o, "title", name) : name;
      float w0 = o != null ? Js.f(o, "width", 80) : 80;
      float h0 = o != null ? Js.f(o, "height", 20) : 20;
      Js.set(h, "width", (double)w0);
      Js.set(h, "height", (double)h0);
      ScaledResolution sr = ScriptDraw.res();
      hud.x = frac(o != null ? Js.f(o, "x", 4) : 4, sr.getScaledWidth(), w0);
      hud.y = frac(o != null ? Js.f(o, "y", 40) : 40, sr.getScaledHeight(), h0);
      hud.shown = o == null || Js.b(o, "visible", true);
      if (o == null && a.isFn(2)) {
         Js.set(h, "draw", a.arg(2));
      }

      copyHandlers(o, h);
      Js.set(h, "name", name);
      Js.set(h, "raw", hud);
      Js.def(h, "pos", b -> {
         float[] r = hud.bounds();
         if (r == null) {
            return null;
         }

         Scriptable p = Js.obj();
         Js.set(p, "x", (double)r[0]);
         Js.set(p, "y", (double)r[1]);
         return p;
      });
      Js.defProc(h, "setPos", b -> hud.setPixel(b.f(1, 0), b.f(2, 0)));
      Js.defProc(h, "setSize", b -> {
         Js.set(h, "width", (double)b.f(1, 80));
         Js.set(h, "height", (double)b.f(2, 20));
      });
      Js.def(h, "visible", b -> hud.visible());
      Js.defProc(h, "setVisible", b -> hud.setVisible(b.b(1, true)));
      Js.def(h, "scale", b -> (double)hud.scale.getValue());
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

  /** script.command({name, aliases: [], usage, run(args, line), complete(args)}) 或 script.command(name, fn)。 */
   static void command(Script script, Args a) {
      Object o = a.isObj(1) ? a.arg1() : null;
      List<String> names = new ArrayList<>();
      names.add(o != null ? Js.s(o, "name", "") : a.str(1));
      if (names.get(0).isEmpty()) {
         throw Js.error("command name expected");
      }

      if (o != null) {
         for (Object v : Js.list(Js.get(o, "aliases"))) {
            names.add(Js.str(v));
         }
      }

      Object fn = o != null ? Js.get(o, "run") : a.arg(2);
      if (!Js.isFn(fn)) {
         throw Js.error("command '" + names.get(0) + "' needs a run function");
      }

      for (wtf.moonlight.command.Command c : Client.INSTANCE.getCommandManager().cmd) {
         for (String alias : c.getAliases()) {
            if (names.contains(alias.toLowerCase())) {
               throw Js.error("command ." + alias + " already exists");
            }
         }
      }

      String usage = o != null ? Js.s(o, "usage", names.get(0)) : names.get(0);
      ScriptCommand c = new ScriptCommand(script, names.toArray(new String[0]), usage, fn, o != null ? Js.get(o, "complete") : null);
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
