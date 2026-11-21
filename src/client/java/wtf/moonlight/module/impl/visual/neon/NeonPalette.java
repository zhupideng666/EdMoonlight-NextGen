package wtf.moonlight.module.impl.visual.neon;

import java.awt.Color;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.render.engine.Draw3D;

/** 光污染系列（NeonAura / NeonTrail / NeonBlock / ScreenGlow）共用的配色和发光点。纯渲染，不碰移动/包。 */
public final class NeonPalette {
   public static final String[] MODES = {"Rainbow", "Cyberpunk", "Vaporwave", "Toxic", "Golden", "Dreamcore", "Client"};

   private NeonPalette() {
   }

   /** offset 0..1 沿几何体分布（环一圈、拖尾一段），speed 是每秒转几圈色相。alpha 0..1。 */
   public static int color(String mode, float offset, float speed, float alpha) {
      float t = (float) ((System.currentTimeMillis() % 100000L) / 1000.0 * speed);
      float p = fract(offset + t);
      int rgb = switch (mode) {
         case "Cyberpunk" -> lerp3(0xFF00E5FF, 0xFFFF2BD6, 0xFFFFE600, p);
         case "Vaporwave" -> lerp3(0xFFFF71CE, 0xFF01CDFE, 0xFFB967FF, p);
         case "Toxic" -> lerp3(0xFF39FF14, 0xFF00FFC8, 0xFFCCFF00, p);
         case "Dreamcore" -> lerpN(DREAM, p);
         case "Golden" -> lerp3(0xFFFFD21A, 0xFFFFF27A, 0xFFFFA000, p);
         case "Client" -> Client.INSTANCE.getModuleManager().getModule(Interface.class).color((int) (offset * 40.0F));
         default -> Color.HSBtoRGB(p, 0.85F, 1.0F);
      };
      int a = Math.max(0, Math.min(255, (int) (alpha * 255.0F)));
      return (rgb & 0xFFFFFF) | a << 24;
   }

   private static float fract(float v) {
      return v - (float) Math.floor(v);
   }

   private static float hash(int x, int z) {
      int h = x * 374761393 + z * 668265263;
      h = (h ^ (h >>> 13)) * 1274126177;
      h ^= h >>> 16;
      return (h & 0xFFFFFF) / 16777215.0F;
   }

   /** 平滑二维值噪声 0..1。 */
   public static float noise(double x, double z) {
      int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
      float fx = (float) (x - x0), fz = (float) (z - z0);
      float ux = fx * fx * (3 - 2 * fx), uz = fz * fz * (3 - 2 * fz);
      float a = hash(x0, z0), b = hash(x0 + 1, z0), c = hash(x0, z0 + 1), d = hash(x0 + 1, z0 + 1);
      return a + (b - a) * ux + (c - a) * uz + (a - b - c + d) * ux * uz;
   }

   /** 梦核：奶白偏粉/蓝/薄荷/鹅黄/淡紫，饱和度低、亮度高。 */
   public static final int[] DREAM = {0xFFFFC8E8, 0xFFC8E4FF, 0xFFCFFFEA, 0xFFFFF4C8, 0xFFE4D2FF};

   public static int lerpN(int[] cs, float p) {
      float s = p * cs.length;
      int i = (int) Math.floor(s) % cs.length;
      return mix(cs[i], cs[(i + 1) % cs.length], s - (float) Math.floor(s));
   }

   /** 三色循环：a→b→c→a。 */
   private static int lerp3(int a, int b, int c, float p) {
      float s = p * 3.0F;
      if (s < 1.0F) return mix(a, b, s);
      if (s < 2.0F) return mix(b, c, s - 1.0F);
      return mix(c, a, s - 2.0F);
   }

   public static int mix(int a, int b, float t) {
      int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
      int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
      int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
      return 0xFF000000 | r << 16 | g << 8 | bl;
   }

   public static int withAlpha(int color, float alpha) {
      int a = Math.max(0, Math.min(255, (int) (alpha * 255.0F)));
      return (color & 0xFFFFFF) | a << 24;
   }

   /**
    * 从 (x, y, z) 往下最多 depth 格找第一个有碰撞的方块顶面高度；找不到返回 NaN。
    * 地面特效用：贴在台阶/半砖/雪层顶上，而不是方块格子底。
    */
   public static double groundY(net.minecraft.world.level.Level level, double x, double y, double z, int depth) {
      net.minecraft.core.BlockPos.MutableBlockPos m = new net.minecraft.core.BlockPos.MutableBlockPos();
      int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
      int top = (int) Math.floor(y + 0.01);
      for (int by = top; by >= top - depth; by--) {
         m.set(bx, by, bz);
         net.minecraft.world.level.block.state.BlockState s = level.getBlockState(m);
         if (s.isAir()) continue;
         net.minecraft.world.phys.shapes.VoxelShape shape = s.getCollisionShape(level, m);
         if (shape.isEmpty()) continue;
         double h = by + shape.max(net.minecraft.core.Direction.Axis.Y);
         if (h <= y + 0.01) return h;
      }
      return Double.NaN;
   }

   /**
    * 周围一圈地面的中位高度（脚下 + 半径 ring 上 8 个点）。雾层用：站在塔顶/高台上时雾仍贴着下面的地，
    * 不会跟着人升到高台上把整个视野糊白；单个坑洞也拉不低。找不到地面返回 NaN。
    */
   public static double surroundGroundY(net.minecraft.world.level.Level level, double x, double y, double z, double ring, int depth) {
      double[] hs = new double[9];
      int n = 0;
      for (int i = -1; i < 8; i++) {
         double px = x, pz = z;
         if (i >= 0) {
            double a = Math.PI * 2 * i / 8;
            px += Math.cos(a) * ring;
            pz += Math.sin(a) * ring;
         }
         double h = groundY(level, px, y + 0.1, pz, depth);
         if (!Double.isNaN(h)) hs[n++] = h;
      }
      if (n == 0) return Double.NaN;
      java.util.Arrays.sort(hs, 0, n);
      return hs[n / 2];
   }

   /** 平躺在地面上的柔光椭圆：中心 color，边缘透明。yaw 弧度，rx 沿朝向，rz 横向。 */
   public static void groundBlob(double cx, double y, double cz, double rx, double rz, double yaw, int color, int segments) {
      int edge = color & 0xFFFFFF;
      double fx = -Math.sin(yaw), fz = Math.cos(yaw), sx = -fz, sz = fx;
      for (int i = 0; i < segments; i++) {
         double a0 = Math.PI * 2 * i / segments, a1 = Math.PI * 2 * (i + 1) / segments;
         double u0 = Math.cos(a0) * rx, v0 = Math.sin(a0) * rz, u1 = Math.cos(a1) * rx, v1 = Math.sin(a1) * rz;
         Draw3D.vertex(cx, y, cz, color);
         Draw3D.vertex(cx + fx * u0 + sx * v0, y, cz + fz * u0 + sz * v0, edge);
         Draw3D.vertex(cx + fx * u1 + sx * v1, y, cz + fz * u1 + sz * v1, edge);
         Draw3D.vertex(cx, y, cz, color);
      }
   }

   // 镜头朝向的发光点：中心亮、边缘透明的菱形八边形扇（加色混合下看起来像柔光点）
   private static final Vector3f RIGHT = new Vector3f();
   private static final Vector3f UP = new Vector3f();

   /** 每帧调用一次，取镜头右/上方向。 */
   public static void beginBillboards(Quaternionf cameraRotation) {
      cameraRotation.transform(RIGHT.set(1, 0, 0));
      cameraRotation.transform(UP.set(0, 1, 0));
   }

   public static void glowDot(double x, double y, double z, double size, int color) {
      int edge = color & 0xFFFFFF;
      int seg = 8;
      for (int i = 0; i < seg; i += 2) {
         // 每个四边形 = 中心 + 三个外圈点（覆盖两段）
         double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg, a2 = Math.PI * 2 * (i + 2) / seg;
         Draw3D.vertex(x, y, z, color);
         ring(x, y, z, size, a0, edge);
         ring(x, y, z, size, a1, edge);
         ring(x, y, z, size, a2, edge);
      }
   }

   /** 镜头平面上偏移 (u, v) 的一个顶点（需先 beginBillboards）。 */
   public static void billboardVertex(double x, double y, double z, double u, double v, int color) {
      Draw3D.vertex(x + RIGHT.x * u + UP.x * v, y + RIGHT.y * u + UP.y * v, z + RIGHT.z * u + UP.z * v, color);
   }

   private static void ring(double x, double y, double z, double size, double a, int color) {
      double c = Math.cos(a) * size, s = Math.sin(a) * size;
      Draw3D.vertex(x + RIGHT.x * c + UP.x * s, y + RIGHT.y * c + UP.y * s, z + RIGHT.z * c + UP.z * s, color);
   }
}
