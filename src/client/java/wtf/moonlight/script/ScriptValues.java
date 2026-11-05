package wtf.moonlight.script;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;

/** 设置（Value）与 Lua 的互转，以及脚本模块 / HUD 句柄上的 slider/bool/mode/... 声明方法。 */
public final class ScriptValues {
   private ScriptValues() {
   }

   public static String kind(Value v) {
      if (v instanceof SliderValue) {
         return "slider";
      } else if (v instanceof BoolValue) {
         return "bool";
      } else if (v instanceof ListValue) {
         return "mode";
      } else if (v instanceof StringValue) {
         return "text";
      } else if (v instanceof ColorValue) {
         return "color";
      } else if (v instanceof MultiBoolValue) {
         return "multi";
      } else if (v instanceof RangeValue) {
         return "range";
      } else if (v instanceof wtf.moonlight.module.values.impl.KeyValue) {
         return "key";
      } else {
         return v instanceof wtf.moonlight.module.values.impl.LabelValue ? "label" : v.getClass().getSimpleName();
      }
   }

   /** 值 → Lua：slider 数字、bool、mode 字符串、text 字符串、color ARGB 整数、multi {名字=bool}、range {low, high}。 */
   public static LuaValue get(Value v) {
      if (v instanceof SliderValue s) {
         return LuaValue.valueOf(s.getValue());
      } else if (v instanceof BoolValue b) {
         return LuaValue.valueOf(b.get());
      } else if (v instanceof ListValue l) {
         return LuaValue.valueOf(l.getValue());
      } else if (v instanceof StringValue s) {
         return LuaValue.valueOf(s.getValue());
      } else if (v instanceof ColorValue c) {
         return LuaValue.valueOf(c.getValue().getRGB());
      } else if (v instanceof MultiBoolValue m) {
         LuaTable t = new LuaTable();
         for (BoolValue b : m.getValues()) {
            t.set(b.getName(), LuaValue.valueOf(b.get()));
         }

         return t;
      } else if (v instanceof RangeValue r) {
         LuaTable t = new LuaTable();
         t.set(1, LuaValue.valueOf(r.getLow()));
         t.set(2, LuaValue.valueOf(r.getHigh()));
         t.set("low", LuaValue.valueOf(r.getLow()));
         t.set("high", LuaValue.valueOf(r.getHigh()));
         return t;
      } else if (v instanceof wtf.moonlight.module.values.impl.KeyValue k) {
         return LuaValue.valueOf(k.get());
      } else {
         return v instanceof wtf.moonlight.module.values.impl.LabelValue ? LuaValue.valueOf(v.getName()) : Lua.of(v);
      }
   }

   public static void set(Value v, LuaValue x) {
      if (v instanceof SliderValue s) {
         s.setValue((float)x.checkdouble());
      } else if (v instanceof BoolValue b) {
         b.set(x.toboolean());
      } else if (v instanceof ListValue l) {
         String mode = x.checkjstring();
         for (String m : l.getModes()) {
            if (m.equalsIgnoreCase(mode)) {
               l.setValue(m);
               return;
            }
         }

         throw new LuaError("'" + mode + "' is not a mode of " + v.getName());
      } else if (v instanceof StringValue s) {
         s.setText(x.tojstring());
      } else if (v instanceof ColorValue c) {
         c.setValue(new Color(Lua.color(x, -1), true));
      } else if (v instanceof MultiBoolValue m) {
         if (!x.istable()) {
            throw new LuaError("table expected for " + v.getName());
         }

         // 数组形式 = 选中列表；键值形式 = 逐个设置
         boolean array = !x.get(1).isnil();
         for (BoolValue b : m.getValues()) {
            if (array) {
               boolean on = false;
               for (LuaValue e : Lua.array(x)) {
                  if (e.tojstring().equalsIgnoreCase(b.getName())) {
                     on = true;
                  }
               }

               b.set(on);
            } else if (!x.get(b.getName()).isnil()) {
               b.set(x.get(b.getName()).toboolean());
            }
         }
      } else if (v instanceof RangeValue r) {
         LuaValue lo = x.get("low").isnil() ? x.get(1) : x.get("low");
         LuaValue hi = x.get("high").isnil() ? x.get(2) : x.get("high");
         r.setRange((float)lo.checkdouble(), (float)hi.checkdouble());
      } else if (v instanceof wtf.moonlight.module.values.impl.KeyValue k) {
         k.set(x.isnumber() ? x.toint() : ScriptInputLib.key(x));
      } else {
         throw new LuaError(v.getName() + " cannot be set from scripts");
      }
   }

   /** 选项信息（modules.settings 用）。 */
   public static LuaTable describe(Value v) {
      LuaTable t = new LuaTable();
      t.set("name", v.getName());
      t.set("type", kind(v));
      t.set("value", get(v));
      if (v instanceof SliderValue s) {
         t.set("min", LuaValue.valueOf(s.getMin()));
         t.set("max", LuaValue.valueOf(s.getMax()));
         t.set("step", LuaValue.valueOf(s.getIncrement()));
      } else if (v instanceof RangeValue r) {
         t.set("min", LuaValue.valueOf(r.getMin()));
         t.set("max", LuaValue.valueOf(r.getMax()));
         t.set("step", LuaValue.valueOf(r.getIncrement()));
      } else if (v instanceof ListValue l) {
         t.set("modes", Lua.strings(List.of(l.getModes())));
      } else if (v instanceof MultiBoolValue m) {
         List<String> names = new ArrayList<>();
         for (BoolValue b : m.getValues()) {
            names.add(b.getName());
         }

         t.set("options", Lua.strings(names));
      }

      try {
         t.set("visible", LuaValue.valueOf(v.getVisible() == null || v.canDisplay()));
      } catch (Throwable ignored) {
      }

      return t;
   }

   /**
    * 在句柄上装 slider / bool / mode / text / color / multi / range。
    * 每个方法返回设置句柄：s:get()、s:set(v)、s:visible(fn)、s.name、s.raw。
    */
   static void install(Script script, LuaTable handle, List<Value> sink) {
      Consumer<Value> add = v -> {
         for (Value o : sink) {
            if (o.getName().equalsIgnoreCase(v.getName())) {
               throw new LuaError("setting '" + v.getName() + "' already exists");
            }
         }

         sink.add(v);
      };
      handle.set("slider", Lua.method(handle, "slider", a -> {
         Opts o = new Opts(a);
         float def = o.f(2, "default", 0.0F);
         float min = o.f(3, "min", 0.0F);
         float max = o.f(4, "max", Math.max(1.0F, def));
         float step = o.f(5, "step", 1.0F);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         SliderValue v = new SliderValue(o.name(), def, min, max, step, null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      }));
      handle.set("bool", Lua.method(handle, "bool", a -> {
         Opts o = new Opts(a);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         BoolValue v = new BoolValue(o.name(), o.b(2, "default", false), null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      }));
      handle.set("mode", Lua.method(handle, "mode", a -> {
         Opts o = new Opts(a);
         LuaValue list = o.get(2, "modes");
         List<String> modes = new ArrayList<>();
         for (LuaValue e : Lua.array(list)) {
            modes.add(e.tojstring());
         }

         if (modes.isEmpty()) {
            throw new LuaError("mode '" + o.name() + "' needs at least one option");
         }

         String def = o.s(3, "default", modes.get(0));
         if (!modes.contains(def)) {
            def = modes.get(0);
         }

         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         ListValue v = new ListValue(o.name(), modes.toArray(new String[0]), def, null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      }));
      handle.set("text", Lua.method(handle, "text", a -> {
         Opts o = new Opts(a);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         StringValue v = new StringValue(o.name(), o.s(2, "default", ""), o.b(3, "numbers", false), null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      }));
      handle.set("color", Lua.method(handle, "color", a -> {
         Opts o = new Opts(a);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         ColorValue v = new ColorValue(o.name(), new Color(Lua.color(o.get(2, "default"), -1), true), null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      }));
      handle.set("multi", Lua.method(handle, "multi", a -> {
         Opts o = new Opts(a);
         LuaValue list = o.get(2, "options");
         LuaValue on = o.get(3, "default");
         List<BoolValue> options = new ArrayList<>();
         for (LuaValue e : Lua.array(list)) {
            String n = e.tojstring();
            boolean sel = false;
            for (LuaValue d : Lua.array(on)) {
               sel |= d.tojstring().equals(n);
            }

            options.add(new BoolValue(n, sel));
         }

         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         MultiBoolValue v = new MultiBoolValue(o.name(), options, null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      }));
      handle.set("range", Lua.method(handle, "range", a -> {
         Opts o = new Opts(a);
         float low = o.f(2, "low", 0.0F);
         float high = o.f(3, "high", 1.0F);
         float min = o.f(4, "min", 0.0F);
         float max = o.f(5, "max", Math.max(1.0F, high));
         float step = o.f(6, "step", 1.0F);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         RangeValue v = new RangeValue(o.name(), low, high, min, max, step, null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      }));
      handle.set("setting", Lua.method(handle, "setting", a -> {
         String name = a.checkjstring(1);
         for (Value v : sink) {
            if (v.getName().equalsIgnoreCase(name)) {
               return get(v);
            }
         }

         return LuaValue.NIL;
      }));
   }

   private static LuaTable settingHandle(Script script, Value v, VisibleRef vis) {
      LuaTable h = new LuaTable();
      h.set("name", v.getName());
      h.set("type", kind(v));
      h.set("raw", Lua.of(v));
      h.set("get", Lua.method(h, "get", a -> get(v)));
      h.set("set", Lua.method(h, "set", a -> {
         set(v, a.arg1());
         return LuaValue.NONE;
      }));
      h.set("is", Lua.method(h, "is", a -> LuaValue.valueOf(get(v).tojstring().equalsIgnoreCase(a.checkjstring(1)))));
      h.set("visible", Lua.method(h, "visible", a -> {
         vis.fn = a.arg1().isfunction() ? a.arg1() : null;
         return h;
      }));
      // multi: s:has("Players")
      h.set("has", Lua.method(h, "has", a -> {
         if (v instanceof MultiBoolValue m) {
            String n = a.checkjstring(1);
            for (BoolValue b : m.getValues()) {
               if (b.getName().equalsIgnoreCase(n)) {
                  return LuaValue.valueOf(b.get());
               }
            }
         }

         return LuaValue.FALSE;
      }));
      return h;
   }

   /** 设置的可见条件（Lua 函数）；没有函数时总是可见。 */
   static final class VisibleRef implements Supplier<Boolean> {
      final Script script;
      LuaValue fn;

      VisibleRef(Script script, LuaValue fn) {
         this.script = script;
         this.fn = fn != null && fn.isfunction() ? fn : null;
      }

      @Override
      public Boolean get() {
         LuaValue f = this.fn;
         if (f == null) {
            return true;
         }

         Varargs r = this.script.invoke("setting visibility", f, LuaValue.NONE, Script.FRAME_BUDGET);
         return r == null || r.arg1().toboolean();
      }
   }

   /** 位置参数或单个选项表：m:slider("Speed", 1, 0, 5, 0.1) 等于 m:slider{name="Speed", default=1, min=0, max=5, step=0.1}。 */
   static final class Opts {
      final Varargs a;
      final LuaValue table;

      Opts(Varargs a) {
         this.a = a;
         this.table = a.arg1().istable() ? a.arg1() : null;
      }

      String name() {
         String n = this.table != null ? this.table.get("name").optjstring(null) : this.a.arg1().optjstring(null);
         if (n == null || n.isEmpty()) {
            throw new LuaError("setting name expected");
         }

         return n;
      }

      LuaValue get(int index, String key) {
         return this.table != null ? this.table.get(key) : this.a.arg(index);
      }

      LuaValue opt(String key) {
         return this.table != null ? this.table.get(key) : LuaValue.NIL;
      }

      float f(int index, String key, float def) {
         LuaValue v = this.get(index, key);
         return v.isnumber() ? (float)v.todouble() : def;
      }

      boolean b(int index, String key, boolean def) {
         LuaValue v = this.get(index, key);
         return v.isnil() ? def : v.toboolean();
      }

      String s(int index, String key, String def) {
         LuaValue v = this.get(index, key);
         return v.isnil() ? def : v.tojstring();
      }
   }
}
