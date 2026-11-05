package wtf.moonlight.accessory.pet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bedrock 几何（.geo.json，format 1.12）。坐标统一换成 “G 系”：x 取反（与 GeckoLib / Blockbench 内部一致，
 * +X = 角色右手侧、-Z = 正面、+Y = 上），单位为像素；渲染时 AccessoryLayer 再从 G 系换到身体部件坐标。
 * <p>
 * 方块的静态旋转在加载时烘焙进顶点；骨骼变换每帧由 {@link PetInstance} 算。
 * Box UV 布局：east(u, v+d) north(u+d, v+d) west(u+d+w, v+d) south(u+2d+w, v+d) up(u+d, v) down(u+d+w, v)
 * （与 Blockbench 一致，east 即 G 系 +X）。
 */
public final class PetGeometry {
   public static final class Bone {
      public final String name;
      public final int parent;
      /** G 系枢轴与静止旋转（度，已按 GeckoLib 规则把 x / y 取反）。 */
      public final float[] pivot;
      public final float[] rotation;
      /** 该骨骼方块的顶点：每顶点 x y z u v nx ny nz（G 系像素，UV 已归一化）。 */
      float[] verts = new float[0];
      int count;

      Bone(String name, int parent, float[] pivot, float[] rotation) {
         this.name = name;
         this.parent = parent;
         this.pivot = pivot;
         this.rotation = rotation;
      }

      void add(float[] v) {
         if (this.verts.length < (this.count + 4) * 8) {
            this.verts = java.util.Arrays.copyOf(this.verts, Math.max(96, this.verts.length * 2));
         }

         System.arraycopy(v, 0, this.verts, this.count * 8, 32);
         this.count += 4;
      }
   }

   public final int textureWidth;
   public final int textureHeight;
   /** 父骨骼总在子骨骼前面。 */
   public final List<Bone> bones;
   public final Map<String, Integer> index;
   public final int vertexCount;

   private PetGeometry(int tw, int th, List<Bone> bones, Map<String, Integer> index) {
      this.textureWidth = tw;
      this.textureHeight = th;
      this.bones = bones;
      this.index = index;
      int n = 0;
      for (Bone b : bones) {
         n += b.count;
      }

      this.vertexCount = n;
   }

   public static PetGeometry parse(JsonObject root) {
      JsonArray list = root.getAsJsonArray("minecraft:geometry");
      if (list == null || list.size() == 0) {
         throw new IllegalArgumentException("no geometry");
      }

      JsonObject geo = list.get(0).getAsJsonObject();
      JsonObject desc = geo.has("description") ? geo.getAsJsonObject("description") : new JsonObject();
      int tw = desc.has("texture_width") ? desc.get("texture_width").getAsInt() : 64;
      int th = desc.has("texture_height") ? desc.get("texture_height").getAsInt() : 64;
      JsonArray bonesJson = geo.has("bones") ? geo.getAsJsonArray("bones") : new JsonArray();
      // 先按名字收集，再按父子关系排序
      Map<String, JsonObject> byName = new HashMap<>();
      List<String> order = new ArrayList<>();
      for (JsonElement e : bonesJson) {
         JsonObject b = e.getAsJsonObject();
         String name = b.get("name").getAsString().toLowerCase();
         if (!byName.containsKey(name)) {
            byName.put(name, b);
            order.add(name);
         }
      }

      List<Bone> bones = new ArrayList<>();
      Map<String, Integer> index = new HashMap<>();
      for (String name : order) {
         addBone(name, byName, bones, index, tw, th, 0);
      }

      return new PetGeometry(tw, th, bones, index);
   }

   private static int addBone(String name, Map<String, JsonObject> byName, List<Bone> bones, Map<String, Integer> index, int tw, int th, int depth) {
      Integer done = index.get(name);
      if (done != null) {
         return done;
      }

      JsonObject b = byName.get(name);
      if (b == null || depth > 64) {
         return -1;
      }

      int parent = -1;
      if (b.has("parent")) {
         String pn = b.get("parent").getAsString().toLowerCase();
         if (!pn.equals(name)) {
            parent = addBone(pn, byName, bones, index, tw, th, depth + 1);
         }
      }

      float[] p = vec(b, "pivot", 0.0F);
      float[] r = vec(b, "rotation", 0.0F);
      Bone bone = new Bone(name, parent, new float[]{-p[0], p[1], p[2]}, new float[]{-r[0], -r[1], r[2]});
      boolean boneMirror = b.has("mirror") && b.get("mirror").getAsBoolean();
      float boneInflate = b.has("inflate") ? b.get("inflate").getAsFloat() : 0.0F;
      if (b.has("cubes")) {
         for (JsonElement c : b.getAsJsonArray("cubes")) {
            if (c.isJsonObject()) {
               addCube(bone, c.getAsJsonObject(), tw, th, boneMirror, boneInflate);
            }
         }
      }

      index.put(name, bones.size());
      bones.add(bone);
      return bones.size() - 1;
   }

   private static float[] vec(JsonObject o, String key, float def) {
      float[] v = {def, def, def};
      if (o.has(key) && o.get(key).isJsonArray()) {
         JsonArray a = o.getAsJsonArray(key);
         for (int i = 0; i < 3 && i < a.size(); i++) {
            v[i] = a.get(i).getAsFloat();
         }
      }

      return v;
   }

   private static float[] vec2(JsonArray a) {
      return new float[]{a.size() > 0 ? a.get(0).getAsFloat() : 0.0F, a.size() > 1 ? a.get(1).getAsFloat() : 0.0F};
   }

   private static final String[] FACES = {"north", "south", "east", "west", "up", "down"};

   private static void addCube(Bone bone, JsonObject c, int tw, int th, boolean boneMirror, float boneInflate) {
      float[] o = vec(c, "origin", 0.0F);
      float[] s = vec(c, "size", 0.0F);
      float inf = c.has("inflate") ? c.get("inflate").getAsFloat() : boneInflate;
      boolean mirror = c.has("mirror") ? c.get("mirror").getAsBoolean() : boneMirror;
      // G 系：x 取反
      float x0 = -(o[0] + s[0]) - inf, x1 = -o[0] + inf;
      float y0 = o[1] - inf, y1 = o[1] + s[1] + inf;
      float z0 = o[2] - inf, z1 = o[2] + s[2] + inf;
      float[] rot = null;
      float[] pivot = null;
      if (c.has("rotation")) {
         float[] r = vec(c, "rotation", 0.0F);
         if (r[0] != 0.0F || r[1] != 0.0F || r[2] != 0.0F) {
            rot = Affine.rotation(-r[0], -r[1], r[2]);
            float[] p = vec(c, "pivot", 0.0F);
            pivot = new float[]{-p[0], p[1], p[2]};
         }
      }

      // 每个面的 {u, v, du, dv}（像素，du/dv 可为负 = 翻转）
      Map<String, float[]> uvs = new HashMap<>();
      JsonElement uvEl = c.get("uv");
      if (uvEl != null && uvEl.isJsonArray()) {
         float[] uv = vec2(uvEl.getAsJsonArray());
         float u = uv[0], v = uv[1];
         float w = (float)Math.floor(s[0]), h = (float)Math.floor(s[1]), d = (float)Math.floor(s[2]);
         float[] east = {u, v + d, d, h};
         float[] west = {u + d + w, v + d, d, h};
         if (mirror) {
            // 镜像：东西两面互换贴图，所有面横向翻转
            float[] t = east;
            east = west;
            west = t;
         }

         uvs.put("east", east);
         uvs.put("north", new float[]{u + d, v + d, w, h});
         uvs.put("west", west);
         uvs.put("south", new float[]{u + d + w + d, v + d, w, h});
         uvs.put("up", new float[]{u + d, v, w, d});
         uvs.put("down", new float[]{u + d + w, v + d, w, -d});
         if (mirror) {
            for (float[] f : uvs.values()) {
               f[0] += f[2];
               f[2] = -f[2];
            }
         }
      } else if (uvEl != null && uvEl.isJsonObject()) {
         JsonObject faces = uvEl.getAsJsonObject();
         for (String f : FACES) {
            if (faces.has(f) && faces.get(f).isJsonObject()) {
               JsonObject fo = faces.getAsJsonObject(f);
               float[] uv = fo.has("uv") ? vec2(fo.getAsJsonArray("uv")) : new float[2];
               float[] size = fo.has("uv_size") ? vec2(fo.getAsJsonArray("uv_size")) : faceSize(f, s);
               uvs.put(f, new float[]{uv[0], uv[1], size[0], size[1]});
            }
         }
      }

      for (String f : FACES) {
         float[] uv = uvs.get(f);
         if (uv == null) {
            continue;
         }

         // 角：左上、左下、右下、右上（从面外看逆时针）
         float[][] p = corners(f, x0, y0, z0, x1, y1, z1);
         float[] quad = new float[32];
         float[][] tex = {{uv[0], uv[1]}, {uv[0], uv[1] + uv[3]}, {uv[0] + uv[2], uv[1] + uv[3]}, {uv[0] + uv[2], uv[1]}};
         for (int i = 0; i < 4; i++) {
            float[] q = p[i];
            if (rot != null) {
               q = Affine.rotateAbout(q, pivot, rot);
            }

            quad[i * 8] = q[0];
            quad[i * 8 + 1] = q[1];
            quad[i * 8 + 2] = q[2];
            quad[i * 8 + 3] = tex[i][0] / tw;
            quad[i * 8 + 4] = tex[i][1] / th;
         }

         float[] n = Affine.quadNormal(quad);
         for (int i = 0; i < 4; i++) {
            quad[i * 8 + 5] = n[0];
            quad[i * 8 + 6] = n[1];
            quad[i * 8 + 7] = n[2];
         }

         bone.add(quad);
      }
   }

   private static float[] faceSize(String f, float[] s) {
      return switch (f) {
         case "north", "south" -> new float[]{s[0], s[1]};
         case "east", "west" -> new float[]{s[2], s[1]};
         default -> new float[]{s[0], s[2]};
      };
   }

   /** G 系下每个面的四角（左上、左下、右下、右上），“左/右/上/下”按从面外看的视角。 */
   private static float[][] corners(String f, float x0, float y0, float z0, float x1, float y1, float z1) {
      return switch (f) {
         // 北面（-Z）：从前方看，右手方向为 -X
         case "north" -> new float[][]{{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}};
         case "south" -> new float[][]{{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}};
         // 东面（+X）：右手方向为 -Z
         case "east" -> new float[][]{{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}};
         case "west" -> new float[][]{{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}};
         // 上面：起点 (x1, z0)，u → -X，v → +Z
         case "up" -> new float[][]{{x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}, {x0, y1, z0}};
         // 下面：起点 (x1, z1)，u → -X，v → -Z（配合负的 uv_size）
         default -> new float[][]{{x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}};
      };
   }
}
