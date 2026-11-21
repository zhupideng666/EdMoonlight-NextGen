package wtf.moonlight.script;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.mozilla.javascript.Scriptable;

/** util.*（数学、缓动、动画、字符串、哈希、脚本目录下的文件）和 json.*。 */
final class ScriptUtilLib {
   private ScriptUtilLib() {
   }

   static double ease(String name, double t) {
      double x = Math.max(0.0, Math.min(1.0, t));
      return switch (name) {
         case "inQuad" -> x * x;
         case "outQuad" -> 1 - (1 - x) * (1 - x);
         case "inOutQuad" -> x < 0.5 ? 2 * x * x : 1 - Math.pow(-2 * x + 2, 2) / 2;
         case "inCubic" -> x * x * x;
         case "outCubic" -> 1 - Math.pow(1 - x, 3);
         case "inOutCubic" -> x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
         case "outQuint" -> 1 - Math.pow(1 - x, 5);
         case "outExpo" -> x == 1 ? 1 : 1 - Math.pow(2, -10 * x);
         case "outBack" -> 1 + 2.70158 * Math.pow(x - 1, 3) + 1.70158 * Math.pow(x - 1, 2);
         case "outElastic" -> x == 0 || x == 1 ? x : Math.pow(2, -10 * x) * Math.sin((x * 10 - 0.75) * (2 * Math.PI / 3)) + 1;
         case "outBounce" -> bounce(x);
         case "outSine" -> Math.sin(x * Math.PI / 2);
         case "inOutSine" -> -(Math.cos(Math.PI * x) - 1) / 2;
         default -> x;
      };
   }

   private static double bounce(double x) {
      double n = 7.5625, d = 2.75;
      if (x < 1 / d) {
         return n * x * x;
      } else if (x < 2 / d) {
         return n * (x -= 1.5 / d) * x + 0.75;
      } else if (x < 2.5 / d) {
         return n * (x -= 2.25 / d) * x + 0.9375;
      }

      return n * (x -= 2.625 / d) * x + 0.984375;
   }

   private static File file(Script script, String path) {
      File f = new File(path);
      return f.isAbsolute() || script.dir == null ? f : new File(script.dir, path);
   }

   private static String hash(String algo, String s) {
      try {
         byte[] d = MessageDigest.getInstance(algo).digest(s.getBytes(StandardCharsets.UTF_8));
         StringBuilder sb = new StringBuilder();
         for (byte b : d) {
            sb.append(String.format("%02x", b));
         }

         return sb.toString();
      } catch (Exception e) {
         throw Js.error(e.toString());
      }
   }

   static Scriptable create(Script script) {
      Scriptable t = Js.obj();
      Map<String, double[]> anims = new HashMap<>();
      Js.def(t, "lerp", a -> a.d(1, 0) + (a.d(2, 0) - a.d(1, 0)) * a.d(3, 0));
      Js.def(t, "clamp", a -> Math.max(a.d(2, 0), Math.min(a.d(3, 1), a.d(1, 0))));
      // approach(current, target, maxStep)：每次最多走 maxStep
      Js.def(t, "approach", a -> {
         double c = a.d(1, 0), g = a.d(2, 0), s = Math.abs(a.d(3, 1));
         return c < g ? Math.min(g, c + s) : Math.max(g, c - s);
      });
      // anim(key, target, speed=10, [start])：按真实时间平滑逼近 target，和帧率无关；key 区分不同的动画
      Js.def(t, "anim", a -> {
         String key = a.str(1);
         double target = a.d(2, 0), speed = a.d(3, 10);
         long now = System.nanoTime();
         double[] st = anims.get(key);
         if (st == null) {
            st = new double[]{a.d(4, target), now};
            anims.put(key, st);
         }

         double dt = Math.min(0.25, (now - st[1]) / 1.0E9);
         st[1] = now;
         st[0] += (target - st[0]) * (1.0 - Math.exp(-speed * dt));
         if (Math.abs(target - st[0]) < 1.0E-4) {
            st[0] = target;
         }

         return st[0];
      });
      Js.def(t, "ease", a -> ease(a.s(1, "linear"), a.d(2, 0)));
      Js.def(t, "round", a -> {
         double p = Math.pow(10, a.i(2, 0));
         return Math.round(a.d(1, 0) * p) / p;
      });
      Js.def(t, "random", a -> a.d(1, 0) + ThreadLocalRandom.current().nextDouble() * (a.d(2, 1) - a.d(1, 0)));
      Js.def(t, "randomInt", a -> ThreadLocalRandom.current().nextInt(a.i(1, 0), a.i(2, 1) + 1));
      Js.def(t, "wrapDegrees", a -> net.minecraft.util.Mth.wrapDegrees(a.d(1, 0)));
      Js.def(t, "stripColor", a -> a.str(1).replaceAll("(?i)§[0-9A-FK-OR]", ""));
      // formatTime(ms) -> "m:ss"（超过一小时 "h:mm:ss"）
      Js.def(t, "formatTime", a -> {
         long s = Math.max(0L, (long)(a.d(1, 0) / 1000.0));
         return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
      });
      // split(str, sep)：按普通字符串切（不是模式）
      Js.def(t, "split", a -> {
         String s = a.str(1), sep = a.s(2, " ");
         List<String> parts = new ArrayList<>();
         int i = 0, j;
         while (!sep.isEmpty() && (j = s.indexOf(sep, i)) >= 0) {
            parts.add(s.substring(i, j));
            i = j + sep.length();
         }

         parts.add(s.substring(i));
         return Js.strings(parts);
      });
      Js.def(t, "trim", a -> a.str(1).trim());
      Js.def(t, "startsWith", a -> a.str(1).startsWith(a.str(2)));
      Js.def(t, "endsWith", a -> a.str(1).endsWith(a.str(2)));
      Js.def(t, "contains", a -> a.str(1).contains(a.str(2)));
      Js.def(t, "base64", a -> Base64.getEncoder().encodeToString(a.str(1).getBytes(StandardCharsets.UTF_8)));
      Js.def(t, "unbase64", a -> new String(Base64.getDecoder().decode(a.str(1)), StandardCharsets.UTF_8));
      Js.def(t, "md5", a -> hash("MD5", a.str(1)));
      Js.def(t, "sha256", a -> hash("SHA-256", a.str(1)));
      Js.def(t, "uuid", a -> UUID.randomUUID().toString());
      // 文件：相对路径相对于脚本所在目录
      Js.def(t, "readFile", a -> {
         File f = file(script, a.str(1));
         try {
            return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
         } catch (Exception e) {
            throw Js.error(e.toString());
         }
      });
      Js.defProc(t, "writeFile", a -> {
         File f = file(script, a.str(1));
         try {
            if (f.getParentFile() != null) {
               f.getParentFile().mkdirs();
            }

            byte[] data = a.str(2).getBytes(StandardCharsets.UTF_8);
            if (a.b(3, false)) {
               Files.write(f.toPath(), data, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } else {
               Files.write(f.toPath(), data);
            }
         } catch (Exception e) {
            throw Js.error(e.toString());
         }
      });
      Js.def(t, "exists", a -> file(script, a.str(1)).exists());
      Js.def(t, "listFiles", a -> {
         File[] fs = file(script, a.s(1, ".")).listFiles();
         List<String> names = new ArrayList<>();
         if (fs != null) {
            for (File f : fs) {
               names.add(f.getName() + (f.isDirectory() ? "/" : ""));
            }
         }

         names.sort(String::compareTo);
         return Js.strings(names);
      });
      return t;
   }

   static Scriptable json() {
      Scriptable t = Js.obj();
      Js.def(t, "encode", a -> ScriptJson.encode(a.arg1(), a.b(2, false)));
      Js.def(t, "decode", a -> ScriptJson.decode(a.str(1)));
      return t;
   }
}
