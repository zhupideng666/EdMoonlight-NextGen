package wtf.moonlight.script;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.jse.CoerceLuaToJava;

/**
 * java.*：反射。对象方法 / 公有字段直接用 obj:method(...) / obj.field 就行；这里补上类、构造、
 * 私有字段 / 方法、数组、集合转表、实现接口（proxy）。
 */
final class ScriptJavaLib {
   private static final Map<String, Field> FIELDS = new ConcurrentHashMap<>();

   private ScriptJavaLib() {
   }

   static Class<?> forName(String name) {
      try {
         return Class.forName(name, true, ScriptJavaLib.class.getClassLoader());
      } catch (ClassNotFoundException e) {
         throw new LuaError("no class " + name);
      }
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
            throw new LuaError("cannot access " + c.getSimpleName() + "." + name + ": " + e.getMessage());
         }
      }

      throw new LuaError(c.getSimpleName() + " has no field '" + name + "'");
   }

   /** obj 是 Class 时读静态字段。 */
   static Object getField(Object obj, String name) {
      Class<?> c = obj instanceof Class<?> k ? k : obj.getClass();
      try {
         return field(c, name).get(obj instanceof Class ? null : obj);
      } catch (IllegalAccessException e) {
         throw new LuaError(e.toString());
      }
   }

   static void setField(Object obj, String name, LuaValue v) {
      Class<?> c = obj instanceof Class<?> k ? k : obj.getClass();
      Field f = field(c, name);
      try {
         f.set(obj instanceof Class ? null : obj, CoerceLuaToJava.coerce(v, f.getType()));
      } catch (IllegalAccessException e) {
         throw new LuaError(e.toString());
      }
   }

   static LuaTable fieldTable(Object obj) {
      LuaTable t = new LuaTable();
      for (Class<?> k = obj.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
         for (Field f : k.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || !t.get(f.getName()).isnil()) {
               continue;
            }

            try {
               f.setAccessible(true);
               t.set(f.getName(), Lua.of(f.get(obj)));
            } catch (Exception ignored) {
            }
         }
      }

      return t;
   }

   /** 按名字和参数个数找方法（包括 private / 父类），参数能转换的第一个。 */
   static Object call(Object obj, String name, Varargs args) {
      Class<?> c = obj instanceof Class<?> k ? k : obj.getClass();
      for (Class<?> k = c; k != null; k = k.getSuperclass()) {
         for (Method m : k.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.narg()) {
               continue;
            }

            Class<?>[] types = m.getParameterTypes();
            Object[] jargs = new Object[types.length];
            boolean ok = true;
            for (int i = 0; i < types.length; i++) {
               try {
                  jargs[i] = CoerceLuaToJava.coerce(args.arg(i + 1), types[i]);
               } catch (Exception e) {
                  ok = false;
                  break;
               }
            }

            if (!ok) {
               continue;
            }

            try {
               m.setAccessible(true);
               return m.invoke(Modifier.isStatic(m.getModifiers()) ? null : obj, jargs);
            } catch (java.lang.reflect.InvocationTargetException e) {
               throw new LuaError(e.getTargetException());
            } catch (Exception e) {
               throw new LuaError("cannot call " + c.getSimpleName() + "." + name + ": " + e);
            }
         }
      }

      throw new LuaError(c.getSimpleName() + " has no method " + name + " taking " + args.narg() + " argument(s)");
   }

   private static Class<?> primitive(String name) {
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
         default -> forName(name);
      };
   }

   static LuaTable create(Script script) {
      LuaTable t = new LuaTable();
      // class("net.minecraft.util.Vec3") -> 类（静态方法 / 字段，.new(...) 构造）
      t.set("class", Lua.fn("class", a -> Lua.of(forName(a.checkjstring(1)))));
      t.set("import", t.get("class"));
      t.set("new", Lua.fn("new", a -> {
         LuaValue cls = a.arg1().isstring() ? Lua.of(forName(a.tojstring(1))) : a.arg1();
         return cls.get("new").invoke(a.subargs(2)).arg1();
      }));
      t.set("get", Lua.fn("get", a -> Lua.of(getField(Lua.java(a.arg1()), a.checkjstring(2)))));
      t.set("set", Lua.proc("set", a -> setField(Lua.java(a.arg1()), a.checkjstring(2), a.arg(3))));
      // call(obj, "privateMethod", ...)：包括 private 方法
      t.set("call", Lua.fn("call", a -> Lua.of(call(Lua.java(a.arg1()), a.checkjstring(2), a.subargs(3)))));
      t.set("fields", Lua.fn("fields", a -> fieldTable(Lua.java(a.arg1()))));
      // methods(obj) -> 方法名列表（公有，含父类）
      t.set("methods", Lua.fn("methods", a -> {
         Object o = Lua.java(a.arg1());
         Class<?> c = o instanceof Class<?> k ? k : o.getClass();
         List<String> names = new ArrayList<>();
         for (Method m : c.getMethods()) {
            if (!names.contains(m.getName()) && m.getDeclaringClass() != Object.class) {
               names.add(m.getName());
            }
         }

         names.sort(String::compareTo);
         return Lua.strings(names);
      }));
      t.set("instanceof", Lua.fn("instanceof", a -> {
         Object o = Lua.java(a.arg1());
         return LuaValue.valueOf(o != null && forName(a.checkjstring(2)).isInstance(o));
      }));
      t.set("className", Lua.fn("className", a -> {
         Object o = Lua.java(a.arg1());
         return o == null ? LuaValue.NIL : LuaValue.valueOf(Lua.b(a, 2, false) ? o.getClass().getSimpleName() : o.getClass().getName());
      }));
      // list(iterable | array | map) -> Lua 表（Map 变成键值表）
      t.set("list", Lua.fn("list", a -> {
         Object o = Lua.java(a.arg1());
         if (o instanceof Iterable<?> it) {
            return Lua.list(it);
         } else if (o instanceof Map<?, ?> m) {
            return Lua.of(m);
         } else if (o != null && o.getClass().isArray()) {
            LuaTable out = new LuaTable();
            for (int i = 0; i < Array.getLength(o); i++) {
               out.set(i + 1, Lua.of(Array.get(o, i)));
            }

            return out;
         }

         return new LuaTable();
      }));
      // array("float", {1, 2}) -> float[]（传给要数组参数的 Java 方法）
      t.set("array", Lua.fn("array", a -> {
         Class<?> type = primitive(a.checkjstring(1));
         LuaValue items = a.arg(2);
         int n = items.istable() ? items.length() : Lua.i(a, 2, 0);
         Object arr = Array.newInstance(type, n);
         if (items.istable()) {
            for (int i = 0; i < n; i++) {
               Array.set(arr, i, CoerceLuaToJava.coerce(items.get(i + 1), type));
            }
         }

         return Lua.of(arr);
      }));
      // proxy("java.lang.Runnable", {run = function(...) end}) -> 实现接口的对象；方法调用走脚本锁和看门狗
      t.set("proxy", Lua.fn("proxy", a -> {
         Class<?> iface = forName(a.checkjstring(1));
         LuaValue impl = a.checktable(2);
         Object proxy = java.lang.reflect.Proxy.newProxyInstance(ScriptJavaLib.class.getClassLoader(), new Class<?>[]{iface}, (self, m, jargs) -> {
            if (m.getDeclaringClass() == Object.class) {
               return switch (m.getName()) {
                  case "hashCode" -> System.identityHashCode(self);
                  case "equals" -> self == jargs[0];
                  default -> "LuaProxy<" + iface.getSimpleName() + ">";
               };
            }

            LuaValue fn = impl.get(m.getName());
            LuaValue[] la = new LuaValue[jargs == null ? 0 : jargs.length];
            for (int i = 0; i < la.length; i++) {
               la[i] = Lua.of(jargs[i]);
            }

            Varargs r = fn.isfunction() ? script.invoke("proxy " + m.getName(), fn, LuaValue.varargsOf(la)) : null;
            Class<?> rt = m.getReturnType();
            if (rt == void.class) {
               return null;
            }

            LuaValue rv = r == null ? LuaValue.NIL : r.arg1();
            if (rv.isnil() && rt.isPrimitive()) {
               return rt == boolean.class ? false : CoerceLuaToJava.coerce(LuaValue.ZERO, rt);
            }

            return CoerceLuaToJava.coerce(rv, rt);
         });
         return Lua.of(proxy);
      }));
      t.set("isNull", Lua.fn("isNull", a -> LuaValue.valueOf(Lua.java(a.arg1()) == null)));
      return t;
   }
}
