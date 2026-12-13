package wtf.moonlight.module.impl.visual;

import java.awt.Color;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import wtf.moonlight.Client;
import wtf.moonlight.gui.modern.ModernHud;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.Projection;

/**
 * Modern (NTE 1.0-SNAPSHOT) TargetMarker 的四种样式，照搬 cn.modern.module.impl.render.TargetMarker：
 * 把目标碰撞箱 8 个角投到屏幕得到 2D 框，再在 2D 里画——
 * Box：黑描边 + 四边主题色细线；Circle：两条上下浮动的椭圆之间渐变带；
 * Fire Fly：三条绕目标的光点尾迹（Length / Factor / Shaking / Amplitude）；Nurik Zapen：旋转贴图（Sync / Rainbow / White）。
 */
final class ModernTargetMarker implements InstanceAccess {
   static final String BOX = "Box (Modern)";
   static final String CIRCLE = "Circle (Modern)";
   static final String FIRE_FLY = "Fire Fly (Modern)";
   static final String NURIK = "Nurik Zapen (Modern)";
   private static final Identifier NURIK_TEXTURE = Client.id("texture/targetesp/nurik_zapen.png");
   private static float circleStep;
   private static float prevCircleStep;
   private static float rotation;

   private ModernTargetMarker() {
   }

   static boolean is(String mode) {
      return BOX.equals(mode) || CIRCLE.equals(mode) || FIRE_FLY.equals(mode) || NURIK.equals(mode);
   }

  /** Modern 在 Render3D 里推进 Circle 的相位。 */
   static void tick3D(String mode) {
      if (CIRCLE.equals(mode)) {
         prevCircleStep = circleStep;
         circleStep += 0.05F;
      }
   }

  /** 屏幕框 {minX, minY, maxX, maxY}；不在视野里返回 null。 */
   private static float[] project(LivingEntity e, float pt) {
      double x = Mth.lerp(pt, e.xOld, e.getX());
      double y = Mth.lerp(pt, e.yOld, e.getY());
      double z = Mth.lerp(pt, e.zOld, e.getZ());
      AABB box = e.getBoundingBox().move(x - e.getX(), y - e.getY(), z - e.getZ()).inflate(0.1, 0.1, 0.1);
      float minX = Float.MAX_VALUE;
      float minY = Float.MAX_VALUE;
      float maxX = -Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      boolean visible = false;
      double[] xs = {box.minX, box.maxX};
      double[] ys = {box.minY, box.maxY};
      double[] zs = {box.minZ, box.maxZ};
      for (double cx : xs) {
         for (double cy : ys) {
            for (double cz : zs) {
               float[] s = Projection.project2D(cx, cy, cz);
               if (s != null && s[2] > 0.0F && s[2] < 1.0F) {
                  minX = Math.min(minX, s[0]);
                  minY = Math.min(minY, s[1]);
                  maxX = Math.max(maxX, s[0]);
                  maxY = Math.max(maxY, s[1]);
                  visible = true;
               }
            }
         }
      }

      return visible ? new float[]{minX, minY, maxX, maxY} : null;
   }

   static void render2D(String mode, LivingEntity target, float pt, String colorMode, int length, int factor, float shaking, float amplitude) {
      if (target == null || target.isRemoved() || !target.isAlive() || target.getHealth() <= 0.0F) {
         return;
      }

      float[] b = project(target, pt);
      if (b == null) {
         return;
      }

      switch (mode) {
         case BOX -> box(b);
         case CIRCLE -> circle(b, pt);
         case FIRE_FLY -> fireFly(target, b, pt, length, factor, shaking, amplitude);
         case NURIK -> nurik(b, colorMode);
         default -> {
         }
      }
   }

   private static void box(float[] b) {
      float x = b[0];
      float y = b[1];
      float right = b[2];
      float bottom = b[3];
      float w = right - x;
      float h = bottom - y;
      RenderUtil.drawRect(x - 0.5F, y - 0.5F, w + 1.0F, 1.5F, 0xFF000000);
      RenderUtil.drawRect(x - 0.5F, bottom - 1.0F, w + 1.0F, 1.5F, 0xFF000000);
      RenderUtil.drawRect(x - 0.5F, y + 1.0F, 1.5F, h - 2.0F, 0xFF000000);
      RenderUtil.drawRect(right - 1.0F, y + 1.0F, 1.5F, h - 2.0F, 0xFF000000);
      RenderUtil.drawRect(x, y, w, 0.5F, ModernHud.color(1, 255));
      RenderUtil.drawRect(x, y, 0.5F, h, ModernHud.color(2, 255));
      RenderUtil.drawRect(x, bottom - 0.5F, w, 0.5F, ModernHud.color(3, 255));
      RenderUtil.drawRect(right - 0.5F, y, 0.5F, h, ModernHud.color(4, 255));
   }

   private static void circle(float[] b, float pt) {
      double step = Mth.lerp(pt, prevCircleStep, circleStep);
      float lowerPhase = (float)(Math.abs(1.0 + Math.sin(step - 0.45F)) * 0.5);
      float upperPhase = (float)(Math.abs(1.0 + Math.sin(step)) * 0.5);
      float width = b[2] - b[0];
      float height = b[3] - b[1];
      float cx = (b[0] + b[2]) * 0.5F;
      float lowerY = b[3] - lowerPhase * height;
      float upperY = b[3] - upperPhase * height;
      float rx = Math.max(3.0F, width * 0.72F);
      float ry = Math.max(1.25F, width * 0.18F);
      int upper = ModernHud.color(0, 170);
      int lower = ModernHud.color(10, 0);
      for (int i = 0; i < 60; i++) {
         double a0 = Math.PI * 2 * i / 60.0;
         double a1 = Math.PI * 2 * (i + 1) / 60.0;
         float c0 = (float)Math.cos(a0);
         float s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1);
         float s1 = (float)Math.sin(a1);
         Draw2D.quad(
            cx + c0 * rx, upperY + s0 * ry,
            cx + c1 * rx, upperY + s1 * ry,
            cx + c1 * rx, lowerY + s1 * ry,
            cx + c0 * rx, lowerY + s0 * ry,
            upper, upper, lower, lower
         );
      }
   }

   private static void fireFly(LivingEntity target, float[] b, float pt, int length, int factor, float shaking, float amplitude) {
      int espLength = Math.max(1, length);
      int espFactor = Math.max(1, factor);
      float age = Mth.lerp(pt, target.tickCount - 1, target.tickCount);
      float width = b[2] - b[0];
      float height = b[3] - b[1];
      float cx = (b[0] + b[2]) * 0.5F;
      float cy = (b[1] + b[3]) * 0.5F;
      float orbitX = Math.max(5.0F, width * 0.72F);
      float orbitY = Math.max(2.0F, width * 0.16F);
      float waveScale = Math.max(4.0F, height * 0.18F);
      float baseSize = Math.max(1.5F, width * 0.09F);
      for (int arm = 0; arm < 3; arm++) {
         for (int i = 0; i <= espLength; i++) {
            double degrees = ((i / 1.5F + age) * espFactor + arm * 120.0F) % (espFactor * 360.0F);
            double radians = Math.toRadians(degrees);
            double wave = Math.sin(Math.toRadians(age * 2.5F + i * (arm + 1.0F)) * amplitude) / shaking;
            float offset = (float)i / espLength;
            float x = cx + (float)Math.cos(radians) * orbitX;
            float y = cy + (float)Math.sin(radians) * orbitY - (float)wave * waveScale;
            float size = Math.max(baseSize * offset, baseSize * 0.8F);
            int alpha = Math.round(offset * 255.0F);
            int rgb = ModernHud.color(0, alpha);
            int glow = ModernHud.withAlpha(rgb, Math.round(alpha * 0.22F));
            RenderUtil.drawRect(x - size, y - size, size * 2.0F, size * 2.0F, glow);
            RenderUtil.drawRect(x - size * 0.42F, y - size * 0.42F, size * 0.84F, size * 0.84F, rgb);
         }
      }
   }

   private static void nurik(float[] b, String colorMode) {
      rotation += 0.05F;
      float width = b[2] - b[0];
      float cx = (b[0] + b[2]) * 0.5F;
      float cy = (b[1] + b[3]) * 0.5F;
      float half = Math.max(12.0F, width * 1.7F) * 0.5F;
      int[] c = colors(colorMode);
      float cos = (float)Math.cos(rotation);
      float sin = (float)Math.sin(rotation);
  // 角点（未旋转）：左上、左下、右下、右上
      float[][] p = {{-half, -half}, {-half, half}, {half, half}, {half, -half}};
      float[] xs = new float[4];
      float[] ys = new float[4];
      for (int i = 0; i < 4; i++) {
         xs[i] = cx + p[i][0] * cos - p[i][1] * sin;
         ys[i] = cy + p[i][0] * sin + p[i][1] * cos;
      }

      Draw2D.texturedQuad(RenderUtil.texture(NURIK_TEXTURE),
         xs[0], ys[0], 0.0F, 0.0F, c[0],
         xs[1], ys[1], 0.0F, 1.0F, c[1],
         xs[2], ys[2], 1.0F, 1.0F, c[2],
         xs[3], ys[3], 1.0F, 0.0F, c[3]);
   }

   private static int[] colors(String colorMode) {
      if ("Rainbow".equals(colorMode)) {
         float hue = System.currentTimeMillis() * 0.001F % 1.0F;
         return new int[]{
            ModernHud.withAlpha(Color.HSBtoRGB(hue, 1.0F, 1.0F), 200),
            ModernHud.withAlpha(Color.HSBtoRGB((hue + 0.35F) % 1.0F, 1.0F, 1.0F), 200),
            ModernHud.withAlpha(Color.HSBtoRGB((hue + 0.7F) % 1.0F, 1.0F, 1.0F), 200),
            ModernHud.withAlpha(Color.HSBtoRGB((hue + 0.05F) % 1.0F, 1.0F, 1.0F), 200)
         };
      }

      int c = "Sync".equals(colorMode) ? ModernHud.color(0, 120) : 0x78FFFFFF;
      return new int[]{c, c, c, c};
   }
}
