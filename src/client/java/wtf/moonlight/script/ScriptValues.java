package wtf.moonlight.script;

import org.mozilla.javascript.Scriptable;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;

/** 设置（Value）与 JS 的互转，以及脚本模块 / HUD 句柄上的 slider/bool/mode/... 声明方法。 */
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

  /** 值 → JS：slider 数字、bool、mode 字符串、text 字符串、color ARGB 整数、multi {名字: bool}、range {low, high}。 */
   public static Object get(Value v) {
      if (v instanceof SliderValue s) {
         return (double)s.getValue();
      } else if (v instanceof BoolValue b) {
         return b.get();
      } else if (v instanceof ListValue l) {
         return l.getValue();
      } else if (v instanceof StringValue s) {
         return s.getValue();
      } else if (v instanceof ColorValue c) {
         return c.getValue().getRGB();
      } else if (v instanceof MultiBoolValue m) {
         Scriptable t = Js.obj();
         for (BoolValue b : m.getValues()) {
            Js.set(t, b.getName(), b.get());
         }

         return t;
      } else if (v instanceof RangeValue r) {
         Scriptable t = Js.obj();
         Js.set(t, "low", (double)r.getLow());
         Js.set(t, "high", (double)r.getHigh());
         return t;
      } else if (v instanceof wtf.moonlight.module.values.impl.KeyValue k) {
         return k.get();
      } else {
         return v instanceof wtf.moonlight.module.values.impl.LabelValue ? v.getName() : Js.of(v);
      }
   }

   public static void set(Value v, Object x) {
      if (v instanceof SliderValue s) {
         s.setValue((float)Js.num(x));
      } else if (v instanceof BoolValue b) {
         b.set(Js.truthy(x));
      } else if (v instanceof ListValue l) {
         String mode = Js.str(x);
         for (String m : l.getModes()) {
            if (m.equalsIgnoreCase(mode)) {
               l.setValue(m);
               return;
            }
         }

         throw Js.error("'" + mode + "' is not a mode of " + v.getName());
      } else if (v instanceof StringValue s) {
         s.setText(Js.str(x));
      } else if (v instanceof ColorValue c) {
         c.setValue(new Color(Js.color(x, -1), true));
      } else if (v instanceof MultiBoolValue m) {
         if (!Js.isObj(x)) {
            throw Js.error("object or array expected for " + v.getName());
         }

  // 数组 = 选中列表；对象 = 逐个设置
         boolean array = Js.isArr(x);
         List<Object> selected = array ? Js.list(x) : null;
         for (BoolValue b : m.getValues()) {
            if (array) {
               boolean on = false;
               for (Object e : selected) {
                  if (Js.str(e).equalsIgnoreCase(b.getName())) {
                     on = true;
                  }
               }

               b.set(on);
            } else if (!Js.isNil(Js.get(x, b.getName()))) {
               b.set(Js.truthy(Js.get(x, b.getName())));
            }
         }
      } else if (v instanceof RangeValue r) {
         Object lo = Js.isNil(Js.get(x, "low")) ? Js.get(x, 0) : Js.get(x, "low");
         Object hi = Js.isNil(Js.get(x, "high")) ? Js.get(x, 1) : Js.get(x, "high");
         r.setRange((float)Js.num(lo), (float)Js.num(hi));
      } else if (v instanceof wtf.moonlight.module.values.impl.KeyValue k) {
         k.set(x instanceof Number n ? n.intValue() : ScriptInputLib.key(x));
      } else {
         throw Js.error(v.getName() + " cannot be set from scripts");
      }
   }

  /** 选项信息（modules.settings 用）。 */
   public static Scriptable describe(Value v) {
      Scriptable t = Js.obj();
      Js.set(t, "name", v.getName());
      Js.set(t, "type", kind(v));
      Js.set(t, "value", get(v));
      if (v instanceof SliderValue s) {
         Js.set(t, "min", s.getMin());
         Js.set(t, "max", s.getMax());
         Js.set(t, "step", s.getIncrement());
      } else if (v instanceof RangeValue r) {
         Js.set(t, "min", r.getMin());
         Js.set(t, "max", r.getMax());
         Js.set(t, "step", r.getIncrement());
      } else if (v instanceof ListValue l) {
         Js.set(t, "modes", Js.strings(List.of(l.getModes())));
      } else if (v instanceof MultiBoolValue m) {
         List<String> names = new ArrayList<>();
         for (BoolValue b : m.getValues()) {
            names.add(b.getName());
         }

         Js.set(t, "options", Js.strings(names));
      }

      try {
         Js.set(t, "visible", v.getVisible() == null || v.canDisplay());
      } catch (Throwable ignored) {
      }

      return t;
   }

  /**
  * 在句柄上装 slider / bool / mode / text / color / multi / range。
  * 每个方法返回设置句柄：s.get()、s.set(v)、s.visible(fn)、s.onChange(fn)、s.name、s.raw。
  */
   static void install(Script script, Scriptable handle, List<Value> sink) {
      Consumer<Value> add = v -> {
         for (Value o : sink) {
            if (o.getName().equalsIgnoreCase(v.getName())) {
               throw Js.error("setting '" + v.getName() + "' already exists");
            }
         }

         sink.add(v);
      };
      Js.def(handle, "slider", a -> {
         Opts o = new Opts(a);
         float def = o.f(2, "default", 0.0F);
         float min = o.f(3, "min", 0.0F);
         float max = o.f(4, "max", Math.max(1.0F, def));
         float step = o.f(5, "step", 1.0F);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         SliderValue v = new SliderValue(o.name(), def, min, max, step, null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      });
      Js.def(handle, "bool", a -> {
         Opts o = new Opts(a);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         BoolValue v = new BoolValue(o.name(), o.b(2, "default", false), null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      });
      Js.def(handle, "mode", a -> {
         Opts o = new Opts(a);
         Object list = o.get(2, "modes");
         List<String> modes = new ArrayList<>();
         for (Object e : Js.list(list)) {
            modes.add(Js.str(e));
         }

         if (modes.isEmpty()) {
            throw Js.error("mode '" + o.name() + "' needs at least one option");
         }

         String def = o.s(3, "default", modes.get(0));
         if (!modes.contains(def)) {
            def = modes.get(0);
         }

         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         ListValue v = new ListValue(o.name(), modes.toArray(new String[0]), def, null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      });
      Js.def(handle, "text", a -> {
         Opts o = new Opts(a);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         StringValue v = new StringValue(o.name(), o.s(2, "default", ""), o.b(3, "numbers", false), null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      });
      Js.def(handle, "color", a -> {
         Opts o = new Opts(a);
         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         ColorValue v = new ColorValue(o.name(), new Color(Js.color(o.get(2, "default"), -1), true), null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      });
      Js.def(handle, "multi", a -> {
         Opts o = new Opts(a);
         Object list = o.get(2, "options");
         Object on = o.get(3, "default");
         List<BoolValue> options = new ArrayList<>();
         for (Object e : Js.list(list)) {
            String n = Js.str(e);
            boolean sel = false;
            for (Object d : Js.list(on)) {
               sel |= Js.str(d).equals(n);
            }

            options.add(new BoolValue(n, sel));
         }

         VisibleRef vis = new VisibleRef(script, o.opt("visible"));
         MultiBoolValue v = new MultiBoolValue(o.name(), options, null, vis);
         add.accept(v);
         return settingHandle(script, v, vis);
      });
      Js.def(handle, "range", a -> {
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
      });
      Js.def(handle, "setting", a -> {
         String name = a.str(1);
         for (Value v : sink) {
            if (v.getName().equalsIgnoreCase(name)) {
               return get(v);
            }
         }

         return null;
      });
   }

   private static Scriptable settingHandle(Script script, Value v, VisibleRef vis) {
      Scriptable h = Js.obj();
      Js.set(h, "name", v.getName());
      Js.set(h, "type", kind(v));
      Js.set(h, "raw", v);
      Js.def(h, "get", a -> get(v));
      Js.defProc(h, "set", a -> set(v, a.arg1()));
      Js.def(h, "is", a -> Js.str(get(v)).equalsIgnoreCase(a.str(1)));
      Js.def(h, "visible", a -> {
         vis.fn = a.isFn(1) ? a.arg1() : null;
         return h;
      });
  // 设置变了就调用 fn(新值, 旧值)（ClickGUI、.命令、脚本自己改都算）
      Js.def(h, "onChange", a -> {
         ScriptSettingWatch.watch(script, v, a.fn(1));
         return h;
      });
  // multi: s.has("Players")
      Js.def(h, "has", a -> {
         if (v instanceof MultiBoolValue m) {
            String n = a.str(1);
            for (BoolValue b : m.getValues()) {
               if (b.getName().equalsIgnoreCase(n)) {
                  return b.get();
               }
            }
         }

         return false;
      });
      return h;
   }

  /** 设置的可见条件（JS 函数）；没有函数时总是可见。 */
   static final class VisibleRef implements Supplier<Boolean> {
      final Script script;
      Object fn;

      VisibleRef(Script script, Object fn) {
         this.script = script;
         this.fn = Js.isFn(fn) ? fn : null;
      }

      @Override
      public Boolean get() {
         Object f = this.fn;
         if (f == null) {
            return true;
         }

         Object r = this.script.invoke("setting visibility", f, null, new Object[0], Script.FRAME_BUDGET);
         return r == Script.FAILED || Js.truthy(r);
      }
   }

  /** 位置参数或一个选项对象：m.slider("Speed", 1, 0, 5, 0.1) 等于 m.slider({name: "Speed", default: 1, min: 0, max: 5, step: 0.1})。 */
   static final class Opts {
      final Args a;
      final Scriptable table;

      Opts(Args a) {
         this.a = a;
         this.table = a.isObj(1) && !Js.isArr(a.arg1()) ? (Scriptable)a.arg1() : null;
      }

      String name() {
         Object v = this.table != null ? Js.get(this.table, "name") : this.a.arg1();
         if (Js.isNil(v) || Js.str(v).isEmpty()) {
            throw Js.error("setting name expected");
         }

         return Js.str(v);
      }

      Object get(int index, String key) {
         return this.table != null ? Js.get(this.table, key) : this.a.arg(index);
      }

      Object opt(String key) {
         return this.table != null ? Js.get(this.table, key) : null;
      }

      float f(int index, String key, float def) {
         Object v = this.get(index, key);
         return v instanceof Number n ? n.floatValue() : def;
      }

      boolean b(int index, String key, boolean def) {
         Object v = this.get(index, key);
         return Js.isNil(v) ? def : Js.truthy(v);
      }

      String s(int index, String key, String def) {
         Object v = this.get(index, key);
         return Js.isNil(v) ? def : Js.str(v);
      }
   }
}
