package wtf.moonlight.module.impl.visual.classic;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Classic的 Line / Prime 两种轨迹，按同样的绘制顺序实现绘制。
 * 原版 GL11.glEnable/glDisable(blend/texture2D) 改为 GlStateManager，避免缓存失步。
 * Sync 颜色：HUD.mainColor → Interface color(0)。
 */
public final class ClassicTrail implements InstanceAccess {
   private final List<Vec3> path = new ArrayList<>();

   public void clear() {
      this.path.clear();
   }

  // EventMotion pre：位置变了就记一个点，超出数量从头删
   public void onPreMotion(int particleAmount) {
      if (mc.player.xOld != mc.player.getX() || mc.player.yOld != mc.player.getY() || mc.player.zOld != mc.player.getZ()) {
         this.path.add(new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
      }

      while (this.path.size() > particleAmount) {
         this.path.remove(0);
      }
   }

   public void render(String mode, boolean seeThroughWalls, Color first, Color second) {
      int i = 0;
      switch (mode) {
         case "Prime (Classic)": {
            if (seeThroughWalls) {
               GlStateManager.disableDepth();
            } else {
  // 仿真层不处理深度开关；Draw3D 默认穿墙，不穿墙时显式打开深度测试
               Draw3D.depthTest(true);
            }

            GlStateManager.enableBlend();
            GlStateManager.disableTexture2D();
            GL11.glEnable(2848);
            GlStateManager.blendFunc(770, 771);

            for (Vec3 v : this.path) {
               i++;
               boolean draw = true;
               double x = v.x - Draw3D.cameraPos().x;
               double y = v.y - Draw3D.cameraPos().y;
               double z = v.z - Draw3D.cameraPos().z;
               double distanceFromPlayer = Math.sqrt(mc.player.distanceToSqr(v.x, v.y - 1.0, v.z));
               int quality = (int)(distanceFromPlayer * 4.0 + 10.0);
               if (quality > 350) {
                  quality = 350;
               }

               if (i % 10 != 0 && distanceFromPlayer > 25.0) {
                  draw = false;
               }

               if (i % 3 == 0 && distanceFromPlayer > 15.0) {
                  draw = false;
               }

               if (draw) {
                  GlStateManager.pushMatrix();
                  GlStateManager.translate(x, y, z);
                  GlStateManager.scale(-0.06F, -0.06F, -0.06F);
                  GlStateManager.rotate(-mc.gameRenderer.mainCamera().yRot(), 0.0F, 1.0F, 0.0F);
                  GlStateManager.rotate(mc.gameRenderer.mainCamera().xRot(), 1.0F, 0.0F, 0.0F);
                  Color c = interpolateColorsBackAndForth(7, 3 + i * 20, first, second);
                  drawFilledCircleNoGL(0, -2, 0.7, ColorUtil.applyOpacity(c.getRGB(), 0.6F), quality);
                  if (distanceFromPlayer < 4.0) {
                     drawFilledCircleNoGL(0, -2, 1.4, ColorUtil.applyOpacity(c.getRGB(), 0.25F), quality);
                  }

                  if (distanceFromPlayer < 20.0) {
                     drawFilledCircleNoGL(0, -2, 2.3, ColorUtil.applyOpacity(c.getRGB(), 0.15F), quality);
                  }

                  GlStateManager.popMatrix();
               }
            }

            GL11.glDisable(2848);
            GlStateManager.enableTexture2D();
            GlStateManager.disableBlend();
            if (seeThroughWalls) {
               GlStateManager.enableDepth();
            } else {
               Draw3D.depthTest(false);
            }

  // 原版 glColor3d(255,255,255)：等同于白色复位
            GlStateManager.resetColor();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            break;
         }
         case "Line (Classic)":
            this.renderLine(first, second);
      }
   }

   private void renderLine(Color first, Color second) {
      GlStateManager.disableDepth();
      RenderUtil.setAlphaLimit(0.0F);
      resetColor();
  // GLUtil.setup2DRendering + startBlend
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.disableTexture2D();
      GL11.glEnable(2848);
      GL11.glHint(3154, 4354);
      GlStateManager.shadeModel(7425);
      GL11.glLineWidth(3.0F);
      GL11.glBegin(3);
      int count = 0;
      int alpha = 200;
      int fadeOffset = 15;

      for (Vec3 v : this.path) {
         if (fadeOffset > count) {
            alpha = count * (200 / fadeOffset);
         }

         RenderUtil.color(ColorUtil.reAlpha(interpolateColorsBackAndForth(15, count * 5, first, second), alpha).getRGB());
         double x = v.x - Draw3D.cameraPos().x;
         double y = v.y - Draw3D.cameraPos().y;
         double z = v.z - Draw3D.cameraPos().z;
         GL11.glVertex3d(x, y, z);
         count++;
      }

      GL11.glEnd();
      GL11.glDisable(2848);
      GlStateManager.shadeModel(7424);
      GL11.glLineWidth(1.0F);
  // GLUtil.end2DRendering
      GlStateManager.enableTexture2D();
      GlStateManager.disableBlend();
      GlStateManager.enableDepth();
      resetColor();
   }

  // Classic RenderUtil.drawFilledCircleNoGL（含 resetColor/setAlphaLimit/setup2DRendering）
   private static void drawFilledCircleNoGL(int x, int y, double r, int c, int quality) {
      resetColor();
      RenderUtil.setAlphaLimit(0.0F);
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.disableTexture2D();
      RenderUtil.color(c);
      GL11.glBegin(6);

      for (int i = 0; i <= 360 / quality; i++) {
         double x2 = Math.sin(i * quality * Math.PI / 180.0) * r;
         double y2 = Math.cos(i * quality * Math.PI / 180.0) * r;
         GL11.glVertex2d(x + x2, y + y2);
      }

      GL11.glEnd();
      GlStateManager.enableTexture2D();
      GlStateManager.disableBlend();
   }

  // Classic ColorUtil.interpolateColorsBackAndForth（trueColor=false）
   private static Color interpolateColorsBackAndForth(int speed, int index, Color start, Color end) {
      int angle = (int)((System.currentTimeMillis() / speed + index) % 360L);
      angle = (angle >= 180 ? 360 - angle : angle) * 2;
      return ColorUtil.interpolateColorC(start, end, angle / 360.0F);
   }

  // 裸 glColor 之后同步 GlStateManager 的颜色缓存
   private static void resetColor() {
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }
}
