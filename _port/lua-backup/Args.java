package wtf.moonlight.script;

import org.mozilla.javascript.Function;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.Undefined;

/**
 * 宿主函数的参数。下标从 1 开始（和原来的 Lua Varargs 一样，移植时不用改数字）。
 * 缺省的参数是 undefined；{@link #nil} 把 null 和 undefined 都当成"没传"。
 */
public final class Args {
   final Object[] args;
   /** 调用时的 this（m.slider(...) 里的 m）；没有时为 null。 */
   public final Scriptable self;

   Args(Object[] args, Scriptable self) {
      this.args = args == null ? new Object[0] : args;
      this.self = self;
   }

   public int n() {
      return this.args.length;
   }

   /** 第 i 个参数（从 1 开始），没有时 undefined。 */
   public Object arg(int i) {
      return i >= 1 && i <= this.args.length ? this.args[i - 1] : Undefined.instance;
   }

   public Object arg1() {
      return this.arg(1);
   }

   /** 从第 from 个开始的参数。 */
   public Args sub(int from) {
      if (from <= 1) {
         return this;
      }

      int n = Math.max(0, this.args.length - from + 1);
      Object[] out = new Object[n];
      System.arraycopy(this.args, from - 1, out, 0, n);
      return new Args(out, this.self);
   }

   public Object[] raw() {
      return this.args.clone();
   }

   public boolean nil(int i) {
      return Js.isNil(this.arg(i));
   }

   public boolean isNum(int i) {
      return this.arg(i) instanceof Number;
   }

   public boolean isStr(int i) {
      return this.arg(i) instanceof CharSequence;
   }

   public boolean isFn(int i) {
      return this.arg(i) instanceof Function;
   }

   /** 普通 JS 对象 / 数组（选项对象）。 */
   public boolean isObj(int i) {
      return Js.isObj(this.arg(i));
   }

   public boolean isJava(int i) {
      return Js.isJava(this.arg(i));
   }

   public float f(int i, float def) {
      Object v = this.arg(i);
      return v instanceof Number n ? n.floatValue() : def;
   }

   public double d(int i, double def) {
      Object v = this.arg(i);
      return v instanceof Number n ? n.doubleValue() : def;
   }

   public int i(int i, int def) {
      Object v = this.arg(i);
      return v instanceof Number n ? (int)(long)n.doubleValue() : def;
   }

   public long l(int i, long def) {
      Object v = this.arg(i);
      return v instanceof Number n ? (long)n.doubleValue() : def;
   }

   /** 布尔（JS 真假）；没传时用默认值。 */
   public boolean b(int i, boolean def) {
      Object v = this.arg(i);
      return Js.isNil(v) ? def : Js.truthy(v);
   }

   public String s(int i, String def) {
      Object v = this.arg(i);
      return Js.isNil(v) ? def : Js.str(v);
   }

   // ---------------------------------------------------------------- 必填（类型不对报 JS 错误）

   public String str(int i) {
      Object v = this.arg(i);
      if (Js.isNil(v)) {
         throw Js.error("bad argument #" + i + ": string expected, got " + Js.typeName(v));
      }

      return Js.str(v);
   }

   public double num(int i) {
      Object v = this.arg(i);
      if (!(v instanceof Number n)) {
         throw Js.error("bad argument #" + i + ": number expected, got " + Js.typeName(v));
      }

      return n.doubleValue();
   }

   public int integer(int i) {
      return (int)(long)this.num(i);
   }

   public Function fn(int i) {
      Object v = this.arg(i);
      if (!(v instanceof Function f)) {
         throw Js.error("bad argument #" + i + ": function expected, got " + Js.typeName(v));
      }

      return f;
   }

   /** 选项对象 / 数组。 */
   public Scriptable obj(int i) {
      Object v = this.arg(i);
      if (!Js.isObj(v)) {
         throw Js.error("bad argument #" + i + ": object expected, got " + Js.typeName(v));
      }

      return (Scriptable)v;
   }

   /** 第 i 个参数里的 Java 对象（Raven 包装会解开）。 */
   public <T> T java(int i, Class<T> type, String what) {
      return Js.unwrap(this.arg(i), type, what);
   }

   /** 第 i 个参数转成 Java 值（{@link Js#java}）。 */
   public Object java(int i) {
      return Js.java(this.arg(i));
   }

   public int color(int i, int def) {
      return Js.color(this.arg(i), def);
   }
}
