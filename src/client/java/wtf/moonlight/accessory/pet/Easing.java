package wtf.moonlight.accessory.pet;

/** 关键帧 / 状态过渡用的缓动函数（Penner 标准曲线），t ∈ [0,1]。 */
public final class Easing {
   public static final int LINEAR = 0;
   public static final int STEP = 1;
   private static final String[] FAMILIES = {"sine", "quad", "cubic", "quart", "quint", "expo", "circ", "back", "elastic", "bounce"};

   private Easing() {
   }

   /** 名字 → id：0 线性，1 阶跃，其余 = 2 + family*3 + (in=0, out=1, inout=2)。未知按线性。 */
   public static int id(String name) {
      if (name == null) {
         return LINEAR;
      }

      String n = name.toLowerCase();
      if (n.equals("step")) {
         return STEP;
      }

      int mode;
      String rest;
      if (n.startsWith("easeinout")) {
         mode = 2;
         rest = n.substring(9);
      } else if (n.startsWith("easein")) {
         mode = 0;
         rest = n.substring(6);
      } else if (n.startsWith("easeout")) {
         mode = 1;
         rest = n.substring(7);
      } else {
         return LINEAR;
      }

      for (int i = 0; i < FAMILIES.length; i++) {
         if (FAMILIES[i].equals(rest)) {
            return 2 + i * 3 + mode;
         }
      }

      return LINEAR;
   }

   /** arg：back 的回弹量 / elastic 的弹性（NaN = 默认）。 */
   public static double apply(int id, double t, double arg) {
      t = Math.max(0.0, Math.min(1.0, t));
      if (id == LINEAR) {
         return t;
      } else if (id == STEP) {
         return t >= 1.0 ? 1.0 : 0.0;
      }

      int family = (id - 2) / 3;
      int mode = (id - 2) % 3;
      return switch (mode) {
         case 0 -> in(family, t, arg);
         case 1 -> 1.0 - in(family, 1.0 - t, arg);
         default -> t < 0.5 ? in(family, t * 2.0, arg) / 2.0 : 1.0 - in(family, (1.0 - t) * 2.0, arg) / 2.0;
      };
   }

   private static double in(int family, double t, double arg) {
      return switch (family) {
         case 0 -> 1.0 - Math.cos(t * Math.PI / 2.0);
         case 1 -> t * t;
         case 2 -> t * t * t;
         case 3 -> t * t * t * t;
         case 4 -> t * t * t * t * t;
         case 5 -> t == 0.0 ? 0.0 : Math.pow(2.0, 10.0 * t - 10.0);
         case 6 -> 1.0 - Math.sqrt(Math.max(0.0, 1.0 - t * t));
         case 7 -> {
            double s = Double.isNaN(arg) ? 1.70158 : arg;
            yield t * t * ((s + 1.0) * t - s);
         }
         case 8 -> {
            if (t == 0.0 || t == 1.0) {
               yield t;
            }

            // 标准 easeInElastic（周期 1/3），bounciness 越大振荡越密
            double c4 = 2.0 * Math.PI / 3.0 * (Double.isNaN(arg) ? 1.0 : Math.max(0.1, arg));
            yield -Math.pow(2.0, 10.0 * t - 10.0) * Math.sin((t * 10.0 - 10.75) * c4);
         }
         default -> 1.0 - bounceOut(1.0 - t);
      };
   }

   private static double bounceOut(double t) {
      double n = 7.5625;
      double d = 2.75;
      if (t < 1.0 / d) {
         return n * t * t;
      } else if (t < 2.0 / d) {
         t -= 1.5 / d;
         return n * t * t + 0.75;
      } else if (t < 2.5 / d) {
         t -= 2.25 / d;
         return n * t * t + 0.9375;
      } else {
         t -= 2.625 / d;
         return n * t * t + 0.984375;
      }
   }
}
