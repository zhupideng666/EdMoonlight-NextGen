package wtf.moonlight.script;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeJavaClass;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.Wrapper;

/**
 * Java.*：反射（Nashorn / GraalJS 风格的 Java.type / Java.from / Java.to，加上私有字段 / 方法、实现接口）。
 * 公有方法 / 字段直接用：obj.method(...)、obj.field；类也可以直接写全名：net.minecraft.client.Minecraft.getInstance()。
 */
final class ScriptJavaLib {
   private static final Map<String, Field> FIELDS = new ConcurrentHashMap<>();

   private ScriptJavaLib() {
   }

   static Class<?> forName(String name) {
      try {
  // 先查名单再加载：被禁的类连静态初始化都不触发
         if (!ScriptSandbox.allowed(name)) {
            throw Js.error("sandbox: class " + name + " is not available to scripts");
         }

         return Class.forName(name, true, ScriptJavaLib.class.getClassLoader());
      } catch (ClassNotFoundException e) {
         Class<?> p = primitiveOrNull(name);
         if (p != null) {
            return p;
         }

         throw Js.error("no class " + name);
      }
   }

  /** 参数里的类：Java.type(...) 的结果、类名字符串、java.lang.Class。 */
   static Class<?> classOf(Object v) {
      if (v instanceof NativeJavaClass c) {
         return ScriptSandbox.checkClass(c.getClassObject());
      }

      if (v instanceof BriskJs.TypeFn t) {
         return ScriptSandbox.checkClass(t.type);
      }

      if (v instanceof CharSequence s) {
         return forName(s.toString());
      }

      Object o = v instanceof Wrapper w ? w.unwrap() : v;
      if (o instanceof Class<?> c) {
         return ScriptSandbox.checkClass(c);
      }

      throw Js.error("class expected, got " + Js.typeName(v));
   }

   static Field field(Class<?> c, String name) {
      String key = c.getName() + "#" + name;
      Field f = FIELDS.get(key);
      if (f != null) {
         return f;
      }

      for (Class<?> k = c; k != null; k = k.getSuperclass()) {
         try {
            f = k.getDeclaredField(name);
            f.setAccessible(true);
            FIELDS.put(key, f);
            return f;
         } catch (NoSuchFieldException ignored) {
         } catch (RuntimeException e) {
            throw Js.error("cannot access " + c.getSimpleName() + "." + name + ": " + e.getMessage());
         }
      }

      throw Js.error(c.getSimpleName() + " has no field '" + name + "'");
   }

  /** 目标是类（Class / Java.type）时读写静态字段。 */
   private static boolean isStatic(Object obj) {
      return obj instanceof Class<?>;
   }

   private static Object target(Object v) {
      if (v instanceof NativeJavaClass || v instanceof BriskJs.TypeFn) {
         return classOf(v);
      }

      return Js.java(v);
   }

   static Object getField(Object obj, String name) {
      Object o = target(obj);
      if (o == null) {
         throw Js.error("cannot read field '" + name + "' of null");
      }

      Class<?> c = ScriptSandbox.checkClass(isStatic(o) ? (Class<?>)o : o.getClass());
      try {
         return field(c, name).get(isStatic(o) ? null : o);
      } catch (IllegalAccessException e) {
         throw Js.error(e.toString());
      }
   }

   static void setField(Object obj, String name, Object v) {
      Object o = target(obj);
      if (o == null) {
         throw Js.error("cannot set field '" + name + "' of null");
      }

      Class<?> c = ScriptSandbox.checkClass(isStatic(o) ? (Class<?>)o : o.getClass());
      Field f = field(c, name);
      try {
         f.set(isStatic(o) ? null : o, BriskJs.toJava(v, f.getType()));
      } catch (IllegalAccessException e) {
         throw Js.error(e.toString());
      }
   }

   static Scriptable fieldTable(Object obj) {
      Object o = target(obj);
      Scriptable t = Js.obj();
      if (o == null) {
         return t;
      }

      for (Class<?> k = ScriptSandbox.checkClass(o.getClass()); k != null && k != Object.class; k = k.getSuperclass()) {
         for (Field f : k.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || Js.own(t, f.getName()) != null) {
               continue;
            }

            try {
               f.setAccessible(true);
               Js.set(t, f.getName(), f.get(o));
            } catch (Exception ignored) {
            }
         }
      }

      return t;
   }

  /** 按名字和参数找方法（包括 private / 父类），按参数类型挑最匹配的重载。 */
   static Object call(Object obj, String name, Object[] args) {
      Object o = target(obj);
      if (o == null) {
         throw Js.error("cannot call '" + name + "' on null");
      }

      Class<?> c = ScriptSandbox.checkClass(isStatic(o) ? (Class<?>)o : o.getClass());
      List<Executable> found = new ArrayList<>();
      for (Class<?> k = c; k != null; k = k.getSuperclass()) {
         for (Method m : k.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
               try {
                  m.setAccessible(true);
                  found.add(m);
               } catch (RuntimeException ignored) {
               }
            }
         }
      }

      if (found.isEmpty()) {
         throw Js.error(c.getSimpleName() + " has no method " + name + " taking " + args.length + " argument(s)");
      }

  // 目标是类时只要静态方法（self 为 null）
      Object self = isStatic(o) ? null : o;
      if (self == null) {
         found.removeIf(e -> !Modifier.isStatic(e.getModifiers()));
         if (found.isEmpty()) {
            throw Js.error(c.getSimpleName() + " has no static method " + name);
         }
      }

      return BriskJs.call(found, self, args, c.getSimpleName() + "." + name, null);
   }

   private static Class<?> primitiveOrNull(String name) {
      return switch (name) {
         case "int" -> int.class;
         case "float" -> float.class;
         case "double" -> double.class;
         case "long" -> long.class;
         case "boolean" -> boolean.class;
         case "byte" -> byte.class;
         case "short" -> short.class;
         case "char" -> char.class;
         case "string", "String" -> String.class;
         default -> null;
      };
   }

   static Scriptable create(Script script) {
      Scriptable t = Js.obj();
  // Java.type("net.minecraft.world.phys.Vec3") -> 类（静态方法 / 字段直接用，new 构造）
      Js.def(t, "type", a -> {
         Class<?> c = forName(a.str(1));
         return Js.with(cx -> cx.getWrapFactory().wrapJavaClass(cx, Js.scope(), c));
      });
      Js.set(t, "class", Js.get(t, "type"));
      Js.set(t, "import", Js.get(t, "type"));
  // Java.new(类或类名, ...args)
      Js.def(t, "new", a -> {
         Class<?> c = classOf(a.arg1());
         List<Executable> ctors = new ArrayList<>(List.of(c.getConstructors()));
         if (ctors.isEmpty()) {
            for (Constructor<?> k : c.getDeclaredConstructors()) {
               k.setAccessible(true);
               ctors.add(k);
            }
         }

         Object[] rest = a.sub(2).raw();
         return BriskJs.call(ctors, null, rest, c.getSimpleName() + ".new", null);
      });
  // Java.from(javaListOrArray) -> JS 数组；Java.to(jsArray, "int[]" | "java.util.List") -> Java 数组 / List
      Js.def(t, "from", a -> {
         Object o = a.java(1);
         if (o instanceof Map<?, ?> m) {
            return Js.of(m);
         }

         return Js.arr(Js.list(o));
      });
      Js.def(t, "to", a -> {
         String type = a.s(2, "java.lang.Object[]");
         List<Object> items = Js.list(a.arg1());
         if (type.endsWith("[]")) {
            Class<?> ct = forName(type.substring(0, type.length() - 2));
            Object arr = Array.newInstance(ct, items.size());
            for (int i = 0; i < items.size(); i++) {
               Array.set(arr, i, BriskJs.toJava(items.get(i), ct));
            }

            return Js.with(cx -> org.mozilla.javascript.Context.javaToJS(arr, Js.scope(), cx));
         }

         List<Object> out = new ArrayList<>();
         for (Object x : items) {
            out.add(BriskJs.toJava(x, Object.class));
         }

         return Js.with(cx -> org.mozilla.javascript.Context.javaToJS(out, Js.scope(), cx));
      });
  // Java.array("float", [1, 2]) 或 Java.array("int", 16)
      Js.def(t, "array", a -> {
         Class<?> type = forName(a.str(1));
         List<Object> items = a.isObj(2) ? Js.list(a.arg(2)) : null;
         int n = items != null ? items.size() : a.i(2, 0);
         Object arr = Array.newInstance(type, n);
         if (items != null) {
            for (int i = 0; i < n; i++) {
               Array.set(arr, i, BriskJs.toJava(items.get(i), type));
            }
         }

         return Js.with(cx -> org.mozilla.javascript.Context.javaToJS(arr, Js.scope(), cx));
      });
      Js.def(t, "get", a -> getField(a.arg1(), a.str(2)));
      Js.defProc(t, "set", a -> setField(a.arg1(), a.str(2), a.arg(3)));
  // call(obj或类, "privateMethod", ...args)：包括 private 方法
      Js.def(t, "call", a -> call(a.arg1(), a.str(2), a.sub(3).raw()));
      Js.def(t, "fields", a -> fieldTable(a.arg1()));
  // methods(obj或类) -> 公有方法名（含父类）
      Js.def(t, "methods", a -> {
         Object o = target(a.arg1());
         Class<?> c = ScriptSandbox.checkClass(o instanceof Class<?> k ? k : o == null ? Object.class : o.getClass());
         List<String> names = new ArrayList<>();
         for (Method m : c.getMethods()) {
            if (!names.contains(m.getName()) && m.getDeclaringClass() != Object.class) {
               names.add(m.getName());
            }
         }

         names.sort(String::compareTo);
         return Js.strings(names);
      });
      Js.def(t, "instanceof", a -> {
         Object o = Js.java(a.arg1());
         return o != null && classOf(a.arg(2)).isInstance(o);
      });
      Js.def(t, "className", a -> {
         Object o = Js.java(a.arg1());
         return o == null ? null : a.b(2, false) ? o.getClass().getSimpleName() : o.getClass().getName();
      });
      Js.def(t, "isJava", a -> Js.isJava(a.arg1()) || a.arg1() instanceof NativeJavaClass);
      Js.def(t, "isNull", a -> Js.java(a.arg1()) == null);
  // Java.proxy("java.lang.Runnable", {run() {...}}) 或 Java.proxy(iface, fn)：实现接口；方法调用走脚本锁和看门狗
      Js.def(t, "proxy", a -> {
         Class<?> iface = classOf(a.arg1());
         if (!iface.isInterface()) {
            throw Js.error(iface.getName() + " is not an interface");
         }

         if (a.isFn(2)) {
            return BriskJs.proxy(a.fn(2), iface);
         }

         Scriptable impl = a.obj(2);
         return java.lang.reflect.Proxy.newProxyInstance(ScriptJavaLib.class.getClassLoader(), new Class<?>[]{iface}, (self, m, jargs) -> {
            if (m.getDeclaringClass() == Object.class) {
               return switch (m.getName()) {
                  case "hashCode" -> System.identityHashCode(self);
                  case "equals" -> self == jargs[0];
                  default -> "JsProxy<" + iface.getSimpleName() + ">";
               };
            }

            Object fn = Js.get(impl, m.getName());
            if (!(fn instanceof Function)) {
               if (m.isDefault()) {
                  return java.lang.reflect.InvocationHandler.invokeDefault(self, m, jargs);
               }

               return BriskJs.toJava(null, m.getReturnType() == void.class ? Object.class : m.getReturnType());
            }

            Object r = script.invoke("proxy " + m.getName(), fn, impl, jargs == null ? new Object[0] : jargs);
            Class<?> rt = m.getReturnType();
            if (rt == void.class) {
               return null;
            }

            return BriskJs.toJava(r == Script.FAILED ? null : r, rt);
         });
      });
      return t;
   }
}
