package wtf.moonlight.script;

import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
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

   static Module module(LuaValue v) {
      if (v.isuserdata() && v.touserdata() instanceof Module m) {
         return m;
      }

      String name = v.checkjstring();
      Module m = Client.INSTANCE.getModuleManager().getModule(name);
      if (m == null) {
         for (Module x : Client.INSTANCE.getModuleManager().getModules()) {
            if (x.getName().replace(" ", "").equalsIgnoreCase(name.replace(" ", ""))) {
               return x;
            }
         }

         throw new LuaError("no module '" + name + "'");
      }

      return m;
   }

   static Value value(java.util.List<Value> values, String owner, String name) {
      for (Value v : values) {
         if (v.getName().equalsIgnoreCase(name)) {
            return v;
         }
      }

      throw new LuaError(owner + " has no setting '" + name + "'");
   }

   static LuaTable info(Module m) {
      LuaTable t = new LuaTable();
      t.set("name", m.getName());
      t.set("category", m.getCategory().getName());
      t.set("enabled", LuaValue.valueOf(m.isEnabled()));
      t.set("key", m.getKeyBind());
      t.set("hidden", LuaValue.valueOf(m.isHidden()));
      t.set("script", LuaValue.valueOf(m instanceof ScriptModule));
      return t;
   }

   static LuaTable modules() {
      LuaTable t = new LuaTable();
      t.set("enabled", Lua.fn("enabled", a -> LuaValue.valueOf(module(a.arg1()).isEnabled())));
      t.set("enable", Lua.proc("enable", a -> module(a.arg1()).setEnabled(true)));
      t.set("disable", Lua.proc("disable", a -> module(a.arg1()).setEnabled(false)));
      t.set("toggle", Lua.proc("toggle", a -> module(a.arg1()).toggle()));
      t.set("setEnabled", Lua.proc("setEnabled", a -> module(a.arg1()).setEnabled(Lua.b(a, 2, true))));
      t.set("exists", Lua.fn("exists", a -> {
         try {
            module(a.arg1());
            return LuaValue.TRUE;
         } catch (LuaError e) {
            return LuaValue.FALSE;
         }
      }));
      // list([category]) -> {{name, category, enabled, key, hidden, script}, ...}
      t.set("list", Lua.fn("list", a -> {
         String cat = Lua.s(a, 1, null);
         LuaTable out = new LuaTable();
         int i = 1;
         for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
            if (cat == null || m.getCategory().getName().equalsIgnoreCase(cat) || m.getCategory().name().equalsIgnoreCase(cat)) {
               out.set(i++, info(m));
            }
         }

         return out;
      }));
      t.set("categories", Lua.fn("categories", a -> {
         LuaTable out = new LuaTable();
         int i = 1;
         for (Categor c : Categor.values()) {
            if (c != Categor.Search && c != Categor.Config) {
               out.set(i++, c.getName());
            }
         }

         return out;
      }));
      t.set("info", Lua.fn("info", a -> info(module(a.arg1()))));
      // get("KillAura", "Range") / set("KillAura", "Range", 3.5)
      t.set("get", Lua.fn("get", a -> {
         Module m = module(a.arg1());
         return ScriptValues.get(value(m.getValues(), m.getName(), a.checkjstring(2)));
      }));
      t.set("set", Lua.proc("set", a -> {
         Module m = module(a.arg1());
         ScriptValues.set(value(m.getValues(), m.getName(), a.checkjstring(2)), a.arg(3));
      }));
      t.set("settings", Lua.fn("settings", a -> {
         LuaTable out = new LuaTable();
         int i = 1;
         for (Value v : module(a.arg1()).getValues()) {
            out.set(i++, ScriptValues.describe(v));
         }

         return out;
      }));
      t.set("key", Lua.fn("key", a -> LuaValue.valueOf(module(a.arg1()).getKeyBind())));
      t.set("setKey", Lua.proc("setKey", a -> module(a.arg1()).setKeyBind(a.arg(2).isnil() ? 0 : ScriptInputLib.key(a.arg(2)))));
      t.set("setHidden", Lua.proc("setHidden", a -> module(a.arg1()).setHidden(Lua.b(a, 2, true))));
      t.set("tag", Lua.fn("tag", a -> LuaValue.valueOf(module(a.arg1()).getTag())));
      // raw("KillAura") -> 模块对象本身（内置模块的公有字段 / 方法都能用）
      t.set("raw", Lua.fn("raw", a -> Lua.of(module(a.arg1()))));
      return t;
   }

   private static HudItem item(String id) {
      for (HudItem i : HudManager.get().items()) {
         if (i.id().equalsIgnoreCase(id) || i.title().equalsIgnoreCase(id)) {
            return i;
         }
      }

      throw new LuaError("no hud element '" + id + "' (see hud.list())");
   }

   static LuaTable hudInfo(HudItem i) {
      LuaTable t = new LuaTable();
      t.set("id", i.id());
      t.set("title", i.title());
      t.set("type", i.subtitle());
      t.set("visible", LuaValue.valueOf(i.visible()));
      t.set("custom", LuaValue.valueOf(i.custom()));
      float[] b = i.bounds();
      if (b != null) {
         t.set("x", LuaValue.valueOf(b[0]));
         t.set("y", LuaValue.valueOf(b[1]));
         t.set("width", LuaValue.valueOf(b[2]));
         t.set("height", LuaValue.valueOf(b[3]));
      }

      return t;
   }

   static void installHud(Script script, LuaTable t) {
      t.set("list", Lua.fn("list", a -> {
         LuaTable out = new LuaTable();
         int n = 1;
         for (HudItem i : HudManager.get().items()) {
            out.set(n++, hudInfo(i));
         }

         return out;
      }));
      t.set("info", Lua.fn("info", a -> hudInfo(item(a.checkjstring(1)))));
      t.set("setVisible", Lua.proc("setVisible", a -> item(a.checkjstring(1)).setVisible(Lua.b(a, 2, true))));
      t.set("show", Lua.proc("show", a -> item(a.checkjstring(1)).setVisible(true)));
      t.set("hide", Lua.proc("hide", a -> item(a.checkjstring(1)).setVisible(false)));
      // move(id, x, y)：左上角移到屏幕坐标（缩放后的 GUI 像素）
      t.set("move", Lua.proc("move", a -> item(a.checkjstring(1)).moveTo(Lua.f(a, 2, 0), Lua.f(a, 3, 0))));
      t.set("bounds", Lua.fn("bounds", a -> {
         float[] b = item(a.checkjstring(1)).bounds();
         return b == null ? LuaValue.NIL : LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(b[0]), LuaValue.valueOf(b[1]), LuaValue.valueOf(b[2]), LuaValue.valueOf(b[3])});
      }));
      t.set("get", Lua.fn("get", a -> {
         HudItem i = item(a.checkjstring(1));
         return ScriptValues.get(value(i.settings(), i.title(), a.checkjstring(2)));
      }));
      t.set("set", Lua.proc("set", a -> {
         HudItem i = item(a.checkjstring(1));
         ScriptValues.set(value(i.settings(), i.title(), a.checkjstring(2)), a.arg(3));
      }));
      t.set("settings", Lua.fn("settings", a -> {
         LuaTable out = new LuaTable();
         int n = 1;
         for (Value v : item(a.checkjstring(1)).settings()) {
            out.set(n++, ScriptValues.describe(v));
         }

         return out;
      }));
      // vanilla("hotbar", false) 隐藏原版快捷栏；vanilla("hotbar") 查询；脚本卸载时自动恢复
      t.set("vanilla", Lua.fn("vanilla", a -> {
         String part = a.checkjstring(1);
         if (a.narg() >= 2) {
            ScriptVanillaHud.set(script, part, a.arg(2).toboolean());
            return LuaValue.NONE;
         }

         return LuaValue.valueOf(ScriptVanillaHud.visible(part));
      }));
      t.set("vanillaParts", Lua.fn("vanillaParts", a -> Lua.strings(ScriptVanillaHud.NAMES)));
   }
}
