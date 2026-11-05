package wtf.moonlight.accessory.pet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import wtf.moonlight.accessory.AccessoryAssets;

/**
 * Lunar 宠物动画用到的 Molang 子集：语句序列、return、{} 块、赋值、三元 / 二元 ?、??、逻辑 / 比较 / 四则运算，
 * math.* 与 Lunar 扩展的 lunar.* 函数，以及 q.xxx_smooth[_缓动](时长) 这类平滑查询。
 * <p>
 * 编译成节点树，变量在编译期解析成槽位（{@link Scope}），每个宠物实例一份 {@link Env}。
 * 名字不区分大小写；query./variable./temp./context. 统一成 q./v./t./c.，没有前缀的裸名字当临时变量。
 * 未知查询读 0，未知函数返回 0；编译失败的表达式按常量 0 处理并记一次日志。
 */
public final class Molang {
   private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
   public static final Node ZERO = e -> 0.0;

   private Molang() {
   }

   @FunctionalInterface
   public interface Node {
      double eval(Env e);
   }

   /** 名字 → 槽位。一个宠物定义共享一个 Scope；隐藏槽位保存平滑查询等调用点的内部状态。 */
   public static final class Scope {
      private final Map<String, Integer> slots = new HashMap<>();
      private int hidden;

      public int slot(String name) {
         Integer s = this.slots.get(name);
         if (s == null) {
            s = this.slots.size();
            this.slots.put(name, s);
         }

         return s;
      }

      int hiddenSlot() {
         return this.slot("#" + this.hidden++);
      }

      public int size() {
         return this.slots.size();
      }
   }

   /** 一个宠物实例的运行时状态。 */
   public static final class Env {
      public final double[] vars;
      public final boolean[] defined;
      /** 距上次求值的秒数（平滑查询用）。 */
      public double dt;
      /** 当前游戏 tick（lunar.set_tick_step_value 用来判断“新的一 tick”）。 */
      public long tick;
      public final Random random = new Random();
      boolean returned;
      double returnValue;

      public Env(Scope scope) {
         this.vars = new double[scope.size()];
         this.defined = new boolean[scope.size()];
      }

      public void set(int slot, double v) {
         this.vars[slot] = v;
         this.defined[slot] = true;
      }
   }

   /** 求值一个顶层表达式（含 return）。 */
   public static double run(Node n, Env e) {
      e.returned = false;
      double v = n.eval(e);
      if (e.returned) {
         v = e.returnValue;
         e.returned = false;
      }

      return Double.isNaN(v) || Double.isInfinite(v) ? 0.0 : v;
   }

   public static Node constant(double v) {
      return e -> v;
   }

   public static Node compile(String src, Scope scope) {
      if (src == null) {
         return ZERO;
      }

      String trimmed = src.trim();
      if (trimmed.isEmpty()) {
         return ZERO;
      }

      try {
         return constant(Double.parseDouble(trimmed));
      } catch (NumberFormatException ignored) {
      }

      try {
         Parser p = new Parser(trimmed, scope);
         Node n = p.sequence(false);
         p.ws();
         if (p.pos < p.s.length()) {
            throw p.error("unexpected '" + p.s.charAt(p.pos) + "'");
         }

         return n;
      } catch (RuntimeException ex) {
         if (WARNED.size() < 64 && WARNED.add(trimmed)) {
            AccessoryAssets.LOG.warn("[Accessories] molang: {} in \"{}\"", ex.getMessage(), trimmed.length() > 160 ? trimmed.substring(0, 160) + "…" : trimmed);
         }

         return ZERO;
      }
   }

   static boolean truthy(double v) {
      return v != 0.0 && !Double.isNaN(v);
   }

   // ================================================================ 节点

   private record Var(int slot) implements Node {
      @Override
      public double eval(Env e) {
         return e.vars[this.slot];
      }
   }

   private static Node seq(List<Node> list, boolean block) {
      Node[] arr = list.toArray(new Node[0]);
      return e -> {
         double last = 0.0;
         for (Node n : arr) {
            last = n.eval(e);
            if (e.returned) {
               return e.returnValue;
            }
         }

         // 块（{}）的值为 0；顶层序列的值 = 最后一条语句（Lunar 的写法里常省略 return）
         return block ? 0.0 : last;
      };
   }

   // ================================================================ 解析

   private static final class Parser {
      final String s;
      final Scope scope;
      int pos;

      Parser(String s, Scope scope) {
         this.s = s;
         this.scope = scope;
      }

      RuntimeException error(String msg) {
         return new IllegalArgumentException(msg + " at " + this.pos);
      }

      void ws() {
         while (this.pos < this.s.length() && Character.isWhitespace(this.s.charAt(this.pos))) {
            this.pos++;
         }
      }

      boolean peek(char c) {
         this.ws();
         return this.pos < this.s.length() && this.s.charAt(this.pos) == c;
      }

      boolean peekAt(int off, char c) {
         return this.pos + off < this.s.length() && this.s.charAt(this.pos + off) == c;
      }

      boolean take(char c) {
         if (this.peek(c)) {
            this.pos++;
            return true;
         }

         return false;
      }

      boolean take(String t) {
         this.ws();
         if (this.s.startsWith(t, this.pos)) {
            this.pos += t.length();
            return true;
         }

         return false;
      }

      void expect(char c) {
         if (!this.take(c)) {
            throw this.error("expected '" + c + "'");
         }
      }

      boolean atEnd(boolean block) {
         this.ws();
         return this.pos >= this.s.length() || block && this.s.charAt(this.pos) == '}';
      }

      Node sequence(boolean block) {
         List<Node> list = new ArrayList<>();
         while (!this.atEnd(block)) {
            if (this.take(';')) {
               continue;
            }

            int start = this.pos;
            list.add(this.statement());
            if (!this.take(';') && this.pos == start) {
               throw this.error("stuck");
            }
         }

         return list.size() == 1 && !block ? list.get(0) : seq(list, block);
      }

      boolean keyword(String k) {
         this.ws();
         if (this.s.regionMatches(true, this.pos, k, 0, k.length())) {
            int end = this.pos + k.length();
            if (end >= this.s.length() || !identChar(this.s.charAt(end))) {
               this.pos = end;
               return true;
            }
         }

         return false;
      }

      Node statement() {
         if (this.keyword("return")) {
            Node v = this.atEnd(true) || this.peek(';') ? ZERO : this.assignment();
            return e -> {
               double r = v.eval(e);
               if (!e.returned) {
                  e.returned = true;
                  e.returnValue = r;
               }

               return r;
            };
         }

         if (this.keyword("break") || this.keyword("continue")) {
            return ZERO;
         }

         return this.assignment();
      }

      Node assignment() {
         Node lhs = this.conditional();
         if (this.peek('=') && !this.peekAt(1, '=')) {
            if (!(lhs instanceof Var v)) {
               throw this.error("cannot assign");
            }

            this.pos++;
            Node rhs = this.assignment();
            int slot = v.slot();
            return e -> {
               double r = rhs.eval(e);
               e.set(slot, r);
               return r;
            };
         }

         return lhs;
      }

      Node conditional() {
         Node c = this.coalesce();
         if (this.peek('?') && !this.peekAt(1, '?')) {
            this.pos++;
            Node a = this.assignment();
            Node b = this.take(':') ? this.assignment() : ZERO;
            return e -> truthy(c.eval(e)) ? a.eval(e) : b.eval(e);
         }

         return c;
      }

      Node coalesce() {
         Node l = this.or();
         while (this.take("??")) {
            Node r = this.or();
            Node left = l;
            if (left instanceof Var v) {
               int slot = v.slot();
               l = e -> e.defined[slot] ? e.vars[slot] : r.eval(e);
            } else {
               l = left;
            }
         }

         return l;
      }

      Node or() {
         Node l = this.and();
         while (this.take("||")) {
            Node a = l, b = this.and();
            l = e -> truthy(a.eval(e)) || truthy(b.eval(e)) ? 1.0 : 0.0;
         }

         return l;
      }

      Node and() {
         Node l = this.equality();
         while (this.take("&&")) {
            Node a = l, b = this.equality();
            l = e -> truthy(a.eval(e)) && truthy(b.eval(e)) ? 1.0 : 0.0;
         }

         return l;
      }

      Node equality() {
         Node l = this.relational();
         while (true) {
            Node a = l;
            if (this.take("==")) {
               Node b = this.relational();
               l = e -> Math.abs(a.eval(e) - b.eval(e)) < 1.0E-9 ? 1.0 : 0.0;
            } else if (this.take("!=")) {
               Node b = this.relational();
               l = e -> Math.abs(a.eval(e) - b.eval(e)) >= 1.0E-9 ? 1.0 : 0.0;
            } else {
               return l;
            }
         }
      }

      Node relational() {
         Node l = this.additive();
         while (true) {
            Node a = l;
            if (this.take("<=")) {
               Node b = this.additive();
               l = e -> a.eval(e) <= b.eval(e) ? 1.0 : 0.0;
            } else if (this.take(">=")) {
               Node b = this.additive();
               l = e -> a.eval(e) >= b.eval(e) ? 1.0 : 0.0;
            } else if (this.take('<')) {
               Node b = this.additive();
               l = e -> a.eval(e) < b.eval(e) ? 1.0 : 0.0;
            } else if (this.take('>')) {
               Node b = this.additive();
               l = e -> a.eval(e) > b.eval(e) ? 1.0 : 0.0;
            } else {
               return l;
            }
         }
      }

      Node additive() {
         Node l = this.multiplicative();
         while (true) {
            Node a = l;
            if (this.take('+')) {
               Node b = this.multiplicative();
               l = e -> a.eval(e) + b.eval(e);
            } else if (this.peek('-')) {
               this.pos++;
               Node b = this.multiplicative();
               l = e -> a.eval(e) - b.eval(e);
            } else {
               return l;
            }
         }
      }

      Node multiplicative() {
         Node l = this.unary();
         while (true) {
            Node a = l;
            if (this.take('*')) {
               Node b = this.unary();
               l = e -> a.eval(e) * b.eval(e);
            } else if (this.take('/')) {
               Node b = this.unary();
               l = e -> {
                  double d = b.eval(e);
                  return d == 0.0 ? 0.0 : a.eval(e) / d;
               };
            } else {
               return l;
            }
         }
      }

      Node unary() {
         if (this.take('-')) {
            Node n = this.unary();
            return e -> -n.eval(e);
         } else if (this.peek('!') && !this.peekAt(1, '=')) {
            this.pos++;
            Node n = this.unary();
            return e -> truthy(n.eval(e)) ? 0.0 : 1.0;
         } else if (this.take('+')) {
            return this.unary();
         }

         return this.primary();
      }

      Node primary() {
         this.ws();
         if (this.pos >= this.s.length()) {
            throw this.error("unexpected end");
         }

         char c = this.s.charAt(this.pos);
         if (c == '(') {
            this.pos++;
            Node n = this.assignment();
            // 括号里偶尔出现多条语句，按序列处理
            if (this.take(';')) {
               List<Node> list = new ArrayList<>();
               list.add(n);
               while (!this.peek(')')) {
                  if (!this.take(';')) {
                     list.add(this.statement());
                  }
               }

               n = seq(list, false);
            }

            this.expect(')');
            return n;
         } else if (c == '{') {
            this.pos++;
            Node n = this.sequence(true);
            this.expect('}');
            return n;
         } else if (Character.isDigit(c) || c == '.') {
            return constant(this.number());
         } else if (c == '\'') {
            int end = this.s.indexOf('\'', this.pos + 1);
            this.pos = end < 0 ? this.s.length() : end + 1;
            return ZERO;
         } else if (identStart(c)) {
            String name = this.identifier();
            if (this.peek('(')) {
               this.pos++;
               List<Node> args = new ArrayList<>();
               if (!this.take(')')) {
                  do {
                     args.add(this.assignment());
                  } while (this.take(','));
                  this.expect(')');
               }

               return Functions.call(canon(name), args.toArray(new Node[0]), this.scope);
            }

            return this.variable(canon(name));
         }

         throw this.error("unexpected '" + c + "'");
      }

      double number() {
         int start = this.pos;
         while (this.pos < this.s.length()) {
            char c = this.s.charAt(this.pos);
            boolean exp = (c == '-' || c == '+') && this.pos > start && (this.s.charAt(this.pos - 1) == 'e' || this.s.charAt(this.pos - 1) == 'E');
            if (!Character.isDigit(c) && c != '.' && c != 'e' && c != 'E' && !exp) {
               break;
            }

            this.pos++;
         }

         double v;
         try {
            v = Double.parseDouble(this.s.substring(start, this.pos));
         } catch (NumberFormatException ex) {
            throw this.error("bad number");
         }

         if (this.pos < this.s.length() && (this.s.charAt(this.pos) == 'f' || this.s.charAt(this.pos) == 'F')) {
            this.pos++;
         }

         return v;
      }

      String identifier() {
         int start = this.pos;
         while (this.pos < this.s.length() && (identChar(this.s.charAt(this.pos)) || this.s.charAt(this.pos) == '.')) {
            this.pos++;
         }

         return this.s.substring(start, this.pos);
      }

      Node variable(String name) {
         return switch (name) {
            case "t.true" -> constant(1.0);
            case "t.false" -> ZERO;
            case "math.pi" -> constant(Math.PI);
            default -> new Var(this.scope.slot(name));
         };
      }
   }

   static boolean identStart(char c) {
      return Character.isLetter(c) || c == '_';
   }

   static boolean identChar(char c) {
      return Character.isLetterOrDigit(c) || c == '_';
   }

   /** 统一前缀并转小写。 */
   static String canon(String name) {
      String n = name.toLowerCase();
      if (n.startsWith("query.")) {
         n = "q." + n.substring(6);
      } else if (n.startsWith("variable.")) {
         n = "v." + n.substring(9);
      } else if (n.startsWith("temp.")) {
         n = "t." + n.substring(5);
      } else if (n.startsWith("context.")) {
         n = "c." + n.substring(8);
      }

      if (n.indexOf('.') < 0) {
         n = "t." + n;
      }

      return n;
   }
}
