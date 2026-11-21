package wtf.moonlight.script;

import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.jse.CoerceJavaToLua;
import org.luaj.vm2.lib.jse.CoerceLuaToJava;

/** LuaJ 胶水：把 Java lambda 包成 Lua 函数、Java/Lua 值互转、颜色解析。 */
public final class Lua {
   private Lua() {
   }

   @FunctionalInterface
   public interface Fn {
      Varargs call(Varargs args);
   }

   @FunctionalInterface
   public interface Fn0 {
      Object call(Varargs args);
   }

   /** 完整的 Lua 函数（自己处理返回 Varargs）。 */
   public static LuaValue fn(String name, Fn body) {
      return new VarArgFunction() {
         {
            this.name = name;
         }

         @Override
         public Varargs invoke(Varargs args) {
            return body.call(args);
         }
      };
   }

   /** 返回单个 Java 值（自动转成 Lua）。 */
   public static LuaValue fn1(String name, Fn0 body) {
      return fn(name, a -> of(body.call(a)));
   }

   /** 无返回值。 */
   public static LuaValue proc(String name, java.util.function.Consumer<Varargs> body) {
      return fn(name, a -> {
         body.accept(a);
         return LuaValue.NONE;
      });
   }

   /**
    * 句柄方法：同时支持 handle:method(...) 和 handle.method(...)。
    * 第一个参数就是 self 时去掉它，body 拿到的参数从 1 开始是用户参数。
    */
   public static LuaValue method(LuaTable self, String name, Fn body) {
      return fn(name, a -> body.call(a.arg1() == self ? a.subargs(2) : a));
   }

   public static LuaValue method1(LuaTable self, String name, Fn0 body) {
      return method(self, name, a -> of(body.call(a)));
   }

   /** Java 对象 → Lua 值。null → nil；LuaValue 原样返回；集合 / Map 转成表。 */
   public static LuaValue of(Object o) {
      if (o == null) {
         return LuaValue.NIL;
      }

      if (o instanceof LuaValue v) {
         return v;
      }

      if (o instanceof Varargs v) {
         return v.arg1();
      }

      if (o instanceof Collection<?> c) {
         return list(c);
      }

      if (o instanceof Map<?, ?> m) {
         LuaTable t = new LuaTable();
         for (Map.Entry<?, ?> e : m.entrySet()) {
            t.set(of(e.getKey()), of(e.getValue()));
         }

         return t;
      }

      if (o instanceof float[] f) {
         LuaTable t = new LuaTable();
         for (int i = 0; i < f.length; i++) {
            t.set(i + 1, LuaValue.valueOf(f[i]));
         }

         return t;
      }

      if (o instanceof double[] d) {
         LuaTable t = new LuaTable();
         for (int i = 0; i < d.length; i++) {
            t.set(i + 1, LuaValue.valueOf(d[i]));
         }

         return t;
      }

      if (o instanceof int[] d) {
         LuaTable t = new LuaTable();
         for (int i = 0; i < d.length; i++) {
            t.set(i + 1, LuaValue.valueOf(d[i]));
         }

         return t;
      }

      return CoerceJavaToLua.coerce(o);
   }

   /** 任意 Iterable / 数组 → Lua 数组表（元素保持 Java 对象）。 */
   public static LuaTable list(Iterable<?> items) {
      LuaTable t = new LuaTable();
      int i = 1;
      for (Object o : items) {
         t.set(i++, CoerceJavaToLua.coerce(o));
      }

      return t;
   }

   public static LuaTable list(Object[] items) {
      LuaTable t = new LuaTable();
      for (int i = 0; i < items.length; i++) {
         t.set(i + 1, CoerceJavaToLua.coerce(items[i]));
      }

      return t;
   }

   public static LuaTable strings(List<String> items) {
      LuaTable t = new LuaTable();
      for (int i = 0; i < items.size(); i++) {
         t.set(i + 1, LuaValue.valueOf(items.get(i)));
      }

      return t;
   }

   /** Lua 值 → Java 对象：userdata 解包，基本类型转成 Java 包装类型，表原样返回。 */
   public static Object java(LuaValue v) {
      if (v.isnil()) {
         return null;
      }

      if (v.isuserdata()) {
         return v.touserdata();
      }

      if (v.isboolean()) {
         return v.toboolean();
      }

      if (v.isint()) {
         return v.toint();
      }

      if (v.isnumber() && v.type() == LuaValue.TNUMBER) {
         return v.todouble();
      }

      if (v.isstring()) {
         return v.tojstring();
      }

      return v;
   }

   public static <T> T java(LuaValue v, Class<T> type) {
      return type.cast(CoerceLuaToJava.coerce(v, type));
   }

   /** 取 userdata 里的 Java 对象，类型不对时报 Lua 错误。 */
   public static <T> T userdata(LuaValue v, Class<T> type, String what) {
      Object o = v.isuserdata() ? v.touserdata() : null;
      if (type.isInstance(o)) {
         return type.cast(o);
      }

      // Raven 的 Entity / ItemStack / 包对象也可以传给 EdMoonlight 的函数
      Object raw = o == null ? null : wtf.moonlight.script.raven.Raven.Access.unwrap(o);
      if (type.isInstance(raw)) {
         return type.cast(raw);
      }

      throw new LuaError(what + " expected, got " + typeName(v));
   }

   public static String typeName(LuaValue v) {
      if (v.isuserdata()) {
         Object o = v.touserdata();
         return o == null ? "userdata" : o.getClass().getSimpleName();
      }

      return v.typename();
   }

   public static float f(Varargs a, int i, float def) {
      return a.arg(i).isnumber() ? (float)a.arg(i).todouble() : def;
   }

   public static double d(Varargs a, int i, double def) {
      return a.arg(i).isnumber() ? a.arg(i).todouble() : def;
   }

   public static int i(Varargs a, int i, int def) {
      return a.arg(i).isnumber() ? (int)a.arg(i).todouble() : def;
   }

   public static boolean b(Varargs a, int i, boolean def) {
      LuaValue v = a.arg(i);
      return v.isnil() ? def : v.toboolean();
   }

   public static String s(Varargs a, int i, String def) {
      LuaValue v = a.arg(i);
      return v.isnil() ? def : v.tojstring();
   }

   /** 表字段的默认值读取。 */
   public static float f(LuaValue t, String k, float def) {
      LuaValue v = t.istable() ? t.get(k) : LuaValue.NIL;
      return v.isnumber() ? (float)v.todouble() : def;
   }

   public static boolean b(LuaValue t, String k, boolean def) {
      LuaValue v = t.istable() ? t.get(k) : LuaValue.NIL;
      return v.isnil() ? def : v.toboolean();
   }

   public static String s(LuaValue t, String k, String def) {
      LuaValue v = t.istable() ? t.get(k) : LuaValue.NIL;
      return v.isnil() ? def : v.tojstring();
   }

   // ---------------------------------------------------------------- 颜色

   /**
    * 颜色：ARGB 整数（0xFFRRGGBB，和 Java 一样，alpha 为 0 就是透明）、
    * "#RGB" / "#RRGGBB"（不透明）/ "#RRGGBBAA"、{r, g, b, a}（0-255，a 默认 255）或 java.awt.Color。
    */
   public static int color(LuaValue v, int def) {
      if (v.isnil()) {
         return def;
      }

      if (v.type() == LuaValue.TNUMBER) {
         return (int)(long)v.todouble();
      }

      if (v.type() == LuaValue.TSTRING) {
         return parseHex(v.tojstring());
      }

      if (v.istable()) {
         LuaValue r = v.get("r").isnil() ? v.get(1) : v.get("r");
         LuaValue g = v.get("g").isnil() ? v.get(2) : v.get("g");
         LuaValue b = v.get("b").isnil() ? v.get(3) : v.get("b");
         LuaValue al = v.get("a").isnil() ? v.get(4) : v.get("a");
         return argb(r.optint(255), g.optint(255), b.optint(255), al.optint(255));
      }

      if (v.isuserdata() && v.touserdata() instanceof java.awt.Color c) {
         return c.getRGB();
      }

      throw new LuaError("color expected, got " + typeName(v));
   }

   public static int color(Varargs a, int i, int def) {
      return color(a.arg(i), def);
   }

   public static java.awt.Color awt(int argb) {
      return new java.awt.Color(argb, true);
   }

   public static int argb(int r, int g, int b, int a) {
      return (clamp255(a) << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
   }

   private static int clamp255(int v) {
      return Math.max(0, Math.min(255, v));
   }

   public static int parseHex(String s) {
      String h = s.trim();
      if (h.startsWith("#")) {
         h = h.substring(1);
      } else if (h.startsWith("0x") || h.startsWith("0X")) {
         h = h.substring(2);
      }

      if (h.length() == 3 || h.length() == 4) {
         StringBuilder sb = new StringBuilder();
         for (char c : h.toCharArray()) {
            sb.append(c).append(c);
         }

         h = sb.toString();
      }

      try {
         if (h.length() == 6) {
            return 0xFF000000 | Integer.parseInt(h, 16);
         }

         if (h.length() == 8) {
            long v = Long.parseLong(h, 16);
            int rgb = (int)(v >>> 8);
            int alpha = (int)(v & 0xFF);
            return alpha << 24 | rgb & 0xFFFFFF;
         }
      } catch (NumberFormatException ignored) {
      }

      throw new LuaError("bad color string '" + s + "' (use #RRGGBB or #RRGGBBAA)");
   }

   /** 迭代任意 Lua 数组表（1..n）。 */
   public static Iterable<LuaValue> array(LuaValue t) {
      return () -> new Iterator<>() {
         int i = 1;

         @Override
         public boolean hasNext() {
            return t.istable() && !t.get(this.i).isnil();
         }

         @Override
         public LuaValue next() {
            return t.get(this.i++);
         }
      };
   }
}
