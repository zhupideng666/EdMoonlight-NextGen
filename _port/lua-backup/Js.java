package wtf.moonlight.script;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.mozilla.javascript.BaseFunction;
import org.mozilla.javascript.Callable;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.ImporterTopLevel;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.NativeObject;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.TopLevel;
import org.mozilla.javascript.Undefined;
import org.mozilla.javascript.WrapFactory;
import org.mozilla.javascript.Wrapper;
import org.mozilla.javascript.lc.type.TypeInfo;

/**
 * Rhino 胶水：把 Java lambda 包成 JS 函数、Java/JS 值互转、颜色解析、看门狗。
 * 所有 JS 代码都在 {@link #FACTORY} 建的 Context 里跑（解释模式，每 10000 条指令检查一次当前脚本的截止时间）。
 */
public final class Js {
   private Js() {
   }

   /** 宿主函数体：拿到参数，返回任意 Java 值（自动转成 JS，见 {@link #of}）。 */
   @FunctionalInterface
   public interface Fn {
      Object call(Args a);
   }

   @FunctionalInterface
   public interface Proc {
      void call(Args a);
   }

   // ---------------------------------------------------------------- Context

   /** 包装工厂：Java 字符串 / 数字 / 布尔直接当 JS 原始值；Raven 对象用 {@link RavenJs.Obj}（字段读写 + 参数自动转换）。 */
   static final class Wraps extends WrapFactory {
      Wraps() {
         this.setJavaPrimitiveWrap(false);
      }

      @Override
      public Object wrap(Context cx, Scriptable scope, Object obj, TypeInfo staticType) {
         if (obj instanceof Character c) {
            return String.valueOf(c);
         }

         if (obj instanceof Long || obj instanceof Float || obj instanceof Short || obj instanceof Byte) {
            return ((Number)obj).doubleValue();
         }

         return super.wrap(cx, scope, obj, staticType);
      }

      @Override
      public Scriptable wrapAsJavaObject(Context cx, Scriptable scope, Object javaObject, TypeInfo staticType) {
         if (javaObject != null && RavenJs.isRavenType(javaObject.getClass())) {
            return new RavenJs.Obj(scope, javaObject);
         }

         return super.wrapAsJavaObject(cx, scope, javaObject, staticType);
      }
   }

   static final class Factory extends ContextFactory {
      @Override
      protected void onContextCreated(Context cx) {
         super.onContextCreated(cx);
         cx.setLanguageVersion(Context.VERSION_ES6);
         // 解释模式才有指令计数（看门狗）；也不用为每个脚本生成 class
         cx.setInterpretedMode(true);
         cx.setInstructionObserverThreshold(10_000);
         cx.setMaximumInterpreterStackDepth(2_000);
         cx.setLocale(Locale.ENGLISH);
         cx.setWrapFactory(WRAPS);
         cx.setApplicationClassLoader(Js.class.getClassLoader());
      }

      @Override
      protected boolean hasFeature(Context cx, int featureIndex) {
         if (featureIndex == Context.FEATURE_ENHANCED_JAVA_ACCESS) {
            return true;
         }

         return super.hasFeature(cx, featureIndex);
      }

      @Override
      protected void observeInstructionCount(Context cx, int instructionCount) {
         Script s = RavenSupport.CURRENT.get();
         if (s == null) {
            s = Script.ASYNC.get();
         }

         if (s != null && s.watchdog != null) {
            s.watchdog.check();
         }
      }

      /**
       * Java 从外面直接调用 JS 函数（Rhino 把 JS 函数转成的 Runnable / Comparator 等接口、new Iface({...})）：
       * 没经过 {@link Script#invoke} 时补上脚本锁、当前脚本和看门狗，出错只报告。
       */
      @Override
      protected Object doTopCall(Callable callable, Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
         Script s = Script.owner(scope);
         if (s == null || s.lock.isHeldByCurrentThread()) {
            return super.doTopCall(callable, cx, scope, thisObj, args);
         }

         Object r = s.guarded("callback", () -> super.doTopCall(callable, cx, scope, thisObj, args));
         return r == Script.FAILED ? Undefined.instance : r;
      }
   }

   static final Wraps WRAPS = new Wraps();
   static final Factory FACTORY = new Factory();
   private static volatile ScriptableObject shared;

   /** 当前线程的 Context；没有就进入一个（调用方负责 {@link Context#exit()}）。 */
   static Context enter() {
      return FACTORY.enterContext();
   }

   @FunctionalInterface
   interface CxBody<T> {
      T run(Context cx);
   }

   /** 在 Context 里执行（已经在 Context 里就直接执行）。 */
   static <T> T with(CxBody<T> body) {
      Context cx = Context.getCurrentContext();
      if (cx != null) {
         return body.run(cx);
      }

      cx = FACTORY.enterContext();
      try {
         return body.run(cx);
      } finally {
         Context.exit();
      }
   }

   /** 公用作用域：没有脚本在跑时建对象 / 数组用（事件参数、HUD 样式的 ctx ...）。 */
   static Scriptable shared() {
      ScriptableObject s = shared;
      if (s == null) {
         synchronized (Js.class) {
            if (shared == null) {
               shared = with(cx -> {
                  ImporterTopLevel top = new ImporterTopLevel(cx);
                  ScriptPrelude.polyfill(cx, top);
                  return top;
               });
            }

            s = shared;
         }
      }

      return s;
   }

   /** 当前脚本的作用域（脚本在跑时），否则公用作用域。 */
   static Scriptable scope() {
      Script s = RavenSupport.CURRENT.get();
      return s != null && s.scope != null ? s.scope : shared();
   }

   // ---------------------------------------------------------------- 函数

   static final class HostFn extends BaseFunction {
      final String name;
      final Fn body;

      HostFn(Scriptable scope, String name, Fn body) {
         this.name = name;
         this.body = body;
         this.setParentScope(scope);
         this.setPrototype(ScriptableObject.getFunctionPrototype(scope));
      }

      @Override
      public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
         return of(this.body.call(new Args(args, thisObj)), scope);
      }

      @Override
      public Scriptable construct(Context cx, Scriptable scope, Object[] args) {
         Object r = this.call(cx, scope, null, args);
         if (r instanceof Scriptable o) {
            return o;
         }

         throw error(this.name + " is not a constructor");
      }

      @Override
      public String getFunctionName() {
         return this.name;
      }

      @Override
      public int getArity() {
         return 0;
      }
   }

   /** 宿主函数（返回值自动转换）。 */
   public static Function fn(String name, Fn body) {
      return new HostFn(scope(), name, body);
   }

   /** 无返回值的宿主函数。 */
   public static Function proc(String name, Proc body) {
      return new HostFn(scope(), name, a -> {
         body.call(a);
         return Undefined.instance;
      });
   }

   /** 在对象上定义一个宿主函数（返回 obj 方便链式）。 */
   public static Scriptable def(Scriptable obj, String name, Fn body) {
      obj.put(name, obj, new HostFn(scope(), name, body));
      return obj;
   }

   public static Scriptable defProc(Scriptable obj, String name, Proc body) {
      obj.put(name, obj, proc(name, body));
      return obj;
   }

   // ---------------------------------------------------------------- 对象 / 数组

   public static Scriptable obj() {
      Scriptable scope = scope();
      NativeObject o = new NativeObject();
      ScriptRuntime.setBuiltinProtoAndParent(o, scope, TopLevel.Builtins.Object);
      return o;
   }

   public static Scriptable arr(List<?> items) {
      Scriptable scope = scope();
      Object[] out = new Object[items.size()];
      for (int i = 0; i < out.length; i++) {
         out[i] = of(items.get(i), scope);
      }

      NativeArray a = new NativeArray(out);
      ScriptRuntime.setBuiltinProtoAndParent(a, scope, TopLevel.Builtins.Array);
      return a;
   }

   public static Scriptable arr(Object... items) {
      return arr(java.util.Arrays.asList(items));
   }

   /** 字符串列表 → JS 数组。 */
   public static Scriptable strings(List<String> items) {
      return arr(items);
   }

   /** obj.key = Java 值（自动转换）。 */
   public static Scriptable set(Scriptable o, String key, Object value) {
      o.put(key, o, of(value, scope()));
      return o;
   }

   public static Scriptable set(Scriptable o, int index, Object value) {
      o.put(index, o, of(value, scope()));
      return o;
   }

   /** obj.key（不存在时 null）。走原型链。 */
   public static Object get(Object o, String key) {
      if (!(o instanceof Scriptable s)) {
         return null;
      }

      Object v = ScriptableObject.getProperty(s, key);
      return v == Scriptable.NOT_FOUND || v instanceof Undefined ? null : v;
   }

   public static Object get(Object o, int index) {
      if (!(o instanceof Scriptable s)) {
         return null;
      }

      Object v = ScriptableObject.getProperty(s, index);
      return v == Scriptable.NOT_FOUND || v instanceof Undefined ? null : v;
   }

   /** 自有属性（不走原型链；读事件处理函数 onXxx 用）。 */
   public static Object own(Object o, String key) {
      if (!(o instanceof Scriptable s) || !s.has(key, s)) {
         return null;
      }

      Object v = s.get(key, s);
      return v == Scriptable.NOT_FOUND || v instanceof Undefined ? null : v;
   }

   /** 自有的可枚举键。 */
   public static List<Object> keys(Object o) {
      List<Object> out = new ArrayList<>();
      if (o instanceof Scriptable s) {
         for (Object id : s.getIds()) {
            out.add(id);
         }
      }

      return out;
   }

   /** JS 数组 / Java 集合 / Java 数组 → 元素列表（null / undefined 为空列表）。 */
   public static List<Object> list(Object v) {
      List<Object> out = new ArrayList<>();
      Object u = v instanceof Wrapper w && !(v instanceof NativeArray) ? w.unwrap() : v;
      if (u instanceof NativeArray a) {
         long n = a.getLength();
         for (int i = 0; i < n; i++) {
            Object x = a.get(i, a);
            out.add(x == Scriptable.NOT_FOUND ? null : x);
         }
      } else if (u instanceof Collection<?> c) {
         out.addAll(c);
      } else if (u != null && u.getClass().isArray()) {
         int n = Array.getLength(u);
         for (int i = 0; i < n; i++) {
            out.add(Array.get(u, i));
         }
      } else if (u instanceof Scriptable s && !(u instanceof Function)) {
         // 类数组对象 {0: .., 1: .., length: n}
         Object len = ScriptableObject.getProperty(s, "length");
         if (len instanceof Number n) {
            for (int i = 0; i < n.intValue(); i++) {
               out.add(get(s, i));
            }
         }
      }

      return out;
   }

   // ---------------------------------------------------------------- 值转换

   /** Java → JS（在当前脚本作用域里）。 */
   public static Object of(Object o) {
      return of(o, scope());
   }

   /**
    * Java → JS：null → null；JS 值原样；数字 / 布尔 / 字符串是原始值；
    * Collection / 原始数组 → JS 数组，Map → JS 对象；其他 Java 对象用 Rhino 的包装（方法、公有字段直接用）。
    */
   public static Object of(Object o, Scriptable scope) {
      if (o == null) {
         return null;
      }

      if (o instanceof Scriptable || o instanceof Undefined || o instanceof String || o instanceof Boolean || o instanceof Double || o instanceof Integer) {
         return o;
      }

      if (o instanceof Number n) {
         return n.doubleValue();
      }

      if (o instanceof Character c) {
         return String.valueOf(c);
      }

      if (o instanceof CharSequence cs) {
         return cs.toString();
      }

      if (o instanceof Collection<?> c) {
         return arr(new ArrayList<>(c));
      }

      if (o instanceof Map<?, ?> m) {
         Scriptable t = obj();
         for (Map.Entry<?, ?> e : m.entrySet()) {
            t.put(String.valueOf(e.getKey()), t, of(e.getValue(), scope));
         }

         return t;
      }

      Class<?> c = o.getClass();
      if (c.isArray() && c.getComponentType().isPrimitive()) {
         int n = Array.getLength(o);
         List<Object> l = new ArrayList<>(n);
         for (int i = 0; i < n; i++) {
            l.add(Array.get(o, i));
         }

         return arr(l);
      }

      return with(cx -> Context.javaToJS(o, scope, cx));
   }

   /** JS → Java：包装解开，undefined → null，整数 → Integer，其他数字 → Double，JS 对象原样返回。 */
   public static Object java(Object v) {
      if (v == null || v instanceof Undefined) {
         return null;
      }

      if (v instanceof Wrapper w && !(v instanceof NativeArray) && !(v instanceof NativeObject)) {
         return w.unwrap();
      }

      if (v instanceof CharSequence cs) {
         return cs.toString();
      }

      if (v instanceof Number n && !(v instanceof Integer)) {
         double d = n.doubleValue();
         if (d == Math.rint(d) && Math.abs(d) <= Integer.MAX_VALUE) {
            return (int)d;
         }

         return d;
      }

      return v;
   }

   /** 取包装里的 Java 对象，类型不对时报 JS 错误（Raven 的 Entity / ItemStack / 包对象也会解开）。 */
   public static <T> T unwrap(Object v, Class<T> type, String what) {
      Object o = v instanceof Wrapper w ? w.unwrap() : v;
      if (type.isInstance(o)) {
         return type.cast(o);
      }

      Object raw = o == null ? null : wtf.moonlight.script.raven.Raven.Access.unwrap(o);
      if (type.isInstance(raw)) {
         return type.cast(raw);
      }

      throw error(what + " expected, got " + typeName(v));
   }

   public static String typeName(Object v) {
      if (v == null) {
         return "null";
      }

      if (v instanceof Undefined) {
         return "undefined";
      }

      if (v instanceof Wrapper w && !(v instanceof NativeArray)) {
         Object o = w.unwrap();
         return o == null ? "null" : o.getClass().getSimpleName();
      }

      if (v instanceof NativeArray) {
         return "array";
      }

      if (v instanceof Function) {
         return "function";
      }

      if (v instanceof Scriptable) {
         return "object";
      }

      if (v instanceof CharSequence) {
         return "string";
      }

      if (v instanceof Number) {
         return "number";
      }

      return v instanceof Boolean ? "boolean" : v.getClass().getSimpleName();
   }

   public static boolean isNil(Object v) {
      return v == null || v instanceof Undefined || v == Scriptable.NOT_FOUND;
   }

   public static boolean isNum(Object v) {
      return v instanceof Number;
   }

   public static boolean isStr(Object v) {
      return v instanceof CharSequence;
   }

   public static boolean isFn(Object v) {
      return v instanceof Function;
   }

   /** 普通 JS 对象 / 数组（不是函数、不是 Java 包装）。 */
   public static boolean isObj(Object v) {
      return v instanceof Scriptable && !(v instanceof Function) && (!(v instanceof Wrapper) || v instanceof NativeArray || v instanceof NativeObject);
   }

   public static boolean isArr(Object v) {
      return v instanceof NativeArray;
   }

   /** Java 对象的包装（NativeJavaObject / Raven 对象）。 */
   public static boolean isJava(Object v) {
      return v instanceof Wrapper && !(v instanceof NativeArray) && !(v instanceof NativeObject);
   }

   /** JS 的真假（0、""、null、undefined、NaN 为假）。 */
   public static boolean truthy(Object v) {
      if (isNil(v)) {
         return false;
      }

      if (v instanceof Boolean b) {
         return b;
      }

      if (v instanceof Wrapper && !(v instanceof Scriptable && isObj(v))) {
         Object u = ((Wrapper)v).unwrap();
         return !(u instanceof Boolean b) || b;
      }

      return Context.toBoolean(v);
   }

   /** 处理函数返回的是不是 false（用来取消事件）。 */
   public static boolean isFalse(Object r) {
      return r instanceof Boolean b && !b;
   }

   public static String str(Object v) {
      if (isNil(v)) {
         return v == null ? "null" : "undefined";
      }

      if (v instanceof CharSequence cs) {
         return cs.toString();
      }

      if (v instanceof Wrapper w && !(v instanceof Scriptable && isObj(v))) {
         return String.valueOf(w.unwrap());
      }

      if (v instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d)) {
         return Long.toString(d.longValue());
      }

      return with(cx -> Context.toString(v));
   }

   public static double num(Object v) {
      if (v instanceof Number n) {
         return n.doubleValue();
      }

      Object u = v instanceof Wrapper w ? w.unwrap() : v;
      if (u instanceof Number n) {
         return n.doubleValue();
      }

      throw error("number expected, got " + typeName(v));
   }

   /** 选项对象字段：o.key 不存在时用默认值。 */
   public static float f(Object o, String k, float def) {
      Object v = get(o, k);
      return v instanceof Number n ? n.floatValue() : def;
   }

   public static double d(Object o, String k, double def) {
      Object v = get(o, k);
      return v instanceof Number n ? n.doubleValue() : def;
   }

   public static int i(Object o, String k, int def) {
      Object v = get(o, k);
      return v instanceof Number n ? (int)n.doubleValue() : def;
   }

   public static boolean b(Object o, String k, boolean def) {
      Object v = get(o, k);
      return isNil(v) ? def : truthy(v);
   }

   public static String s(Object o, String k, String def) {
      Object v = get(o, k);
      return isNil(v) ? def : str(v);
   }

   // ---------------------------------------------------------------- 调用 / 错误

   /** 在 Context 里调用 JS 函数（不加锁、不限时：调用方是 {@link Script#invoke}）。 */
   static Object call(Object fn, Scriptable scope, Object thisObj, Object[] args) {
      if (!(fn instanceof Callable c)) {
         return null;
      }

      Scriptable self = thisObj instanceof Scriptable t ? t : scope;
      Object[] in = new Object[args == null ? 0 : args.length];
      for (int i = 0; i < in.length; i++) {
         in[i] = of(args[i], scope);
      }

      return with(cx -> c.call(cx, scope, self, in));
   }

   /** JS 错误（脚本里可以 try/catch，消息里有文件和行号）。用法：throw Js.error("...")。 */
   public static RuntimeException error(String message) {
      if (Context.getCurrentContext() == null) {
         return new EvaluatorException(message);
      }

      return ScriptRuntime.constructError("Error", message);
   }

   // ---------------------------------------------------------------- 颜色

   /**
    * 颜色：ARGB 整数（0xFFRRGGBB；JS 的 0xFFRRGGBB 是正数，按 32 位截断）、
    * "#RGB" / "#RRGGBB"（不透明）/ "#RRGGBBAA"、[r, g, b, a] 或 {r, g, b, a}（0-255，a 默认 255）、java.awt.Color。
    */
   public static int color(Object v, int def) {
      if (isNil(v)) {
         return def;
      }

      if (v instanceof Number n) {
         return (int)(long)n.doubleValue();
      }

      if (v instanceof CharSequence s) {
         return parseHex(s.toString());
      }

      Object u = v instanceof Wrapper w && !(v instanceof NativeArray) ? w.unwrap() : v;
      if (u instanceof java.awt.Color c) {
         return c.getRGB();
      }

      if (u instanceof Number n) {
         return (int)(long)n.doubleValue();
      }

      if (v instanceof Scriptable) {
         Object r = isNil(get(v, "r")) ? get(v, 0) : get(v, "r");
         Object g = isNil(get(v, "g")) ? get(v, 1) : get(v, "g");
         Object b = isNil(get(v, "b")) ? get(v, 2) : get(v, "b");
         Object al = isNil(get(v, "a")) ? get(v, 3) : get(v, "a");
         return argb(c255(r), c255(g), c255(b), c255(al));
      }

      throw error("color expected, got " + typeName(v));
   }

   private static int c255(Object v) {
      return v instanceof Number n ? (int)n.doubleValue() : 255;
   }

   public static java.awt.Color awt(int argb) {
      return new java.awt.Color(argb, true);
   }

   public static int argb(int r, int g, int b, int a) {
      return clamp255(a) << 24 | clamp255(r) << 16 | clamp255(g) << 8 | clamp255(b);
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

      throw error("bad color string '" + s + "' (use #RRGGBB or #RRGGBBAA)");
   }
}
