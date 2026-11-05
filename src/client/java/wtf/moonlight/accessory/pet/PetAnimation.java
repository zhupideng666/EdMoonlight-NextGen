package wtf.moonlight.accessory.pet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.accessory.pet.Molang.Env;
import wtf.moonlight.accessory.pet.Molang.Node;
import wtf.moonlight.accessory.pet.Molang.Scope;

/**
 * Bedrock 动画（.anim.json）里的一条动画。每根骨骼最多三个通道：rotation / position / scale，
 * 值可以是常量、Molang 表达式或关键帧表（pre/post、easing、easingArgs）。采样结果换到 G 系（与 {@link PetGeometry} 一致）：
 * 旋转 x / y 取反，位置 x 取反。
 */
public final class PetAnimation {
   public static final int ROT = 0;
   public static final int POS = 1;
   public static final int SCALE = 2;

   /** 一个通道：常量 / 表达式（keyframes 为 null）或关键帧。 */
   static final class Channel {
      final Node[] value;
      final float[] times;
      final Node[][] pre;
      final Node[][] post;
      final int[] easing;
      final double[] easingArg;
      /** G 系符号（每分量 ±1），在求值后乘上：表达式里可能有 return，不能包一层取反节点。 */
      float[] sign = {1, 1, 1};

      Channel(Node[] value) {
         this.value = value;
         this.times = null;
         this.pre = null;
         this.post = null;
         this.easing = null;
         this.easingArg = null;
      }

      Channel(float[] times, Node[][] pre, Node[][] post, int[] easing, double[] easingArg) {
         this.value = null;
         this.times = times;
         this.pre = pre;
         this.post = post;
         this.easing = easing;
         this.easingArg = easingArg;
      }

      void sample(Env e, double time, float[] out, int offset) {
         this.sampleRaw(e, time, out, offset);
         for (int i = 0; i < 3; i++) {
            out[offset + i] *= this.sign[i];
         }
      }

      private void sampleRaw(Env e, double time, float[] out, int offset) {
         if (this.times == null) {
            for (int i = 0; i < 3; i++) {
               out[offset + i] = (float)Molang.run(this.value[i], e);
            }

            return;
         }

         int n = this.times.length;
         if (time <= this.times[0] || n == 1) {
            eval(this.pre[0], e, out, offset);
            return;
         }

         if (time >= this.times[n - 1]) {
            eval(this.post[n - 1], e, out, offset);
            return;
         }

         int k = 1;
         while (k < n - 1 && this.times[k] < time) {
            k++;
         }

         float t0 = this.times[k - 1], t1 = this.times[k];
         double t = t1 > t0 ? (time - t0) / (t1 - t0) : 1.0;
         t = Easing.apply(this.easing[k], t, this.easingArg[k]);
         for (int i = 0; i < 3; i++) {
            double a = Molang.run(this.post[k - 1][i], e);
            double b = Molang.run(this.pre[k][i], e);
            out[offset + i] = (float)(a + (b - a) * t);
         }
      }

      private static void eval(Node[] v, Env e, float[] out, int offset) {
         for (int i = 0; i < 3; i++) {
            out[offset + i] = (float)Molang.run(v[i], e);
         }
      }

      float lastTime() {
         return this.times == null ? 0.0F : this.times[this.times.length - 1];
      }
   }

   public final String name;
   public final float length;
   public final boolean loop;
   /** 骨骼下标 → 三个通道（可为 null）。 */
   final int[] boneIds;
   final Channel[][] channels;

   private PetAnimation(String name, float length, boolean loop, int[] boneIds, Channel[][] channels) {
      this.name = name;
      this.length = length;
      this.loop = loop;
      this.boneIds = boneIds;
      this.channels = channels;
   }

   /** 解析整个 .anim.json；骨骼名按几何里的下标（不区分大小写），几何里没有的骨骼忽略。 */
   public static Map<String, PetAnimation> parseAll(JsonObject root, PetGeometry geo, Scope scope) {
      Map<String, PetAnimation> out = new HashMap<>();
      if (root == null || !root.has("animations")) {
         return out;
      }

      for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("animations").entrySet()) {
         if (e.getValue().isJsonObject()) {
            out.put(e.getKey().toLowerCase(), parse(e.getKey().toLowerCase(), e.getValue().getAsJsonObject(), geo, scope));
         }
      }

      return out;
   }

   private static PetAnimation parse(String name, JsonObject a, PetGeometry geo, Scope scope) {
      boolean loop = false;
      if (a.has("loop")) {
         JsonElement l = a.get("loop");
         loop = l.isJsonPrimitive() && (l.getAsJsonPrimitive().isBoolean() ? l.getAsBoolean() : false);
      }

      List<Integer> ids = new ArrayList<>();
      List<Channel[]> chans = new ArrayList<>();
      float last = 0.0F;
      if (a.has("bones") && a.get("bones").isJsonObject()) {
         for (Map.Entry<String, JsonElement> b : a.getAsJsonObject("bones").entrySet()) {
            Integer id = geo.index.get(b.getKey().toLowerCase());
            if (id == null || !b.getValue().isJsonObject()) {
               continue;
            }

            JsonObject bj = b.getValue().getAsJsonObject();
            Channel[] c = new Channel[3];
            c[ROT] = channel(bj.get("rotation"), scope, 0.0, new float[]{-1, -1, 1});
            c[POS] = channel(bj.get("position"), scope, 0.0, new float[]{-1, 1, 1});
            c[SCALE] = channel(bj.get("scale"), scope, 1.0, new float[]{1, 1, 1});
            if (c[ROT] == null && c[POS] == null && c[SCALE] == null) {
               continue;
            }

            for (Channel ch : c) {
               if (ch != null) {
                  last = Math.max(last, ch.lastTime());
               }
            }

            ids.add(id);
            chans.add(c);
         }
      }

      float length = a.has("animation_length") ? a.get("animation_length").getAsFloat() : last;
      int[] boneIds = ids.stream().mapToInt(Integer::intValue).toArray();
      return new PetAnimation(name, length, loop, boneIds, chans.toArray(new Channel[0][]));
   }

   private static Channel channel(JsonElement v, Scope scope, double def, float[] sign) {
      if (v == null || v.isJsonNull()) {
         return null;
      }

      if (v.isJsonObject()) {
         JsonObject o = v.getAsJsonObject();
         if (o.has("vector")) {
            return signed(new Channel(vector(o.get("vector"), scope, def)), sign);
         }

         List<Float> times = new ArrayList<>();
         List<JsonElement> frames = new ArrayList<>();
         for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            try {
               times.add(Float.parseFloat(e.getKey()));
               frames.add(e.getValue());
            } catch (NumberFormatException ignored) {
            }
         }

         if (times.isEmpty()) {
            return null;
         }

         Integer[] order = new Integer[times.size()];
         for (int i = 0; i < order.length; i++) {
            order[i] = i;
         }

         java.util.Arrays.sort(order, (x, y) -> Float.compare(times.get(x), times.get(y)));
         int n = order.length;
         float[] t = new float[n];
         Node[][] pre = new Node[n][];
         Node[][] post = new Node[n][];
         int[] easing = new int[n];
         double[] arg = new double[n];
         for (int i = 0; i < n; i++) {
            t[i] = times.get(order[i]);
            JsonElement f = frames.get(order[i]);
            arg[i] = Double.NaN;
            if (f.isJsonObject()) {
               JsonObject fo = f.getAsJsonObject();
               JsonElement p = fo.has("pre") ? fo.get("pre") : fo.has("vector") ? fo.get("vector") : fo.get("post");
               JsonElement q = fo.has("post") ? fo.get("post") : fo.has("vector") ? fo.get("vector") : fo.get("pre");
               pre[i] = vector(p, scope, def);
               post[i] = vector(q, scope, def);
               easing[i] = fo.has("easing") ? Easing.id(fo.get("easing").getAsString()) : Easing.LINEAR;
               if (fo.has("easingArgs") && fo.get("easingArgs").isJsonArray() && fo.getAsJsonArray("easingArgs").size() > 0) {
                  JsonElement ea = fo.getAsJsonArray("easingArgs").get(0);
                  if (ea.isJsonPrimitive() && ea.getAsJsonPrimitive().isNumber()) {
                     arg[i] = ea.getAsDouble();
                  }
               }
            } else {
               pre[i] = post[i] = vector(f, scope, def);
            }
         }

         return signed(new Channel(t, pre, post, easing, arg), sign);
      }

      return signed(new Channel(vector(v, scope, def)), sign);
   }

   private static Channel signed(Channel c, float[] sign) {
      c.sign = sign;
      return c;
   }

   private static Node[] vector(JsonElement v, Scope scope, double def) {
      Node[] out = new Node[3];
      if (v == null || v.isJsonNull()) {
         for (int i = 0; i < 3; i++) {
            out[i] = Molang.constant(def);
         }

         return out;
      }

      if (v.isJsonArray()) {
         JsonArray a = v.getAsJsonArray();
         for (int i = 0; i < 3; i++) {
            out[i] = i < a.size() ? scalar(a.get(i), scope, def) : Molang.constant(def);
         }

         return out;
      }

      if (v.isJsonObject()) {
         return vector(v.getAsJsonObject().get("vector"), scope, def);
      }

      // 单个数 / 表达式：三个分量相同（缩放常见）
      Node n = scalar(v, scope, def);
      for (int i = 0; i < 3; i++) {
         out[i] = n;
      }

      return out;
   }

   private static Node scalar(JsonElement e, Scope scope, double def) {
      if (e == null || !e.isJsonPrimitive()) {
         return Molang.constant(def);
      }

      if (e.getAsJsonPrimitive().isNumber()) {
         return Molang.constant(e.getAsDouble());
      }

      if (e.getAsJsonPrimitive().isBoolean()) {
         return Molang.constant(e.getAsBoolean() ? 1.0 : 0.0);
      }

      return Molang.compile(e.getAsString(), scope);
   }

}
