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
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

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
         throw new LuaError(e.toString());
      }
   }

   static LuaTable create(Script script) {
      LuaTable t = new LuaTable();
      Map<String, double[]> anims = new HashMap<>();
      t.set("lerp", Lua.fn("lerp", a -> LuaValue.valueOf(Lua.d(a, 1, 0) + (Lua.d(a, 2, 0) - Lua.d(a, 1, 0)) * Lua.d(a, 3, 0))));
      t.set("clamp", Lua.fn("clamp", a -> LuaValue.valueOf(Math.max(Lua.d(a, 2, 0), Math.min(Lua.d(a, 3, 1), Lua.d(a, 1, 0))))));
      // approach(current, target, maxStep)：每次最多走 maxStep
      t.set("approach", Lua.fn("approach", a -> {
         double c = Lua.d(a, 1, 0), g = Lua.d(a, 2, 0), s = Math.abs(Lua.d(a, 3, 1));
         return LuaValue.valueOf(c < g ? Math.min(g, c + s) : Math.max(g, c - s));
      }));
      // anim(key, target, speed=10, [start])：按真实时间平滑逼近 target，和帧率无关；key 区分不同的动画
      t.set("anim", Lua.fn("anim", a -> {
         String key = a.checkjstring(1);
         double target = Lua.d(a, 2, 0), speed = Lua.d(a, 3, 10);
         long now = System.nanoTime();
         double[] st = anims.get(key);
         if (st == null) {
            st = new double[]{Lua.d(a, 4, target), now};
            anims.put(key, st);
         }

         double dt = Math.min(0.25, (now - st[1]) / 1.0E9);
         st[1] = now;
         st[0] += (target - st[0]) * (1.0 - Math.exp(-speed * dt));
         if (Math.abs(target - st[0]) < 1.0E-4) {
            st[0] = target;
         }

         return LuaValue.valueOf(st[0]);
      }));
      t.set("ease", Lua.fn("ease", a -> LuaValue.valueOf(ease(Lua.s(a, 1, "linear"), Lua.d(a, 2, 0)))));
      t.set("round", Lua.fn("round", a -> {
         double p = Math.pow(10, Lua.i(a, 2, 0));
         return LuaValue.valueOf(Math.round(Lua.d(a, 1, 0) * p) / p);
      }));
      t.set("random", Lua.fn("random", a -> LuaValue.valueOf(Lua.d(a, 1, 0) + ThreadLocalRandom.current().nextDouble() * (Lua.d(a, 2, 1) - Lua.d(a, 1, 0)))));
      t.set("randomInt", Lua.fn("randomInt", a -> LuaValue.valueOf(ThreadLocalRandom.current().nextInt(Lua.i(a, 1, 0), Lua.i(a, 2, 1) + 1))));
      t.set("wrapDegrees", Lua.fn("wrapDegrees", a -> LuaValue.valueOf(net.minecraft.util.MathHelper.wrapAngleTo180_double(Lua.d(a, 1, 0)))));
      t.set("stripColor", Lua.fn("stripColor", a -> LuaValue.valueOf(a.checkjstring(1).replaceAll("(?i)§[0-9A-FK-OR]", ""))));
      // formatTime(ms) -> "m:ss"（超过一小时 "h:mm:ss"）
      t.set("formatTime", Lua.fn("formatTime", a -> {
         long s = Math.max(0L, (long)(Lua.d(a, 1, 0) / 1000.0));
         return LuaValue.valueOf(s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60));
      }));
      // split(str, sep)：按普通字符串切（不是模式）
      t.set("split", Lua.fn("split", a -> {
         String s = a.checkjstring(1), sep = Lua.s(a, 2, " ");
         List<String> parts = new ArrayList<>();
         int i = 0, j;
         while (!sep.isEmpty() && (j = s.indexOf(sep, i)) >= 0) {
            parts.add(s.substring(i, j));
            i = j + sep.length();
         }

         parts.add(s.substring(i));
         return Lua.strings(parts);
      }));
      t.set("trim", Lua.fn("trim", a -> LuaValue.valueOf(a.checkjstring(1).trim())));
      t.set("startsWith", Lua.fn("startsWith", a -> LuaValue.valueOf(a.checkjstring(1).startsWith(a.checkjstring(2)))));
      t.set("endsWith", Lua.fn("endsWith", a -> LuaValue.valueOf(a.checkjstring(1).endsWith(a.checkjstring(2)))));
      t.set("contains", Lua.fn("contains", a -> LuaValue.valueOf(a.checkjstring(1).contains(a.checkjstring(2)))));
      t.set("base64", Lua.fn("base64", a -> LuaValue.valueOf(Base64.getEncoder().encodeToString(a.checkjstring(1).getBytes(StandardCharsets.UTF_8)))));
      t.set("unbase64", Lua.fn("unbase64", a -> LuaValue.valueOf(new String(Base64.getDecoder().decode(a.checkjstring(1)), StandardCharsets.UTF_8))));
      t.set("md5", Lua.fn("md5", a -> LuaValue.valueOf(hash("MD5", a.checkjstring(1)))));
      t.set("sha256", Lua.fn("sha256", a -> LuaValue.valueOf(hash("SHA-256", a.checkjstring(1)))));
      t.set("uuid", Lua.fn("uuid", a -> LuaValue.valueOf(UUID.randomUUID().toString())));
      // 文件：相对路径相对于脚本所在目录
      t.set("readFile", Lua.fn("readFile", a -> {
         File f = file(script, a.checkjstring(1));
         try {
            return f.isFile() ? LuaValue.valueOf(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)) : LuaValue.NIL;
         } catch (Exception e) {
            throw new LuaError(e.toString());
         }
      }));
      t.set("writeFile", Lua.proc("writeFile", a -> {
         File f = file(script, a.checkjstring(1));
         try {
            if (f.getParentFile() != null) {
               f.getParentFile().mkdirs();
            }

            byte[] data = a.checkjstring(2).getBytes(StandardCharsets.UTF_8);
            if (Lua.b(a, 3, false)) {
               Files.write(f.toPath(), data, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } else {
               Files.write(f.toPath(), data);
            }
         } catch (Exception e) {
            throw new LuaError(e.toString());
         }
      }));
      t.set("exists", Lua.fn("exists", a -> LuaValue.valueOf(file(script, a.checkjstring(1)).exists())));
      t.set("listFiles", Lua.fn("listFiles", a -> {
         File[] fs = file(script, Lua.s(a, 1, ".")).listFiles();
         List<String> names = new ArrayList<>();
         if (fs != null) {
            for (File f : fs) {
               names.add(f.getName() + (f.isDirectory() ? "/" : ""));
            }
         }

         names.sort(String::compareTo);
         return Lua.strings(names);
      }));
      return t;
   }

   static LuaTable json() {
      LuaTable t = new LuaTable();
      t.set("encode", Lua.fn("encode", a -> LuaValue.valueOf(ScriptJson.encode(a.arg1(), Lua.b(a, 2, false)))));
      t.set("decode", Lua.fn("decode", a -> ScriptJson.decode(a.checkjstring(1))));
      return t;
   }
}
