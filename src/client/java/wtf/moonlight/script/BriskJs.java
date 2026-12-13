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
import org.mozilla.javascript.BaseFunction;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;
import org.mozilla.javascript.Wrapper;
import wtf.moonlight.script.brisk.Brisk;

/**
 * Brisk 的 Java API（wtf.moonlight.script.brisk.Brisk 的嵌套类）→ JavaScript：
 * 小写类（client、render、world ...）是函数库，大写类（Vec3、Entity、C03 ...）是构造函数 / 对象；
 * 返回的 List / 数组 → JS 数组，Map → JS 对象；JS 函数可以传给要 Runnable 等接口的参数。
 */
final class BriskJs {
   private static final Map<Class<?>, Map<String, List<Executable>>> METHODS = new ConcurrentHashMap<>();
   private static final Map<Class<?>, Map<String, Field>> FIELDS = new ConcurrentHashMap<>();
   private static final int NO = 1000;

   private BriskJs() {
   }

   static boolean isBriskType(Class<?> c) {
      for (Class<?> k = c; k != null; k = k.getEnclosingClass()) {
         if (k == Brisk.class) {
            return true;
         }
      }

      return false;
   }

  /** Brisk 对象（Vec3、Entity、ItemStack、C03 ...）的 JS 包装：公有字段直接读写，方法按参数自动选重载。 */
   static final class Obj extends ScriptableObject implements Wrapper {
      final Object o;

      Obj(Scriptable scope, Object o) {
         this.o = o;
         Scriptable top = ScriptableObject.getTopLevelScope(scope);
         this.setParentScope(top);
         this.setPrototype(ScriptableObject.getObjectPrototype(top));
      }

      @Override
      public String getClassName() {
         return this.o.getClass().getSimpleName();
      }

      @Override
      public Object unwrap() {
         return this.o;
      }

      @Override
      public boolean has(String name, Scriptable start) {
         return fields(this.o.getClass()).containsKey(name) || methods(this.o.getClass(), false).containsKey(name) || super.has(name, start);
      }

      @Override
      public Object get(String name, Scriptable start) {
         Field f = fields(this.o.getClass()).get(name);
         if (f != null) {
            try {
               return toJs(f.get(this.o));
            } catch (IllegalAccessException e) {
               throw Js.error(e.toString());
            }
         }

         List<Executable> ms = methods(this.o.getClass(), false).get(name);
         if (ms != null) {
            Object self = this.o;
            String label = this.getClassName() + "." + name;
            return Js.fn(name, a -> call(ms, self, a.raw(), label, null));
         }

         if (name.equals("toString")) {
            return Js.fn("toString", a -> String.valueOf(this.o));
         }

         if (name.equals("equals")) {
            return Js.fn("equals", a -> {
               Object x = a.java(1);
               return this.o.equals(x) || Brisk.Access.unwrap(this.o) == Brisk.Access.unwrap(x);
            });
         }

         if (name.equals("hashCode")) {
            return Js.fn("hashCode", a -> this.o.hashCode());
         }

         return super.get(name, start);
      }

      @Override
      public void put(String name, Scriptable start, Object value) {
         Field f = fields(this.o.getClass()).get(name);
         if (f == null) {
            super.put(name, start, value);
            return;
         }

         if (Modifier.isFinal(f.getModifiers())) {
            throw Js.error(this.getClassName() + "." + name + " is read-only");
         }

         try {
            f.set(this.o, toJava(value, f.getType()));
         } catch (IllegalAccessException e) {
            throw Js.error(e.toString());
         }
      }

      @Override
      public Object[] getIds() {
         List<Object> ids = new ArrayList<>(fields(this.o.getClass()).keySet());
         for (Object id : super.getIds()) {
            ids.add(id);
         }

         return ids.toArray();
      }

      @Override
      public Object getDefaultValue(Class<?> hint) {
         if (hint == Number.class || hint == org.mozilla.javascript.ScriptRuntime.NumberClass) {
            return this.o instanceof Number n ? n.doubleValue() : Double.NaN;
         }

         if (hint == Boolean.class || hint == org.mozilla.javascript.ScriptRuntime.BooleanClass) {
            return Boolean.TRUE;
         }

         return String.valueOf(this.o);
      }

  /** a == b：同一个原版对象的两个包装相等。 */
      @Override
      protected Object equivalentValues(Object value) {
         Object other = value instanceof Wrapper w ? w.unwrap() : value;
         if (other == null) {
            return Boolean.FALSE;
         }

         return this.o.equals(other) || Brisk.Access.unwrap(this.o) == Brisk.Access.unwrap(other);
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
      Class<?> key = statics ? Array.newInstance(c, 0).getClass() : c;
      return METHODS.computeIfAbsent(key, k -> {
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

  // ---------------------------------------------------------------- Java → JS

  /** Brisk 返回值 → JS：数组 / 集合 → JS 数组（元素递归转换），Map → JS 对象，枚举 → 名字，Brisk 对象 → {@link Obj}。 */
   static Object toJs(Object o) {
      if (o == null) {
         return null;
      }

      if (o instanceof Scriptable || o instanceof String || o instanceof Boolean || o instanceof Number || o instanceof Character) {
         return Js.of(o);
      }

      if (o instanceof Enum<?> e) {
         return e.name();
      }

      if (o.getClass().isArray()) {
         int n = Array.getLength(o);
         List<Object> l = new ArrayList<>(n);
         for (int i = 0; i < n; i++) {
            l.add(toJs(Array.get(o, i)));
         }

         return Js.arr(l);
      }

      if (o instanceof Collection<?> c) {
         List<Object> l = new ArrayList<>(c.size());
         for (Object x : c) {
            l.add(toJs(x));
         }

         return Js.arr(l);
      }

      if (o instanceof Map<?, ?> m) {
         Scriptable t = Js.obj();
         for (Map.Entry<?, ?> e : m.entrySet()) {
            t.put(String.valueOf(e.getKey()), t, toJs(e.getValue()));
         }

         return t;
      }

      if (isBriskType(o.getClass())) {
         return new Obj(Js.scope(), o);
      }

      return Js.of(o);
   }

  // ---------------------------------------------------------------- JS → Java

   private static Class<?> box(Class<?> t) {
      if (!t.isPrimitive()) {
         return t;
      }

      return t == int.class ? Integer.class : t == double.class ? Double.class : t == float.class ? Float.class : t == long.class ? Long.class
         : t == boolean.class ? Boolean.class : t == short.class ? Short.class : t == byte.class ? Byte.class : t == char.class ? Character.class : Void.class;
   }

  /** Brisk 包装 ↔ 原版对象（Entity / ItemStack / Vec3 / 包）的自动转换。 */
   private static Object adapt(Object o, Class<?> t) {
      if (o == null || t.isInstance(o)) {
         return o;
      }

      Object raw = Brisk.Access.unwrap(o);
      if (raw != o && t.isInstance(raw)) {
         return raw;
      }

      Object wrapped = Brisk.Access.wrap(o);
      return wrapped != o && t.isInstance(wrapped) ? wrapped : null;
   }

   private static boolean isInt(Number n) {
      if (n instanceof Integer || n instanceof Long || n instanceof Short || n instanceof Byte) {
         return true;
      }

      double d = n.doubleValue();
      return d == Math.rint(d) && !Double.isInfinite(d);
   }

  /** 转换代价，越小越好；NO = 不能转换。 */
   static int score(Object v, Class<?> t) {
      Class<?> b = box(t);
      if (Js.isNil(v)) {
         return t.isPrimitive() ? NO : 5;
      }

      if (v instanceof Boolean) {
         return b == Boolean.class ? 0 : b == Object.class ? 8 : NO;
      }

      if (v instanceof Number n) {
         if (b == Integer.class || b == Long.class || b == Short.class || b == Byte.class) {
            return isInt(n) ? 0 : 3;
         }

         return b == Double.class || b == Float.class ? 1 : b == Number.class ? 2 : b == Object.class ? 8 : b == String.class ? 9 : NO;
      }

      if (v instanceof CharSequence cs) {
         return b == String.class ? 0 : b == Character.class && cs.length() == 1 ? 1 : b == Object.class || b == CharSequence.class ? 8 : NO;
      }

      if (v instanceof Function) {
         return t.isInterface() ? 2 : t == Object.class ? 9 : NO;
      }

      if (Js.isObj(v)) {
         if (t.isArray() || Collection.class.isAssignableFrom(t)) {
            return v instanceof NativeArray ? 3 : NO;
         }

         if (Map.class.isAssignableFrom(t)) {
            return 4;
         }

         if (t == Brisk.Vec3.class && (!Js.isNil(Js.get(v, "x")) || !Js.isNil(Js.get(v, 0)))) {
            return 4;
         }

         return t == Object.class ? 9 : NO;
      }

      if (v instanceof Wrapper w) {
         Object o = w.unwrap();
         if (t.isInstance(o)) {
            return 0;
         }

         if (o instanceof Number n && (Number.class.isAssignableFrom(b) || b == Double.class || b == Integer.class)) {
            return 2;
         }

         return adapt(o, t) != null ? 1 : t == Object.class ? 8 : NO;
      }

      return t == Object.class ? 9 : NO;
   }

   static Object toJava(Object v, Class<?> t) {
      Class<?> b = box(t);
      if (Js.isNil(v)) {
         if (t.isPrimitive()) {
            return t == boolean.class ? Boolean.FALSE : toJava(0, t);
         }

         return null;
      }

      if (v instanceof Boolean) {
         return v;
      }

      if (v instanceof Number n) {
         double d = n.doubleValue();
         if (b == Integer.class) {
            return (int)(long)d;
         } else if (b == Long.class) {
            return (long)d;
         } else if (b == Float.class) {
            return (float)d;
         } else if (b == Double.class) {
            return d;
         } else if (b == Short.class) {
            return (short)d;
         } else if (b == Byte.class) {
            return (byte)d;
         } else if (b == String.class) {
            return Js.str(v);
         }

         return isInt(n) && Math.abs(d) <= Integer.MAX_VALUE ? (Object)(int)d : (Object)d;
      }

      if (v instanceof CharSequence cs) {
         return b == Character.class ? cs.charAt(0) : cs.toString();
      }

      if (v instanceof Function f && t.isInterface()) {
         return proxy(f, t);
      }

      if (Js.isObj(v)) {
         return table((Scriptable)v, t);
      }

      if (v instanceof Wrapper w) {
         Object o = w.unwrap();
         if (t.isInstance(o)) {
            return o;
         }

         Object a = adapt(o, t);
         return a != null ? a : o;
      }

      return v;
   }

   private static Object table(Scriptable v, Class<?> t) {
      if (t.isArray()) {
         Class<?> ct = t.getComponentType();
         List<Object> items = Js.list(v);
         Object arr = Array.newInstance(ct, items.size());
         for (int i = 0; i < items.size(); i++) {
            Array.set(arr, i, toJava(items.get(i), ct));
         }

         return arr;
      }

      if (t == Brisk.Vec3.class) {
         Object x = Js.isNil(Js.get(v, "x")) ? Js.get(v, 0) : Js.get(v, "x");
         Object y = Js.isNil(Js.get(v, "y")) ? Js.get(v, 1) : Js.get(v, "y");
         Object z = Js.isNil(Js.get(v, "z")) ? Js.get(v, 2) : Js.get(v, "z");
         return new Brisk.Vec3(Js.num(x), Js.num(y), Js.num(z));
      }

      if (Map.class.isAssignableFrom(t)) {
         Map<Object, Object> m = new LinkedHashMap<>();
         for (Object k : v.getIds()) {
            Object val = k instanceof Integer i ? v.get(i, v) : v.get(String.valueOf(k), v);
            m.put(k instanceof Integer ? k : String.valueOf(k), toJava(val, Object.class));
         }

         return m;
      }

      if (Collection.class.isAssignableFrom(t)) {
         List<Object> l = new ArrayList<>();
         for (Object x : Js.list(v)) {
            l.add(toJava(x, Object.class));
         }

         return l;
      }

      return v;
   }

  /** JS 函数 → 任意接口（Runnable、Comparator ...）。调用走脚本锁和看门狗；client.async 的线程上拿锁可以一直等。 */
   static Object proxy(Function fn, Class<?> iface) {
      Script script = BriskSupport.CURRENT.get();
      if (script == null) {
         throw Js.error("functions can only be passed from inside a script");
      }

      ScriptWatchdog dog = script.watchdog;
      return java.lang.reflect.Proxy.newProxyInstance(BriskJs.class.getClassLoader(), new Class<?>[]{iface}, (self, m, args) -> {
         if (m.getDeclaringClass() == Object.class) {
            return switch (m.getName()) {
               case "hashCode" -> System.identityHashCode(self);
               case "equals" -> self == args[0];
               default -> "JsFunction<" + iface.getSimpleName() + ">";
            };
         }

         if (m.isDefault()) {
            return java.lang.reflect.InvocationHandler.invokeDefault(self, m, args);
         }

         if (dog.killed) {
            return null;
         }

         Object[] in = new Object[args == null ? 0 : args.length];
         for (int i = 0; i < in.length; i++) {
            in[i] = args[i];
         }

         Object r = script.guarded(iface.getSimpleName() + "." + m.getName(), () -> {
            Object[] js = new Object[in.length];
            for (int i = 0; i < js.length; i++) {
               js[i] = toJs(in[i]);
            }

            return Js.call(fn, script.scope, null, js);
         });
         Class<?> rt = m.getReturnType();
         if (rt == void.class) {
            return null;
         }

         return toJava(r == Script.FAILED ? null : r, rt);
      });
   }

  // ---------------------------------------------------------------- 调用

  /** 在同名的重载里挑参数最匹配的调用；fallback 不为 null 时没有匹配的重载就交给它（同名的 EdMoonlight 函数）。 */
   static Object call(List<Executable> overloads, Object self, Object[] a, String name, Function fallback) {
      int n = a.length;
      Executable best = null;
      int bestScore = Integer.MAX_VALUE;
      for (Executable e : overloads) {
         Class<?>[] ps = e.getParameterTypes();
         if (ps.length != n) {
            continue;
         }

         int sc = 0;
         for (int i = 0; i < ps.length && sc < NO; i++) {
            sc += score(a[i], ps[i]);
         }

         if (sc < bestScore && sc < NO) {
            bestScore = sc;
            best = e;
         }
      }

      if (best == null) {
         if (fallback != null) {
            Scriptable scope = Js.scope();
            return Js.with(cx -> fallback.call(cx, scope, scope, a));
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

         throw Js.error("bad arguments to " + name + ": expected " + sb);
      }

      Class<?>[] ps = best.getParameterTypes();
      Object[] args = new Object[ps.length];
      for (int i = 0; i < ps.length; i++) {
         args[i] = toJava(a[i], ps[i]);
      }

      try {
         Object r = best instanceof Constructor<?> c ? c.newInstance(args) : ((Method)best).invoke(self, args);
         return toJs(r);
      } catch (InvocationTargetException e) {
         Throwable t = e.getTargetException();
         if (t instanceof RhinoException re) {
            throw re;
         }

         if (t instanceof Error err) {
            throw err;
         }

         throw Js.error(name + ": " + (t instanceof NullPointerException ? "NullPointerException (not in game?)" : t.toString()));
      } catch (ReflectiveOperationException e) {
         throw Js.error(name + ": " + e);
      }
   }

  /** 函数库（client、render ...）：每个静态方法一个 JS 函数，静态字段是常量，嵌套类（render.blur）递归。已有的同名函数作为后备。 */
   static void library(Class<?> c, Scriptable into) {
      for (Map.Entry<String, List<Executable>> e : methods(c, true).entrySet()) {
         String name = e.getKey();
         List<Executable> ms = e.getValue();
         Object old = into.has(name, into) ? into.get(name, into) : null;
         Function fallback = old instanceof Function f ? f : null;
         String label = c.getSimpleName() + "." + name;
         into.put(name, into, Js.fn(name, a -> call(ms, null, a.raw(), label, fallback)));
      }

      for (Field f : c.getFields()) {
         int mod = f.getModifiers();
         if (Modifier.isStatic(mod) && Modifier.isPublic(mod)) {
            try {
               into.put(f.getName(), into, toJs(f.get(null)));
            } catch (IllegalAccessException ignored) {
            }
         }
      }

      for (Class<?> inner : c.getDeclaredClasses()) {
         if (Modifier.isPublic(inner.getModifiers()) && Modifier.isStatic(inner.getModifiers())) {
            Object sub = into.has(inner.getSimpleName(), into) ? into.get(inner.getSimpleName(), into) : null;
            Scriptable t = Js.isObj(sub) ? (Scriptable)sub : Js.obj();
            library(inner, t);
            into.put(inner.getSimpleName(), into, t);
         }
      }
   }

  /** 对象类（Vec3、C03 ...）：new Vec3(...) 或 Vec3(...) 构造；静态方法（Json.parse、Simulation.create）直接调用。 */
   static final class TypeFn extends BaseFunction {
      final Class<?> type;
      final List<Executable> ctors = new ArrayList<>();

      TypeFn(Scriptable scope, Class<?> type) {
         this.type = type;
         for (Constructor<?> k : type.getConstructors()) {
            this.ctors.add(k);
         }

         this.setParentScope(scope);
         this.setPrototype(ScriptableObject.getFunctionPrototype(scope));
      }

      @Override
      public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
         if (this.ctors.isEmpty()) {
            throw Js.error(this.type.getSimpleName() + " cannot be constructed");
         }

         return BriskJs.call(this.ctors, null, args, this.type.getSimpleName(), null);
      }

      @Override
      public Scriptable construct(Context cx, Scriptable scope, Object[] args) {
         Object r = this.call(cx, scope, null, args);
         if (r instanceof Scriptable s) {
            return s;
         }

         throw Js.error(this.type.getSimpleName() + " cannot be constructed");
      }

      @Override
      public String getFunctionName() {
         return this.type.getSimpleName();
      }

  /** x instanceof Vec3 */
      @Override
      public boolean hasInstance(Scriptable instance) {
         Object o = instance instanceof Wrapper w ? w.unwrap() : null;
         return this.type.isInstance(o);
      }
   }

   static Scriptable type(Scriptable scope, Class<?> c) {
      TypeFn t = new TypeFn(scope, c);
      if (!t.ctors.isEmpty()) {
         t.put("new", t, Js.fn("new", a -> BriskJs.call(t.ctors, null, a.raw(), c.getSimpleName() + ".new", null)));
      }

      for (Map.Entry<String, List<Executable>> e : methods(c, true).entrySet()) {
         String name = e.getKey();
         List<Executable> ms = e.getValue();
         t.put(name, t, Js.fn(name, a -> call(ms, null, a.raw(), c.getSimpleName() + "." + name, null)));
      }

      for (Field f : c.getFields()) {
         int mod = f.getModifiers();
         if (Modifier.isStatic(mod) && Modifier.isPublic(mod)) {
            try {
               t.put(f.getName(), t, toJs(f.get(null)));
            } catch (IllegalAccessException ignored) {
            }
         }
      }

      t.put("class", t, Js.with(cx -> cx.getWrapFactory().wrapJavaClass(cx, scope, c)));
      return t;
   }

  /** 装进脚本作用域：库合并进已有的同名对象（Brisk 的函数优先，同名但参数对不上时用 EdMoonlight 的），对象类成为全局构造函数。 */
   static void install(Scriptable scope) {
      if (net.minecraft.client.Minecraft.getInstance().options != null) {
         Brisk.Access.setupCache();
      }

      for (Class<?> c : Brisk.class.getDeclaredClasses()) {
         if (!Modifier.isPublic(c.getModifiers()) || c == Brisk.Access.class) {
            continue;
         }

         String name = c.getSimpleName();
         Object old = scope.has(name, scope) ? scope.get(name, scope) : null;
         if (Character.isLowerCase(name.charAt(0))) {
            Scriptable t = Js.isObj(old) ? (Scriptable)old : Js.obj();
            library(c, t);
            scope.put(name, scope, t);
         } else if (old == null || old == Scriptable.NOT_FOUND || old instanceof Undefined) {
            scope.put(name, scope, type(scope, c));
         }
      }
   }
}
