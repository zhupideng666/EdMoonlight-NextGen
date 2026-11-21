package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.Client;
import wtf.moonlight.gui.hud.HudItem;
import wtf.moonlight.gui.hud.HudManager;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

/** modules.*（开关 / 读写任意模块的设置，内置模块也行）和 hud.*（HUD 编辑器里的元素、原版 HUD 各部分）。 */
final class ScriptModulesLib {
   private ScriptModulesLib() {
   }

   static Module module(Object v) {
      if (Js.isJava(v) && Js.java(v) instanceof Module m) {
         return m;
      }

      String name = Js.str(v);
      Module m = Client.INSTANCE.getModuleManager().getModule(name);
      if (m == null) {
         for (Module x : Client.INSTANCE.getModuleManager().getModules()) {
            if (x.getName().replace(" ", "").equalsIgnoreCase(name.replace(" ", ""))) {
               return x;
            }
         }

         throw Js.error("no module '" + name + "'");
      }

      return m;
   }

   static Value value(java.util.List<Value> values, String owner, String name) {
      for (Value v : values) {
         if (v.getName().equalsIgnoreCase(name)) {
            return v;
         }
      }

      throw Js.error(owner + " has no setting '" + name + "'");
   }

   static Scriptable info(Module m) {
      Scriptable t = Js.obj();
      Js.set(t, "name", m.getName());
      Js.set(t, "category", m.getCategory().getName());
      Js.set(t, "enabled", m.isEnabled());
      Js.set(t, "key", m.getKeyBind());
      Js.set(t, "hidden", m.isHidden());
      Js.set(t, "script", m instanceof ScriptModule);
      return t;
   }

   static Scriptable modules() {
      Scriptable t = Js.obj();
      Js.def(t, "enabled", a -> module(a.arg1()).isEnabled());
      Js.defProc(t, "enable", a -> module(a.arg1()).setEnabled(true));
      Js.defProc(t, "disable", a -> module(a.arg1()).setEnabled(false));
      Js.defProc(t, "toggle", a -> module(a.arg1()).toggle());
      Js.defProc(t, "setEnabled", a -> module(a.arg1()).setEnabled(a.b(2, true)));
      Js.def(t, "exists", a -> {
         try {
            module(a.arg1());
            return true;
         } catch (RhinoException e) {
            return false;
         }
      });
      // list([category]) -> {{name, category, enabled, key, hidden, script}, ...}
      Js.def(t, "list", a -> {
         String cat = a.s(1, null);
         List<Object> out = new ArrayList<>();
         for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
            if (cat == null || m.getCategory().getName().equalsIgnoreCase(cat) || m.getCategory().name().equalsIgnoreCase(cat)) {
               out.add(info(m));
            }
         }

         return Js.arr(out);
      });
      Js.def(t, "categories", a -> {
         List<String> out = new ArrayList<>();
         for (Categor c : Categor.values()) {
            if (c != Categor.Search && c != Categor.Config) {
               out.add(c.getName());
            }
         }

         return Js.arr(out);
      });
      Js.def(t, "info", a -> info(module(a.arg1())));
      // get("KillAura", "Range") / set("KillAura", "Range", 3.5)
      Js.def(t, "get", a -> {
         Module m = module(a.arg1());
         return ScriptValues.get(value(m.getValues(), m.getName(), a.str(2)));
      });
      Js.defProc(t, "set", a -> {
         Module m = module(a.arg1());
         ScriptValues.set(value(m.getValues(), m.getName(), a.str(2)), a.arg(3));
      });
      Js.def(t, "settings", a -> {
         List<Object> out = new ArrayList<>();
         for (Value v : module(a.arg1()).getValues()) {
            out.add(ScriptValues.describe(v));
         }

         return Js.arr(out);
      });
      Js.def(t, "key", a -> module(a.arg1()).getKeyBind());
      Js.defProc(t, "setKey", a -> module(a.arg1()).setKeyBind(a.nil(2) ? 0 : ScriptInputLib.key(a.arg(2))));
      Js.defProc(t, "setHidden", a -> module(a.arg1()).setHidden(a.b(2, true)));
      Js.def(t, "tag", a -> module(a.arg1()).getTag());
      // raw("KillAura") -> 模块对象本身（内置模块的公有字段 / 方法都能用）
      Js.def(t, "raw", a -> module(a.arg1()));
      return t;
   }

   private static HudItem item(String id) {
      for (HudItem i : HudManager.get().items()) {
         if (i.id().equalsIgnoreCase(id) || i.title().equalsIgnoreCase(id)) {
            return i;
         }
      }

      throw Js.error("no hud element '" + id + "' (see hud.list())");
   }

   static Scriptable hudInfo(HudItem i) {
      Scriptable t = Js.obj();
      Js.set(t, "id", i.id());
      Js.set(t, "title", i.title());
      Js.set(t, "type", i.subtitle());
      Js.set(t, "visible", i.visible());
      Js.set(t, "custom", i.custom());
      float[] b = i.bounds();
      if (b != null) {
         Js.set(t, "x", b[0]);
         Js.set(t, "y", b[1]);
         Js.set(t, "width", b[2]);
         Js.set(t, "height", b[3]);
      }

      return t;
   }

   static void installHud(Script script, Scriptable t) {
      Js.def(t, "list", a -> {
         List<Object> out = new ArrayList<>();
         for (HudItem i : HudManager.get().items()) {
            out.add(hudInfo(i));
         }

         return Js.arr(out);
      });
      Js.def(t, "info", a -> hudInfo(item(a.str(1))));
      Js.defProc(t, "setVisible", a -> item(a.str(1)).setVisible(a.b(2, true)));
      Js.defProc(t, "show", a -> item(a.str(1)).setVisible(true));
      Js.defProc(t, "hide", a -> item(a.str(1)).setVisible(false));
      // move(id, x, y)：左上角移到屏幕坐标（缩放后的 GUI 像素）
      Js.defProc(t, "move", a -> item(a.str(1)).moveTo(a.f(2, 0), a.f(3, 0)));
      Js.def(t, "bounds", a -> {
         float[] b = item(a.str(1)).bounds();
         if (b == null) {
            return null;
         }

         Scriptable out = Js.obj();
         Js.set(out, "x", b[0]);
         Js.set(out, "y", b[1]);
         Js.set(out, "width", b[2]);
         Js.set(out, "height", b[3]);
         return out;
      });
      Js.def(t, "get", a -> {
         HudItem i = item(a.str(1));
         return ScriptValues.get(value(i.settings(), i.title(), a.str(2)));
      });
      Js.defProc(t, "set", a -> {
         HudItem i = item(a.str(1));
         ScriptValues.set(value(i.settings(), i.title(), a.str(2)), a.arg(3));
      });
      Js.def(t, "settings", a -> {
         List<Object> out = new ArrayList<>();
         for (Value v : item(a.str(1)).settings()) {
            out.add(ScriptValues.describe(v));
         }

         return Js.arr(out);
      });
      // vanilla("hotbar", false) 隐藏原版快捷栏；vanilla("hotbar") 查询；脚本卸载时自动恢复
      Js.def(t, "vanilla", a -> {
         String part = a.str(1);
         if (a.n() >= 2) {
            ScriptVanillaHud.set(script, part, Js.truthy(a.arg(2)));
            return null;
         }

         return ScriptVanillaHud.visible(part);
      });
      Js.def(t, "vanillaParts", a -> Js.strings(ScriptVanillaHud.NAMES));
   }
}
