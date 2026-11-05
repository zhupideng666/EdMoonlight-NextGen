// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.resources.Identifier;

import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;

/**
 * 场景里的 3D 图元（模型空间：原点 = 脚底，单位 = 格，x 右、y 上、z 朝镜头）。只在 {@link Scene#render} 的 fx / {@link Scene#overlay} 里用。
 * 混合方式已设好：画进离屏帧缓冲时颜色按 SRC_ALPHA 混合、alpha 按 ONE 累加（预乘），贴回舞台后半透明效果的颜色正确。
 */
public final class Fx3D {
   /** 额外乘的透明度（直接画到屏幕时 = 卡片透明度）。 */
   static float alpha = 1.0F;
   private static boolean offscreen;
   /** 场景当前视角（billboard 用），由 begin 前的 Scene 设置。 */
   static float viewYaw;
   static float viewPitch;

   private Fx3D() {
   }

   static void begin(boolean toOffscreen) {
      offscreen = toOffscreen;
      GlStateManager.disableLighting();
      GlStateManager.disableTexture2D();
      GlStateManager.disableCull();
      GlStateManager.enableBlend();
      normalBlend();
      GlStateManager.disableAlpha();
      GlStateManager.depthMask(false);
      GL11.glShadeModel(GL11.GL_SMOOTH);
   }

   static void end() {
      GL11.glShadeModel(GL11.GL_FLAT);
      GlStateManager.depthMask(true);
      GlStateManager.enableAlpha();
      GlStateManager.enableCull();
      GlStateManager.enableTexture2D();
      GlStateManager.blendFunc(770, 771);
      GL11.glLineWidth(1.0F);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   /** 普通半透明混合。 */
   public static void normalBlend() {
      if (offscreen) {
         GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
      } else {
         GlStateManager.blendFunc(770, 771);
      }
   }

   /** 加色混合（光晕、粒子发光）。 */
   public static void additiveBlend() {
      if (offscreen) {
         GlStateManager.tryBlendFuncSeparate(770, 1, 1, 771);
      } else {
         GlStateManager.blendFunc(770, 1);
      }
   }

   /** 关闭 / 打开深度测试：关掉后效果画在身体前面（透视）。 */
   public static void depth(boolean test) {
      if (test) {
         GlStateManager.enableDepth();
      } else {
         GlStateManager.disableDepth();
      }
   }

   /**
    * 必须走 GlStateManager：直接 glColor4f 会让它的颜色缓存与真实 GL 状态不一致，之后渲染玩家 / 文字时
    * GlStateManager.color(白) 以为已经是白色而跳过，结果皮肤和界面文字都被染成预览最后用的颜色。
    */
   public static void color(int argb) {
      GlStateManager.color((argb >> 16 & 255) / 255.0F, (argb >> 8 & 255) / 255.0F, (argb & 255) / 255.0F, (argb >>> 24) / 255.0F * alpha);
   }

   /** 线宽（虚拟单位，自动换算物理像素）。 */
   public static void lineWidth(float units) {
      GL11.glLineWidth(Math.max(1.0F, units * DropdownGUI.currentPixelScale()));
   }

   /** 水平圆盘（xz 平面，高度 y），中心色 → 边缘色渐变。 */
   public static void disc(float x, float y, float z, float r, int center, int edge) {
      GL11.glBegin(GL11.GL_TRIANGLE_FAN);
      color(center);
      GL11.glVertex3f(x, y, z);
      color(edge);
      for (int i = 0; i <= 48; i++) {
         double a = Math.PI * 2.0 * i / 48.0;
         GL11.glVertex3f(x + (float)Math.cos(a) * r, y, z + (float)Math.sin(a) * r);
      }

      GL11.glEnd();
   }

   /** 水平圆环（xz 平面），内外两圈各自的颜色，可做柔边。 */
   public static void ring(float x, float y, float z, float inner, float outer, int innerColor, int outerColor) {
      GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
      for (int i = 0; i <= 64; i++) {
         double a = Math.PI * 2.0 * i / 64.0;
         float cos = (float)Math.cos(a);
         float sin = (float)Math.sin(a);
         color(innerColor);
         GL11.glVertex3f(x + cos * inner, y, z + sin * inner);
         color(outerColor);
         GL11.glVertex3f(x + cos * outer, y, z + sin * outer);
      }

      GL11.glEnd();
   }

   /** 连线：pts 为 {x, y, z} 数组，colors 与点一一对应（可为单色数组长度 1）。 */
   public static void strip(float[][] pts, int[] colors, float width) {
      lineWidth(width);
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GL11.glBegin(GL11.GL_LINE_STRIP);
      for (int i = 0; i < pts.length; i++) {
         color(colors[Math.min(i, colors.length - 1)]);
         GL11.glVertex3f(pts[i][0], pts[i][1], pts[i][2]);
      }

      GL11.glEnd();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
   }

   /** 轴对齐盒子：填充面（fill 的 alpha 为 0 则不填）+ 棱线（line 的 alpha 为 0 则不画）。 */
   public static void box(float x0, float y0, float z0, float x1, float y1, float z1, int fill, int line, float width) {
      if (fill >>> 24 != 0) {
         color(fill);
         GL11.glBegin(GL11.GL_QUADS);
         float[][] f = {{x0, y0, z0, x1, y0, z1}, {x0, y1, z0, x1, y1, z1}};
         for (float[] q : f) {
            GL11.glVertex3f(q[0], q[1], q[2]);
            GL11.glVertex3f(q[3], q[1], q[2]);
            GL11.glVertex3f(q[3], q[4], q[5]);
            GL11.glVertex3f(q[0], q[4], q[5]);
         }

         quad(x0, y0, z0, x1, y1, z0);
         quad(x0, y0, z1, x1, y1, z1);
         quadX(x0, y0, z0, y1, z1);
         quadX(x1, y0, z0, y1, z1);
         GL11.glEnd();
      }

      if (line >>> 24 != 0) {
         lineWidth(width);
         color(line);
         GL11.glBegin(GL11.GL_LINES);
         float[] xs = {x0, x1};
         float[] ys = {y0, y1};
         float[] zs = {z0, z1};
         for (float yy : ys) {
            for (float zz : zs) {
               GL11.glVertex3f(x0, yy, zz);
               GL11.glVertex3f(x1, yy, zz);
            }

            for (float xx : xs) {
               GL11.glVertex3f(xx, yy, z0);
               GL11.glVertex3f(xx, yy, z1);
            }
         }

         for (float xx : xs) {
            for (float zz : zs) {
               GL11.glVertex3f(xx, y0, zz);
               GL11.glVertex3f(xx, y1, zz);
            }
         }

         GL11.glEnd();
      }
   }

   private static void quad(float x0, float y0, float z, float x1, float y1, float z2) {
      GL11.glVertex3f(x0, y0, z);
      GL11.glVertex3f(x1, y0, z);
      GL11.glVertex3f(x1, y1, z);
      GL11.glVertex3f(x0, y1, z);
   }

   private static void quadX(float x, float y0, float z0, float y1, float z1) {
      GL11.glVertex3f(x, y0, z0);
      GL11.glVertex3f(x, y0, z1);
      GL11.glVertex3f(x, y1, z1);
      GL11.glVertex3f(x, y1, z0);
   }

   /** 在 (x, y, z) 处转成正对镜头的平面（xy 平面，+y 向上），后续按 2D 画；与 {@link #endBillboard} 配对。 */
   public static void billboard(float x, float y, float z) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, z);
      GlStateManager.rotate(-viewYaw, 0.0F, 1.0F, 0.0F);
      GlStateManager.rotate(-viewPitch, 1.0F, 0.0F, 0.0F);
   }

   public static void endBillboard() {
      GlStateManager.popMatrix();
   }

   /** 正对镜头的贴图方块（中心 (x,y,z)，边长 size 格），颜色乘 argb。 */
   public static void sprite(Identifier tex, float x, float y, float z, float size, int argb) {
      billboard(x, y, z);
      GlStateManager.enableTexture2D();
      wtf.moonlight.util.render.RenderUtil.bindTexture(tex);
      color(argb);
      float h = size / 2.0F;
      GL11.glBegin(GL11.GL_QUADS);
      GL11.glTexCoord2f(0.0F, 0.0F);
      GL11.glVertex3f(-h, h, 0.0F);
      GL11.glTexCoord2f(0.0F, 1.0F);
      GL11.glVertex3f(-h, -h, 0.0F);
      GL11.glTexCoord2f(1.0F, 1.0F);
      GL11.glVertex3f(h, -h, 0.0F);
      GL11.glTexCoord2f(1.0F, 0.0F);
      GL11.glVertex3f(h, h, 0.0F);
      GL11.glEnd();
      GlStateManager.disableTexture2D();
      endBillboard();
   }
}
