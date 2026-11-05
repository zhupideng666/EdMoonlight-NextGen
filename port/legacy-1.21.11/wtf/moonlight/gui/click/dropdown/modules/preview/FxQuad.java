// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

/**
 * 特效预览（TargetESP / JumpCircles / DashTrail / HitBubbles 等）共用的小工具：按名字读模块的私有设置、
 * 四角异色的贴图方块、纯“加光”混合、线性过滤的贴图绑定、实心小圆点。只在 {@link Fx3D} 的 fx 回调里用。
 */
final class FxQuad {
   private FxQuad() {
   }

   /** 模块的设置大多是 private 字段：按设置名取（Module.getValue 忽略大小写），找不到返回 null，调用方给默认值。 */
   @SuppressWarnings("unchecked")
   static <V extends Value> V setting(Module m, String name, Class<V> type) {
      Value v = m.getValue(name);
      return type.isInstance(v) ? (V)v : null;
   }

   /**
    * 当前平面（xy，+y 向上）里以 (cx, cy) 为中心、边长 size 的贴图方块，绕中心转 rotate 度（逆时针为正），
    * 四角颜色：左上 / 左下 / 右下 / 右上。贴图须已绑定、纹理已开。
    */
   static void quad(float cx, float cy, float size, float rotate, int tl, int bl, int br, int tr) {
      float h = size / 2.0F;
      double a = Math.toRadians(rotate);
      float cos = (float)Math.cos(a);
      float sin = (float)Math.sin(a);
      GL11.glBegin(GL11.GL_QUADS);
      vertex(cx, cy, -h, h, cos, sin, 0.0F, 0.0F, tl);
      vertex(cx, cy, -h, -h, cos, sin, 0.0F, 1.0F, bl);
      vertex(cx, cy, h, -h, cos, sin, 1.0F, 1.0F, br);
      vertex(cx, cy, h, h, cos, sin, 1.0F, 0.0F, tr);
      GL11.glEnd();
   }

   private static void vertex(float cx, float cy, float lx, float ly, float cos, float sin, float u, float v, int argb) {
      Fx3D.color(argb);
      GL11.glTexCoord2f(u, v);
      GL11.glVertex3f(cx + lx * cos - ly * sin, cy + lx * sin + ly * cos, 0.0F);
   }

   /**
    * 纯加光：颜色按 SRC_ALPHA, ONE 叠加，且不写 alpha 通道。游戏里这些发光贴图就是加色画上去的（黑底 jpeg 帧也不会盖出黑块）；
    * 不写 alpha 才能让离屏帧缓冲按预乘贴回时同样只“加亮”舞台。与 {@link #endGlow} 配对。
    */
   static void beginGlow() {
      Fx3D.additiveBlend();
      GlStateManager.colorMask(true, true, true, false);
   }

   static void endGlow() {
      GlStateManager.colorMask(true, true, true, true);
      Fx3D.normalBlend();
   }

   /** 绑定贴图并临时改成线性过滤（缩得很小的发光贴图不出锯齿），draw 完恢复原过滤方式，不影响游戏里的同一张贴图。 */
   static void withTexture(Identifier tex, Runnable draw) {
      wtf.moonlight.util.render.RenderUtil.bindTexture(tex);
      GlStateManager.enableTexture2D();
      int min = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
      int mag = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
      try {
         draw.run();
      } finally {
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, min);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, mag);
         GlStateManager.disableTexture2D();
      }
   }

   /** 当前平面里的实心圆（与 RenderUtil.drawFilledCircleNoGL 同形），半径 r。纹理须关闭。 */
   static void dot(float cx, float cy, float r, int argb) {
      Fx3D.color(argb);
      GL11.glBegin(GL11.GL_TRIANGLE_FAN);
      GL11.glVertex3f(cx, cy, 0.0F);
      for (int i = 0; i <= 24; i++) {
         double a = Math.PI * 2.0 * i / 24.0;
         GL11.glVertex3f(cx + (float)Math.cos(a) * r, cy + (float)Math.sin(a) * r, 0.0F);
      }

      GL11.glEnd();
   }

   /** 0..1 夹紧。 */
   static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }
}
