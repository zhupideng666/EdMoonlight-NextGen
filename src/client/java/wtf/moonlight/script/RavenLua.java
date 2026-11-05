package wtf.moonlight.script;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaUserdata;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.jse.CoerceJavaToLua;
import wtf.moonlight.script.raven.Raven;

/**
 * Raven B4 的 Java API（wtf.moonlight.script.raven.Raven 的嵌套类）→ Lua：
 * 小写类（client、render、world ...）是函数库，大写类（Vec3、Entity、C03 ...）是对象；
 * 返回的 List / 数组 / Map 转成 Lua 表，Lua 函数可以传给要 Runnable 等接口的参数。
 */
final class RavenLua {
   private static final Map<Class<?>, Map<String, List<Executable>>> METHODS = new ConcurrentHashMap<>();
   private static final Map<Class<?>, Map<String, Field>> FIELDS = new ConcurrentHashMap<>();

   private RavenLua() {
   }

   static boolean isRavenType(Class<?> c) {
      for (Class<?> k = c; k != null; k = k.getEnclosingClass()) {
         if (k == Raven.class) {
            return true;
         }
      }

      return false;
   }

   /** Raven 对象（Vec3、Entity、ItemStack、C03 ...）的 Lua 包装：字段直接读写，方法用 : 或 . 调用都行。 */
   static final class Obj extends LuaUserdata {
      Obj(Object o) {
         super(o);
      }

      @Override
      public LuaValue get(LuaValue key) {
         if (!key.isstring()) {
            return NIL;
         }

         String name = key.tojstring();
         Object o = this.m_instance;
         Field f = fields(o.getClass()).get(name);
         if (f != null) {
            try {
               return toLua(f.get(o));
            } catch (IllegalAccessException e) {
               throw new LuaError(e.toString());
            }
         }

         List<Executable> ms = methods(o.getClass(), false).get(name);
         if (ms != null) {
            Obj self = this;
            return Lua.fn(name, a -> RavenLua.call(ms, o, a.arg1() == self ? a.subargs(2) : a, name));
         }

         return NIL;
      }

      @Override
      public void set(LuaValue key, LuaValue value) {
         Object o = this.m_instance;
         Field f = fields(o.getClass()).get(key.tojstring());
         if (f == null || Modifier.isFinal(f.getModifiers())) {
            throw new LuaError(o.getClass().getSimpleName() + " has no writable field '" + key.tojstring() + "'");
         }

         try {
            f.set(o, toJava(value, f.getType()));
         } catch (IllegalAccessException e) {
            throw new LuaError(e.toString());
         }
      }

      @Override
      public String tojstring() {
         return String.valueOf(this.m_instance);
      }

      @Override
      public LuaValue tostring() {
         return valueOf(this.tojstring());
      }
   }

   static Map<String, Field> fields(Class<?> c) {
      return FIELDS.computeIfAbsent(c, k -> {
         Map<String, Field> m = new HashMap<>();
         for (Field f : k.getFields()) {
            if (!Modifier.isStatic(f.getModifiers())) {
               m.put(f.getName(), f);
            }
         }

         return m;
      });
   }

   /** 公有方法按名字分组；statics=true 只要静态方法，false 只要实例方法。 */
   static Map<String, List<Executable>> methods(Class<?> c, boolean statics) {
      Map<Class<?>, Map<String, List<Executable>>> cache = METHODS;
      Class<?> key = statics ? Array.newInstance(c, 0).getClass() : c;
      return cache.computeIfAbsent(key, k -> {
         Map<String, List<Executable>> m = new LinkedHashMap<>();
         for (Method x : c.getMethods()) {
            if (Modifier.isStatic(x.getModifiers()) == statics && x.getDeclaringClass() != Object.class && !x.getName().contains("$")
               && !x.getName().startsWith("protected_") && !x.getName().startsWith("lambda")) {
               x.setAccessible(true);
               m.computeIfAbsent(x.getName(), n -> new ArrayList<>()).add(x);
            }
         }

         return m;
      });
   }

   // ---------------------------------------------------------------- Java → Lua

   static LuaValue toLua(Object o) {
      if (o == null) {
         return LuaValue.NIL;
      }

      if (o instanceof LuaValue v) {
         return v;
      }

      if (o instanceof Boolean b) {
         return LuaValue.valueOf(b);
      }

      if (o instanceof Integer || o instanceof Short || o instanceof Byte) {
         return LuaValue.valueOf(((Number)o).intValue());
      }

      if (o instanceof Number n) {
         return LuaValue.valueOf(n.doubleValue());
      }

      if (o instanceof Character c) {
         return LuaValue.valueOf(String.valueOf(c));
      }

      if (o instanceof String s) {
         return LuaValue.valueOf(s);
      }

      if (o instanceof Enum<?> e) {
         return LuaValue.valueOf(e.name());
      }

      if (o.getClass().isArray()) {
         LuaTable t = new LuaTable();
         int n = Array.getLength(o);
         for (int i = 0; i < n; i++) {
            t.set(i + 1, toLua(Array.get(o, i)));
         }

         return t;
      }

      if (o instanceof Collection<?> c) {
         LuaTable t = new LuaTable();
         int i = 1;
         for (Object x : c) {
            t.set(i++, toLua(x));
         }

         return t;
      }

      if (o instanceof Map<?, ?> m) {
         LuaTable t = new LuaTable();
         for (Map.Entry<?, ?> e : m.entrySet()) {
            t.set(toLua(e.getKey()), toLua(e.getValue()));
         }

         return t;
      }

      if (isRavenType(o.getClass())) {
         return new Obj(o);
      }

      return CoerceJavaToLua.coerce(o);
   }

   // ---------------------------------------------------------------- Lua → Java

   private static final int NO = 1000;

   private static Class<?> box(Class<?> t) {
      if (!t.isPrimitive()) {
         return t;
      }

      return t == int.class ? Integer.class : t == double.class ? Double.class : t == float.class ? Float.class : t == long.class ? Long.class
         : t == boolean.class ? Boolean.class : t == short.class ? Short.class : t == byte.class ? Byte.class : t == char.class ? Character.class : Void.class;
   }

   private static boolean numeric(Class<?> t) {
      return Number.class.isAssignableFrom(t) && t != Number.class || t == Number.class;
   }

   /** Raven 包装 ↔ 原版对象（Entity / ItemStack / Vec3 / 包）的自动转换。 */
   private static Object adapt(Object o, Class<?> t) {
      if (o == null || t.isInstance(o)) {
         return o;
      }

      Object raw = Raven.Access.unwrap(o);
      if (raw != o && t.isInstance(raw)) {
         return raw;
      }

      Object wrapped = Raven.Access.wrap(o);
      return wrapped != o && t.isInstance(wrapped) ? wrapped : null;
   }

   /** 转换代价，越小越好；NO = 不能转换。 */
   static int score(LuaValue v, Class<?> t) {
      Class<?> b = box(t);
      switch (v.type()) {
         case LuaValue.TNIL:
            return t.isPrimitive() ? NO : 5;
         case LuaValue.TBOOLEAN:
            return b == Boolean.class ? 0 : b == Object.class ? 8 : NO;
         case LuaValue.TNUMBER:
            if (b == Integer.class || b == Long.class || b == Short.class || b == Byte.class) {
               return v.isint() || v.islong() ? 0 : 3;
            }

            return b == Double.class || b == Float.class ? 1 : b == Number.class ? 2 : b == Object.class ? 8 : b == String.class ? 9 : NO;
         case LuaValue.TSTRING:
            return b == String.class ? 0 : b == Character.class && v.tojstring().length() == 1 ? 1 : b == Object.class || b == CharSequence.class ? 8 : NO;
         case LuaValue.TFUNCTION:
            return t.isInterface() ? 2 : NO;
         case LuaValue.TTABLE:
            if (t.isArray() || List.class.isAssignableFrom(t) || Collection.class.isAssignableFrom(t)) {
               return 3;
            }

            if (Map.class.isAssignableFrom(t)) {
               return 4;
            }

            if (t == Raven.Vec3.class && (!v.get("x").isnil() || !v.get(1).isnil())) {
               return 4;
            }

            return t == Object.class ? 9 : NO;
         case LuaValue.TUSERDATA: {
            Object o = v.touserdata();
            if (t.isInstance(o)) {
               return 0;
            }

            return adapt(o, t) != null ? 1 : t == Object.class ? 8 : NO;
         }
         default:
            return NO;
      }
   }

   static Object toJava(LuaValue v, Class<?> t) {
      Class<?> b = box(t);
      switch (v.type()) {
         case LuaValue.TNIL:
            return null;
         case LuaValue.TBOOLEAN:
            return v.toboolean();
         case LuaValue.TNUMBER:
            if (b == Integer.class) {
               return (int)(long)v.todouble();
            } else if (b == Long.class) {
               return (long)v.todouble();
            } else if (b == Float.class) {
               return (float)v.todouble();
            } else if (b == Short.class) {
               return (short)v.todouble();
            } else if (b == Byte.class) {
               return (byte)v.todouble();
            } else if (b == String.class) {
               return v.tojstring();
            }

            return v.isint() && b == Object.class ? (Object)v.toint() : (Object)v.todouble();
         case LuaValue.TSTRING:
            return b == Character.class ? v.tojstring().charAt(0) : v.tojstring();
         case LuaValue.TFUNCTION:
            return proxy(v, t);
         case LuaValue.TTABLE:
            return table(v, t);
         case LuaValue.TUSERDATA: {
            Object o = v.touserdata();
            return t.isInstance(o) ? o : adapt(o, t) != null ? adapt(o, t) : o;
         }
         default:
            return null;
      }
   }

   private static Object table(LuaValue v, Class<?> t) {
      if (t.isArray()) {
         Class<?> ct = t.getComponentType();
         int n = v.length();
         Object arr = Array.newInstance(ct, n);
         for (int i = 0; i < n; i++) {
            Array.set(arr, i, toJava(v.get(i + 1), ct));
         }

         return arr;
      }

      if (t == Raven.Vec3.class) {
         LuaValue x = v.get("x").isnil() ? v.get(1) : v.get("x");
         LuaValue y = v.get("y").isnil() ? v.get(2) : v.get("y");
         LuaValue z = v.get("z").isnil() ? v.get(3) : v.get("z");
         return new Raven.Vec3(x.todouble(), y.todouble(), z.todouble());
      }

      if (Map.class.isAssignableFrom(t)) {
         Map<Object, Object> m = new LinkedHashMap<>();
         for (Varargs k = v.next(LuaValue.NIL); !k.arg1().isnil(); k = v.next(k.arg1())) {
            m.put(toJava(k.arg1(), Object.class), toJava(k.arg(2), Object.class));
         }

         return m;
      }

      if (Collection.class.isAssignableFrom(t)) {
         List<Object> l = new ArrayList<>();
         for (int i = 1; !v.get(i).isnil(); i++) {
            l.add(toJava(v.get(i), Object.class));
         }

         return l;
      }

      return v;
   }

   /** Lua 函数 → 任意接口（Runnable、Comparator ...）。调用走脚本锁和看门狗；client.async 的线程上拿锁可以一直等。 */
   static Object proxy(LuaValue fn, Class<?> iface) {
      if (!iface.isInterface()) {
         throw new LuaError("cannot pass a function where " + iface.getSimpleName() + " is expected");
      }

      Script script = RavenSupport.CURRENT.get();
      if (script == null) {
         throw new LuaError("functions can only be passed from inside a script");
      }

      ScriptWatchdog dog = script.watchdog;
      return java.lang.reflect.Proxy.newProxyInstance(RavenLua.class.getClassLoader(), new Class<?>[]{iface}, (self, m, args) -> {
         if (m.getDeclaringClass() == Object.class) {
            return switch (m.getName()) {
               case "hashCode" -> System.identityHashCode(self);
               case "equals" -> self == args[0];
               default -> "LuaFunction<" + iface.getSimpleName() + ">";
            };
         }

         if (dog.killed) {
            return null;
         }

         LuaValue[] la = new LuaValue[args == null ? 0 : args.length];
         for (int i = 0; i < la.length; i++) {
            la[i] = toLua(args[i]);
         }

         Varargs r = script.invoke(iface.getSimpleName() + "." + m.getName(), fn, LuaValue.varargsOf(la));
         Class<?> rt = m.getReturnType();
         if (rt == void.class) {
            return null;
         }

         LuaValue rv = r == null ? LuaValue.NIL : r.arg1();
         if (rv.isnil() && rt.isPrimitive()) {
            return rt == boolean.class ? Boolean.FALSE : toJava(LuaValue.ZERO, rt);
         }

         return toJava(rv, rt);
      });
   }

   // ---------------------------------------------------------------- 调用

   /** 在同名的重载里挑参数最匹配的调用；fallback 不为 null 时没有匹配的重载就交给它（同名的 EdMoonlight 函数）。 */
   static Varargs call(List<Executable> overloads, Object self, Varargs a, String name) {
      return call(overloads, self, a, name, null);
   }

   static Varargs call(List<Executable> overloads, Object self, Varargs a, String name, LuaValue fallback) {
      int n = a.narg();
      Executable best = null;
      int bestScore = Integer.MAX_VALUE;
      for (Executable e : overloads) {
         Class<?>[] ps = e.getParameterTypes();
         if (ps.length != n) {
            continue;
         }

         int sc = 0;
         for (int i = 0; i < ps.length && sc < NO; i++) {
            sc += score(a.arg(i + 1), ps[i]);
         }

         if (sc < bestScore && sc < NO) {
            bestScore = sc;
            best = e;
         }
      }

      if (best == null) {
         if (fallback != null) {
            return fallback.invoke(a);
         }

         StringBuilder sb = new StringBuilder();
         for (Executable e : overloads) {
            if (sb.length() > 0) {
               sb.append(" | ");
            }

            sb.append(name).append('(');
            Class<?>[] ps = e.getParameterTypes();
            for (int i = 0; i < ps.length; i++) {
               sb.append(i > 0 ? ", " : "").append(ps[i].getSimpleName());
            }

            sb.append(')');
         }

         throw new LuaError("bad arguments to " + name + ": expected " + sb);
      }

      Class<?>[] ps = best.getParameterTypes();
      Object[] args = new Object[ps.length];
      for (int i = 0; i < ps.length; i++) {
         args[i] = toJava(a.arg(i + 1), ps[i]);
      }

      try {
         Object r = best instanceof Constructor<?> c ? c.newInstance(args) : ((Method)best).invoke(self, args);
         return toLua(r);
      } catch (InvocationTargetException e) {
         Throwable t = e.getTargetException();
         if (t instanceof LuaError le) {
            throw le;
         }

         if (t instanceof Error err) {
            throw err;
         }

         throw new LuaError(name + ": " + (t instanceof NullPointerException ? "NullPointerException (not in game?)" : t.toString()));
      } catch (ReflectiveOperationException e) {
         throw new LuaError(name + ": " + e);
      }
   }

   /** 函数库（client、render ...）：每个静态方法一个 Lua 函数，静态字段是常量，嵌套类（render.blur）递归。已有的同名函数作为后备。 */
   static void library(Class<?> c, LuaTable into) {
      for (Map.Entry<String, List<Executable>> e : methods(c, true).entrySet()) {
         String name = e.getKey();
         List<Executable> ms = e.getValue();
         LuaValue old = into.rawget(name);
         LuaValue fallback = old.isfunction() ? old : null;
         into.rawset(name, Lua.fn(name, a -> call(ms, null, a.arg1() == into ? a.subargs(2) : a, c.getSimpleName() + "." + name, fallback)));
      }

      for (Field f : c.getFields()) {
         int mod = f.getModifiers();
         if (Modifier.isStatic(mod) && Modifier.isPublic(mod)) {
            try {
               into.rawset(f.getName(), toLua(f.get(null)));
            } catch (IllegalAccessException ignored) {
            }
         }
      }

      for (Class<?> inner : c.getDeclaredClasses()) {
         if (Modifier.isPublic(inner.getModifiers()) && Modifier.isStatic(inner.getModifiers())) {
            LuaValue sub = into.rawget(inner.getSimpleName());
            LuaTable t = sub.istable() ? (LuaTable)sub : new LuaTable();
            library(inner, t);
            into.rawset(inner.getSimpleName(), t);
         }
      }
   }

   /** 对象类（Vec3、C03 ...）：Vec3.new(...) 或 Vec3(...) 构造，静态方法（Json.parse、Simulation.create）直接调用。 */
   static LuaTable type(Class<?> c) {
      LuaTable t = new LuaTable();
      List<Executable> ctors = new ArrayList<>();
      for (Constructor<?> k : c.getConstructors()) {
         ctors.add(k);
      }

      if (!ctors.isEmpty()) {
         t.rawset("new", Lua.fn("new", a -> call(ctors, null, a.arg1() == t ? a.subargs(2) : a, c.getSimpleName() + ".new")));
      }

      for (Map.Entry<String, List<Executable>> e : methods(c, true).entrySet()) {
         String name = e.getKey();
         List<Executable> ms = e.getValue();
         t.rawset(name, Lua.fn(name, a -> call(ms, null, a.arg1() == t ? a.subargs(2) : a, c.getSimpleName() + "." + name)));
      }

      LuaTable meta = new LuaTable();
      meta.rawset(LuaValue.CALL, Lua.fn("new", a -> {
         if (ctors.isEmpty()) {
            throw new LuaError(c.getSimpleName() + " cannot be constructed");
         }

         return call(ctors, null, a.subargs(2), c.getSimpleName());
      }));
      t.setmetatable(meta);
      t.rawset("class", Lua.of(c));
      return t;
   }

   /** 装进脚本的 Globals：库合并进已有的同名表（Raven 的函数优先，同名但参数对不上时用 EdMoonlight 的），对象类成为全局构造器。 */
   static void install(org.luaj.vm2.Globals g) {
      if (net.minecraft.client.Minecraft.getMinecraft().gameSettings != null) {
         Raven.Access.setupCache();
      }

      for (Class<?> c : Raven.class.getDeclaredClasses()) {
         if (!Modifier.isPublic(c.getModifiers()) || c == Raven.Access.class) {
            continue;
         }

         String name = c.getSimpleName();
         if (Character.isLowerCase(name.charAt(0))) {
            LuaValue old = g.rawget(name);
            LuaTable t = old.istable() ? (LuaTable)old : new LuaTable();
            library(c, t);
            g.rawset(name, t);
         } else if (!g.rawget(name).istable()) {
            g.rawset(name, type(c));
         }
      }
   }
}
