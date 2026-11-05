package wtf.moonlight.accessory.pet;

import wtf.moonlight.accessory.pet.Molang.Env;
import wtf.moonlight.accessory.pet.Molang.Node;
import wtf.moonlight.accessory.pet.Molang.Scope;

/**
 * Molang 函数表。角度一律用度。
 * <p>
 * lunar.* 是 Lunar 客户端自己的扩展，没有公开文档；这里的定义按资源里的用法推断（参数范围、调用上下文），
 * 目标是动作自然、数值不越界，而不是逐位复刻：
 * <ul>
 * <li>sigmoid(x, a, b)：两种写法——a &lt; b 时当作 [a, b] 区间的平滑夹取；否则 a = 幅度、b = 陡峭度，a·tanh(x·b / a)。</li>
 * <li>sigmoid_swing(a, b, x)：a·tanh(x·ln b)，b 是略大于 1 的底数。</li>
 * <li>interval(period, len)：生存时间按 period 秒循环，前 len 秒为 1。</li>
 * <li>lopsided_wave(θ, skew)：前快后慢的正弦，sin(θ + skew·cos θ)。</li>
 * <li>movewave_sin / movewave_cos(speed, amp, phase)：随行走距离摆动，amp·sin(距离·speed + phase)，乘“正在移动”的平滑系数。</li>
 * <li>linear_wave(θ, phase)：0..1 的三角波；speed_vibration(amp)：随地速增强的细抖动。</li>
 * <li>smoothclamp(x, lo, hi, k) / smoothmin(a, b, k)：带圆角的夹取 / 取小（k &lt; 0 时取大）。</li>
 * </ul>
 */
final class Functions {
   private Functions() {
   }

   private interface Fn {
      double apply(Env e, double[] a);
   }

   static Node call(String name, Node[] args, Scope scope) {
      if (name.startsWith("q.") && name.contains("_smooth")) {
         return smooth(name, args, scope);
      }

      Fn fn = resolve(name, scope);
      if (fn == null) {
         // 未知函数：参数照常求值（可能带赋值副作用），结果为 0
         return e -> {
            for (Node a : args) {
               a.eval(e);
            }

            return 0.0;
         };
      }

      double[] buf = new double[args.length];
      return e -> {
         for (int i = 0; i < args.length; i++) {
            buf[i] = args[i].eval(e);
         }

         return fn.apply(e, buf);
      };
   }

   private static double arg(double[] a, int i) {
      return i < a.length ? a[i] : 0.0;
   }

   private static double sin(double deg) {
      return Math.sin(Math.toRadians(deg));
   }

   private static double cos(double deg) {
      return Math.cos(Math.toRadians(deg));
   }

   private static Fn resolve(String name, Scope scope) {
      switch (name) {
         case "math.sin":
            return (e, a) -> sin(arg(a, 0));
         case "math.cos":
            return (e, a) -> cos(arg(a, 0));
         case "math.asin":
            return (e, a) -> Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, arg(a, 0)))));
         case "math.acos":
            return (e, a) -> Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, arg(a, 0)))));
         case "math.atan":
            return (e, a) -> Math.toDegrees(Math.atan(arg(a, 0)));
         case "math.atan2":
            return (e, a) -> Math.toDegrees(Math.atan2(arg(a, 0), arg(a, 1)));
         case "math.abs":
            return (e, a) -> Math.abs(arg(a, 0));
         case "math.floor":
            return (e, a) -> Math.floor(arg(a, 0));
         case "math.ceil":
            return (e, a) -> Math.ceil(arg(a, 0));
         case "math.round":
            return (e, a) -> Math.floor(arg(a, 0) + 0.5);
         case "math.trunc":
            return (e, a) -> (double)(long)arg(a, 0);
         case "math.sqrt":
            return (e, a) -> Math.sqrt(Math.max(0.0, arg(a, 0)));
         case "math.exp":
            return (e, a) -> Math.exp(arg(a, 0));
         case "math.ln":
            return (e, a) -> arg(a, 0) > 0.0 ? Math.log(arg(a, 0)) : 0.0;
         case "math.pow":
            return (e, a) -> Math.pow(arg(a, 0), arg(a, 1));
         case "math.mod":
            return (e, a) -> arg(a, 1) == 0.0 ? 0.0 : arg(a, 0) % arg(a, 1);
         case "math.min":
            return (e, a) -> Math.min(arg(a, 0), arg(a, 1));
         case "math.max":
            return (e, a) -> Math.max(arg(a, 0), arg(a, 1));
         case "math.clamp":
            return (e, a) -> Math.max(arg(a, 1), Math.min(arg(a, 2), arg(a, 0)));
         case "math.lerp":
            return (e, a) -> arg(a, 0) + (arg(a, 1) - arg(a, 0)) * arg(a, 2);
         case "math.lerprotate":
            return (e, a) -> {
               double from = arg(a, 0);
               double diff = ((arg(a, 1) - from) % 360.0 + 540.0) % 360.0 - 180.0;
               return from + diff * arg(a, 2);
            };
         case "math.hermite_blend":
            return (e, a) -> {
               double t = arg(a, 0);
               return 3.0 * t * t - 2.0 * t * t * t;
            };
         case "math.sign":
            return (e, a) -> Math.signum(arg(a, 0));
         case "math.random":
            return (e, a) -> arg(a, 0) + e.random.nextDouble() * (arg(a, 1) - arg(a, 0));
         case "math.random_integer":
         case "lunar.random_integer":
            return (e, a) -> {
               long lo = Math.round(Math.min(arg(a, 0), arg(a, 1)));
               long hi = Math.round(Math.max(arg(a, 0), arg(a, 1)));
               return lo + (long)(e.random.nextDouble() * (hi - lo + 1));
            };
         case "math.die_roll":
            return (e, a) -> {
               double sum = 0.0;
               for (int i = 0; i < (int)arg(a, 0); i++) {
                  sum += arg(a, 1) + e.random.nextDouble() * (arg(a, 2) - arg(a, 1));
               }

               return sum;
            };
         case "lunar.sigmoid":
            return (e, a) -> {
               double x = arg(a, 0), p = arg(a, 1), q = arg(a, 2);
               if (p < q) {
                  double mid = (p + q) / 2.0, half = (q - p) / 2.0;
                  return mid + half * Math.tanh((x - mid) / half);
               }

               return p == 0.0 ? 0.0 : p * Math.tanh(x * q / p);
            };
         case "lunar.sigmoid_swing":
            return (e, a) -> arg(a, 0) * Math.tanh(arg(a, 2) * Math.log(Math.max(1.0001, arg(a, 1))));
         case "lunar.smoothclamp":
            return (e, a) -> {
               double k = Math.max(1.0E-4, Math.abs(arg(a, 3)));
               return smax(smin(arg(a, 0), arg(a, 2), k), arg(a, 1), k);
            };
         case "lunar.smoothmin":
            return (e, a) -> arg(a, 2) < 0.0 ? smax(arg(a, 0), arg(a, 1), -arg(a, 2)) : smin(arg(a, 0), arg(a, 1), Math.max(1.0E-4, arg(a, 2)));
         case "lunar.easeinback":
            return (e, a) -> {
               double t = arg(a, 0);
               return t * t * (2.70158 * t - 1.70158);
            };
         case "lunar.linear_wave":
            return (e, a) -> {
               double p = ((arg(a, 0) + arg(a, 1)) / 360.0) % 1.0;
               if (p < 0.0) {
                  p += 1.0;
               }

               return 1.0 - Math.abs(2.0 * p - 1.0);
            };
         case "lunar.lopsided_wave":
            return (e, a) -> {
               double th = arg(a, 0);
               return Math.sin(Math.toRadians(th) + Math.toRadians(arg(a, 1)) * Math.cos(Math.toRadians(th)));
            };
         case "lunar.interval": {
            int life = scope.slot("q.life_time");
            return (e, a) -> {
               double period = arg(a, 0);
               return period <= 0.0 ? 0.0 : e.vars[life] % period < arg(a, 1) ? 1.0 : 0.0;
            };
         }
         case "lunar.movewave_sin":
         case "lunar.movewave_cos": {
            boolean useSin = name.endsWith("sin");
            int dist = scope.slot("c.distance_moved");
            int moving = scope.slot("c.is_moving_smoothed");
            return (e, a) -> {
               double th = e.vars[dist] * arg(a, 0) + arg(a, 2);
               return arg(a, 1) * (useSin ? sin(th) : cos(th)) * e.vars[moving];
            };
         }
         case "lunar.speed_vibration": {
            int speed = scope.slot("q.ground_speed");
            int life = scope.slot("q.life_time");
            return (e, a) -> {
               double k = Math.min(1.0, e.vars[speed] / 8.0);
               return arg(a, 0) * k * Math.sin(e.vars[life] * 97.0) * 10.0;
            };
         }
         case "lunar.set_tick_step_value": {
            int s0 = scope.slot("c.tick_step0");
            int s1 = scope.slot("c.tick_step1");
            int s2 = scope.slot("c.tick_step2");
            int last = scope.hiddenSlot();
            return (e, a) -> {
               if (e.vars[last] != e.tick) {
                  e.vars[last] = e.tick;
                  e.set(s2, e.vars[s1]);
                  e.set(s1, e.vars[s0]);
                  e.set(s0, arg(a, 0));
               }

               return 0.0;
            };
         }
         case "lunar.check_for_nether":
            return slotFn(scope, "c.in_nether");
         case "lunar.check_for_theend":
            return slotFn(scope, "c.in_end");
         case "lunar.check_for_ocean":
            return slotFn(scope, "c.in_ocean");
         case "lunar.check_for_desert":
            return slotFn(scope, "c.in_desert");
         case "lunar.check_for_biome": {
            int biome = scope.slot("c.biome_id");
            return (e, a) -> Math.round(arg(a, 0)) == Math.round(e.vars[biome]) ? 1.0 : 0.0;
         }
         case "lunar.get_light_level":
            return slotFn(scope, "c.light_level");
         default:
            return null;
      }
   }

   private static Fn slotFn(Scope scope, String name) {
      int s = scope.slot(name);
      return (e, a) -> e.vars[s];
   }

   private static double smin(double a, double b, double k) {
      double h = Math.max(0.0, Math.min(1.0, 0.5 + 0.5 * (b - a) / k));
      return b + (a - b) * h - k * h * (1.0 - h);
   }

   private static double smax(double a, double b, double k) {
      return -smin(-a, -b, k);
   }

   /**
    * q.&lt;查询&gt;_smooth[_&lt;缓动&gt;](秒)：以给定时长平滑地追随查询值。
    * 布尔查询（is_*）按线性进度走完 0→1 再套缓动；连续值用指数逼近。状态存在隐藏槽位里，每个实例独立。
    */
   private static Node smooth(String name, Node[] args, Scope scope) {
      String rest = name.substring(2);
      int idx = rest.indexOf("_smooth");
      String base = rest.substring(0, idx);
      String tail = rest.substring(idx + "_smooth".length());
      int easing = tail.startsWith("_") ? Easing.id(tail.substring(1)) : Easing.LINEAR;
      int src = scope.slot("q." + base);
      int state = scope.hiddenSlot();
      int init = scope.hiddenSlot();
      boolean bool = base.startsWith("is_");
      Node duration = args.length > 0 ? args[0] : Molang.constant(0.2);
      return e -> {
         double target = bool ? (Molang.truthy(e.vars[src]) ? 1.0 : 0.0) : e.vars[src];
         double d = Math.max(1.0E-3, duration.eval(e));
         if (e.vars[init] == 0.0) {
            e.vars[init] = 1.0;
            e.vars[state] = target;
         }

         double cur = e.vars[state];
         if (bool) {
            double step = e.dt / d;
            cur = target > cur ? Math.min(target, cur + step) : Math.max(target, cur - step);
            e.vars[state] = cur;
            return Easing.apply(easing, cur, Double.NaN);
         }

         cur += (target - cur) * (1.0 - Math.exp(-e.dt * 3.0 / d));
         e.vars[state] = cur;
         return cur;
      };
   }
}
