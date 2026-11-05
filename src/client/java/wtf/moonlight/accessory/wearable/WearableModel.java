package wtf.moonlight.accessory.wearable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.accessory.AccessoryAssets;

/**
 * 头饰 / 翅膀的方块模型（Java 版物品模型 JSON：elements + faces + display.head）。
 * 在后台线程解析、烘焙成按纹理分组的四边形（单位：方块 0..1，物品空间），渲染见 {@link WearableRenderer}。
 * <p>
 * 烘焙规则按原版 FaceBakery：每个面的顶点顺序、UV 角的旋转、元素绕 origin 旋转（单轴 / 1.21.11 的 x,y,z 欧拉角）
 * 以及 rescale。法线由四个顶点的对角线叉积算出，与绕向一致。
 */
public final class WearableModel {
   /** 一组共享同一纹理、同一 shade 的四边形。data 每顶点 8 个 float：x y z u v nx ny nz。 */
   public static final class Group {
      public final String texture;
      public final boolean shade;
      float[] data = new float[0];
      int vertices;

      Group(String texture, boolean shade) {
         this.texture = texture;
         this.shade = shade;
      }

      void add(float[] v) {
         if (this.data.length < (this.vertices + 4) * 8) {
            this.data = java.util.Arrays.copyOf(this.data, Math.max(64, this.data.length * 2));
         }

         System.arraycopy(v, 0, this.data, this.vertices * 8, 32);
         this.vertices += 4;
      }

      public float[] data() {
         return this.data;
      }

      public int vertices() {
         return this.vertices;
      }
   }

   public final List<Group> groups;
   /** display.head：平移（方块）、旋转（度，XYZ）、缩放。 */
   public final float[] translation;
   public final float[] rotation;
   public final float[] scale;
   /** 物品空间的包围盒 {minX, minY, minZ, maxX, maxY, maxZ}（缩略图居中用）。 */
   public final float[] bounds;

   private WearableModel(List<Group> groups, float[] translation, float[] rotation, float[] scale, float[] bounds) {
      this.groups = groups;
      this.translation = translation;
      this.rotation = rotation;
      this.scale = scale;
      this.bounds = bounds;
   }

   /** path 相对 wearable/models/，不含 .json。失败抛 IllegalArgumentException。 */
   public static WearableModel load(String path) {
      Map<String, String> textures = new HashMap<>();
      JsonArray elements = null;
      JsonObject head = null;
      String current = path;
      for (int depth = 0; current != null && depth < 8; depth++) {
         JsonObject json = AccessoryAssets.json("wearable/models/" + current + ".json");
         if (json == null) {
            throw new IllegalArgumentException("missing model " + current);
         }

         if (json.has("textures") && json.get("textures").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("textures").entrySet()) {
               textures.putIfAbsent(e.getKey(), e.getValue().getAsString());
            }
         }

         if (elements == null && json.has("elements")) {
            elements = json.getAsJsonArray("elements");
         }

         if (head == null && json.has("display") && json.getAsJsonObject("display").has("head")) {
            head = json.getAsJsonObject("display").getAsJsonObject("head");
         }

         current = json.has("parent") ? json.get("parent").getAsString() : null;
      }

      if (elements == null) {
         throw new IllegalArgumentException("no elements in " + path);
      }

      Map<String, Group> groups = new LinkedHashMap<>();
      float[] bounds = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
      for (JsonElement el : elements) {
         if (el.isJsonObject()) {
            bakeElement(el.getAsJsonObject(), textures, groups, bounds);
         }
      }

      if (bounds[0] > bounds[3]) {
         bounds = new float[]{0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F};
      }

      float[] t = vec(head, "translation", 0.0F);
      float[] r = vec(head, "rotation", 0.0F);
      float[] s = vec(head, "scale", 1.0F);
      for (int i = 0; i < 3; i++) {
         // 与原版 ItemTransform 反序列化一致：平移按 1/16 并限制在 ±5 格，缩放限制在 ±4
         t[i] = clamp(t[i] * 0.0625F, -5.0F, 5.0F);
         s[i] = clamp(s[i], -4.0F, 4.0F);
      }

      return new WearableModel(new ArrayList<>(groups.values()), t, r, s, bounds);
   }

   private static float[] vec(JsonObject o, String key, float def) {
      float[] v = {def, def, def};
      if (o != null && o.has(key) && o.get(key).isJsonArray()) {
         JsonArray a = o.getAsJsonArray(key);
         for (int i = 0; i < 3 && i < a.size(); i++) {
            v[i] = a.get(i).getAsFloat();
         }
      }

      return v;
   }

   private static float clamp(float v, float lo, float hi) {
      return Math.max(lo, Math.min(hi, v));
   }

   /** "#key" 链式解析到纹理路径（相对 wearable/textures/，不含 .png）。 */
   private static String resolve(String ref, Map<String, String> textures) {
      for (int i = 0; i < 8 && ref != null && ref.startsWith("#"); i++) {
         ref = textures.get(ref.substring(1));
      }

      return ref == null || ref.startsWith("#") ? null : ref;
   }

   private static void bakeElement(JsonObject el, Map<String, String> textures, Map<String, Group> groups, float[] bounds) {
      float[] from = vec(el, "from", 0.0F);
      float[] to = vec(el, "to", 16.0F);
      float inflate = el.has("inflate") ? el.get("inflate").getAsFloat() : 0.0F;
      for (int i = 0; i < 3; i++) {
         from[i] -= inflate;
         to[i] += inflate;
      }

      boolean shade = !el.has("shade") || el.get("shade").getAsBoolean();
      float[] rot = rotationMatrix(el.has("rotation") && el.get("rotation").isJsonObject() ? el.getAsJsonObject("rotation") : null);
      float[] origin = rot == null ? null : vec(el.getAsJsonObject("rotation"), "origin", 8.0F);
      if (!el.has("faces") || !el.get("faces").isJsonObject()) {
         return;
      }

      for (Map.Entry<String, JsonElement> e : el.getAsJsonObject("faces").entrySet()) {
         int dir = direction(e.getKey());
         if (dir < 0 || !e.getValue().isJsonObject()) {
            continue;
         }

         JsonObject face = e.getValue().getAsJsonObject();
         String tex = resolve(face.has("texture") ? face.get("texture").getAsString() : null, textures);
         if (tex == null) {
            continue;
         }

         float[] uv = face.has("uv") ? vec4(face.getAsJsonArray("uv")) : defaultUv(dir, from, to);
         int uvRot = face.has("rotation") ? Math.floorMod(face.get("rotation").getAsInt() / 90, 4) : 0;
         float[] quad = new float[32];
         for (int v = 0; v < 4; v++) {
            float[] p = corner(dir, v, from, to);
            if (rot != null) {
               p = rotateAbout(p, origin, rot);
            }

            int o = v * 8;
            quad[o] = p[0] / 16.0F;
            quad[o + 1] = p[1] / 16.0F;
            quad[o + 2] = p[2] / 16.0F;
            // FaceBakery：第 v 个顶点取 UV 角 (v + rotation) % 4；角 0 = (u1,v1)，1 = (u1,v2)，2 = (u2,v2)，3 = (u2,v1)
            int k = (v + uvRot) % 4;
            quad[o + 3] = (k == 0 || k == 1 ? uv[0] : uv[2]) / 16.0F;
            quad[o + 4] = (k == 0 || k == 3 ? uv[1] : uv[3]) / 16.0F;
            for (int i = 0; i < 3; i++) {
               bounds[i] = Math.min(bounds[i], quad[o + i]);
               bounds[i + 3] = Math.max(bounds[i + 3], quad[o + i]);
            }
         }

         // 法线 = (v2 - v0) × (v3 - v1)，与逆时针绕向同侧
         float ax = quad[16] - quad[0], ay = quad[17] - quad[1], az = quad[18] - quad[2];
         float bx = quad[24] - quad[8], by = quad[25] - quad[9], bz = quad[26] - quad[10];
         float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
         float len = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
         if (len < 1.0E-7F) {
            float[] n = NORMALS[dir];
            nx = n[0];
            ny = n[1];
            nz = n[2];
         } else {
            nx /= len;
            ny /= len;
            nz /= len;
         }

         for (int v = 0; v < 4; v++) {
            quad[v * 8 + 5] = nx;
            quad[v * 8 + 6] = ny;
            quad[v * 8 + 7] = nz;
         }

         String key = tex + (shade ? "" : "#flat");
         groups.computeIfAbsent(key, k -> new Group(tex, shade)).add(quad);
      }
   }

   private static final float[][] NORMALS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

   /** down, up, north, south, west, east → 0..5 */
   private static int direction(String name) {
      return switch (name) {
         case "down" -> 0;
         case "up" -> 1;
         case "north" -> 2;
         case "south" -> 3;
         case "west" -> 4;
         case "east" -> 5;
         default -> -1;
      };
   }

   private static float[] vec4(JsonArray a) {
      float[] v = new float[4];
      for (int i = 0; i < 4 && i < a.size(); i++) {
         v[i] = a.get(i).getAsFloat();
      }

      return v;
   }

   /** 缺省 UV（原版 BlockPart 的规则）。 */
   private static float[] defaultUv(int dir, float[] f, float[] t) {
      return switch (dir) {
         case 0 -> new float[]{f[0], 16.0F - t[2], t[0], 16.0F - f[2]};
         case 1 -> new float[]{f[0], f[2], t[0], t[2]};
         case 2 -> new float[]{16.0F - t[0], 16.0F - t[1], 16.0F - f[0], 16.0F - f[1]};
         case 3 -> new float[]{f[0], 16.0F - t[1], t[0], 16.0F - f[1]};
         case 4 -> new float[]{f[2], 16.0F - t[1], t[2], 16.0F - f[1]};
         default -> new float[]{16.0F - t[2], 16.0F - t[1], 16.0F - f[2], 16.0F - f[1]};
      };
   }

   /** 面的第 v 个顶点（EnumFaceDirection 的顺序，从面外看逆时针：左上、左下、右下、右上）。 */
   private static float[] corner(int dir, int v, float[] f, float[] t) {
      float x0 = f[0], y0 = f[1], z0 = f[2], x1 = t[0], y1 = t[1], z1 = t[2];
      return switch (dir) {
         case 0 -> switch (v) {
            case 0 -> new float[]{x0, y0, z1};
            case 1 -> new float[]{x0, y0, z0};
            case 2 -> new float[]{x1, y0, z0};
            default -> new float[]{x1, y0, z1};
         };
         case 1 -> switch (v) {
            case 0 -> new float[]{x0, y1, z0};
            case 1 -> new float[]{x0, y1, z1};
            case 2 -> new float[]{x1, y1, z1};
            default -> new float[]{x1, y1, z0};
         };
         case 2 -> switch (v) {
            case 0 -> new float[]{x1, y1, z0};
            case 1 -> new float[]{x1, y0, z0};
            case 2 -> new float[]{x0, y0, z0};
            default -> new float[]{x0, y1, z0};
         };
         case 3 -> switch (v) {
            case 0 -> new float[]{x0, y1, z1};
            case 1 -> new float[]{x0, y0, z1};
            case 2 -> new float[]{x1, y0, z1};
            default -> new float[]{x1, y1, z1};
         };
         case 4 -> switch (v) {
            case 0 -> new float[]{x0, y1, z0};
            case 1 -> new float[]{x0, y0, z0};
            case 2 -> new float[]{x0, y0, z1};
            default -> new float[]{x0, y1, z1};
         };
         default -> switch (v) {
            case 0 -> new float[]{x1, y1, z1};
            case 1 -> new float[]{x1, y0, z1};
            case 2 -> new float[]{x1, y0, z0};
            default -> new float[]{x1, y1, z0};
         };
      };
   }

   /**
    * 元素旋转矩阵（3×3 行主序，已含 rescale），没有旋转返回 null。
    * 单轴：{axis, angle}；1.21.11 多轴：{x, y, z}，矩阵 = Rz·Ry·Rx（先绕 X）。
    */
   private static float[] rotationMatrix(JsonObject r) {
      if (r == null) {
         return null;
      }

      float[] m;
      if (r.has("axis")) {
         float angle = r.has("angle") ? r.get("angle").getAsFloat() : 0.0F;
         if (angle == 0.0F) {
            return null;
         }

         String axis = r.get("axis").getAsString();
         m = axis.equals("x") ? rx(angle) : axis.equals("y") ? ry(angle) : rz(angle);
      } else if (r.has("x") || r.has("y") || r.has("z")) {
         float x = r.has("x") ? r.get("x").getAsFloat() : 0.0F;
         float y = r.has("y") ? r.get("y").getAsFloat() : 0.0F;
         float z = r.has("z") ? r.get("z").getAsFloat() : 0.0F;
         if (x == 0.0F && y == 0.0F && z == 0.0F) {
            return null;
         }

         m = mul(rz(z), mul(ry(y), rx(x)));
      } else {
         return null;
      }

      if (r.has("rescale") && r.get("rescale").getAsBoolean()) {
         // 与 1.21 BlockElementRotation 相同：每个轴按“旋转后最大分量”的倒数放大
         for (int col = 0; col < 3; col++) {
            float max = Math.max(Math.abs(m[col]), Math.max(Math.abs(m[3 + col]), Math.abs(m[6 + col])));
            if (max > 1.0E-6F) {
               for (int row = 0; row < 3; row++) {
                  m[row * 3 + col] /= max;
               }
            }
         }
      }

      return m;
   }

   private static float[] rx(float deg) {
      float c = (float)Math.cos(Math.toRadians(deg)), s = (float)Math.sin(Math.toRadians(deg));
      return new float[]{1, 0, 0, 0, c, -s, 0, s, c};
   }

   private static float[] ry(float deg) {
      float c = (float)Math.cos(Math.toRadians(deg)), s = (float)Math.sin(Math.toRadians(deg));
      return new float[]{c, 0, s, 0, 1, 0, -s, 0, c};
   }

   private static float[] rz(float deg) {
      float c = (float)Math.cos(Math.toRadians(deg)), s = (float)Math.sin(Math.toRadians(deg));
      return new float[]{c, -s, 0, s, c, 0, 0, 0, 1};
   }

   private static float[] mul(float[] a, float[] b) {
      float[] o = new float[9];
      for (int i = 0; i < 3; i++) {
         for (int j = 0; j < 3; j++) {
            o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
         }
      }

      return o;
   }

   private static float[] rotateAbout(float[] p, float[] o, float[] m) {
      float x = p[0] - o[0], y = p[1] - o[1], z = p[2] - o[2];
      return new float[]{
         m[0] * x + m[1] * y + m[2] * z + o[0],
         m[3] * x + m[4] * y + m[5] * z + o[1],
         m[6] * x + m[7] * y + m[8] * z + o[2]
      };
   }
}
