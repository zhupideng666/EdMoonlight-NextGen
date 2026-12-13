package wtf.moonlight.gui.click.dropdown.modules.preview;
import wtf.moonlight.util.render.RenderUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;

import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;

/**
 * 2D 预览（Atmosphere / Camera / Brightness）共用的几个 GL 图元：渐变四边形、柔边圆、折线、贴图块。
 * 颜色都乘 {@link #alpha}（= 卡片透明度，由调用方每帧设置），所以能跟着卡片淡入淡出。画完 {@link #end} 复位。
 */
final class PreviewGl {
   static float alpha = 1.0F;

   private PreviewGl() {
   }

   static void begin(float stageAlpha) {
      alpha = stageAlpha;
      GlStateManager.disableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.disableAlpha();
      GlStateManager.disableCull();
      GL11.glShadeModel(GL11.GL_SMOOTH);
   }

   static void end() {
      GL11.glShadeModel(GL11.GL_FLAT);
      GlStateManager.enableTexture2D();
      GlStateManager.enableAlpha();
      GlStateManager.enableCull();
      GlStateManager.blendFunc(770, 771);
      GL11.glLineWidth(1.0F);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      alpha = 1.0F;
   }

   static void additive(boolean on) {
      GlStateManager.blendFunc(770, on ? 1 : 771);
   }

  /** 走 GlStateManager，保持它的颜色缓存与 GL 一致（见 Fx3D.color）。 */
   static void color(int argb) {
      GlStateManager.color((argb >> 16 & 255) / 255.0F, (argb >> 8 & 255) / 255.0F, (argb & 255) / 255.0F, (argb >>> 24) / 255.0F * alpha);
   }

  /** 竖直渐变矩形：上 top、下 bottom。 */
   static void vgrad(float x, float y, float w, float h, int top, int bottom) {
      GL11.glBegin(GL11.GL_QUADS);
      color(top);
      GL11.glVertex2f(x, y);
      color(bottom);
      GL11.glVertex2f(x, y + h);
      GL11.glVertex2f(x + w, y + h);
      color(top);
      GL11.glVertex2f(x + w, y);
      GL11.glEnd();
   }

  /** 水平渐变矩形：左 left、右 right。 */
   static void hgrad(float x, float y, float w, float h, int left, int right) {
      GL11.glBegin(GL11.GL_QUADS);
      color(left);
      GL11.glVertex2f(x, y);
      GL11.glVertex2f(x, y + h);
      color(right);
      GL11.glVertex2f(x + w, y + h);
      GL11.glVertex2f(x + w, y);
      GL11.glEnd();
   }

   static void rect(float x, float y, float w, float h, int c) {
      vgrad(x, y, w, h, c, c);
   }

  /** 柔边圆：中心 center → 边缘 edge 的径向渐变。 */
   static void disc(float cx, float cy, float r, int center, int edge) {
      GL11.glBegin(GL11.GL_TRIANGLE_FAN);
      color(center);
      GL11.glVertex2f(cx, cy);
      color(edge);
      for (int i = 0; i <= 40; i++) {
         double a = Math.PI * 2.0 * i / 40.0;
         GL11.glVertex2f(cx + (float)Math.cos(a) * r, cy + (float)Math.sin(a) * r);
      }

      GL11.glEnd();
   }

  /** 实心圆 + 约 0.75 物理像素的羽化边（抗锯齿）。 */
   static void dot(float cx, float cy, float r, int c) {
      float feather = 0.75F / Math.max(0.5F, DropdownGUI.currentPixelScale());
      disc(cx, cy, Math.max(0.1F, r - feather), c, c);
      ring(cx, cy, r - feather, r + feather, c, c & 0xFFFFFF);
   }

  /** 圆环带：内半径 r0（颜色 c0）→ 外半径 r1（颜色 c1）。 */
   static void ring(float cx, float cy, float r0, float r1, int c0, int c1) {
      GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
      for (int i = 0; i <= 40; i++) {
         double a = Math.PI * 2.0 * i / 40.0;
         float cos = (float)Math.cos(a);
         float sin = (float)Math.sin(a);
         color(c0);
         GL11.glVertex2f(cx + cos * r0, cy + sin * r0);
         color(c1);
         GL11.glVertex2f(cx + cos * r1, cy + sin * r1);
      }

      GL11.glEnd();
   }

  /** 折线 / 线段（width 为虚拟单位）。pts = {x0, y0, x1, y1, ...}。 */
   static void line(float width, int c, float... pts) {
      GL11.glLineWidth(Math.max(1.0F, width * DropdownGUI.currentPixelScale()));
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GL11.glBegin(GL11.GL_LINE_STRIP);
      color(c);
      for (int i = 0; i + 1 < pts.length; i += 2) {
         GL11.glVertex2f(pts[i], pts[i + 1]);
      }

      GL11.glEnd();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
   }

  /** 填充多边形（凸，按顺序给顶点）。 */
   static void poly(int c, float... pts) {
      GL11.glBegin(GL11.GL_POLYGON);
      color(c);
      for (int i = 0; i + 1 < pts.length; i += 2) {
         GL11.glVertex2f(pts[i], pts[i + 1]);
      }

      GL11.glEnd();
   }

  /** 方块图集里的一张贴图（如 "minecraft:blocks/stone"），颜色乘 argb。调用期间临时开纹理。 */
   static void blockSprite(String name, float x, float y, float w, float h, int argb) {
      Minecraft mc = Minecraft.getInstance();
  // 1.8 sprite names "minecraft:blocks/x" → 1.21 "minecraft:block/x"
      TextureAtlasSprite s = mc.getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.BLOCKS)
         .getSprite(Identifier.parse(name.replace(":blocks/", ":block/")));
      RenderUtil.bindTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
      texQuad(x, y, w, h, s.getU0(), s.getV0(), s.getU1(), s.getV1(), argb);
   }

  /** 一张独立贴图的 uv 子区域。 */
   static void texture(Identifier tex, float x, float y, float w, float h, float u0, float v0, float u1, float v1, int argb) {
      wtf.moonlight.util.render.RenderUtil.bindTexture(tex);
      texQuad(x, y, w, h, u0, v0, u1, v1, argb);
   }

   private static void texQuad(float x, float y, float w, float h, float u0, float v0, float u1, float v1, int argb) {
      GlStateManager.enableTexture2D();
      color(argb);
      GL11.glBegin(GL11.GL_QUADS);
      GL11.glTexCoord2f(u0, v0);
      GL11.glVertex2f(x, y);
      GL11.glTexCoord2f(u0, v1);
      GL11.glVertex2f(x, y + h);
      GL11.glTexCoord2f(u1, v1);
      GL11.glVertex2f(x + w, y + h);
      GL11.glTexCoord2f(u1, v0);
      GL11.glVertex2f(x + w, y);
      GL11.glEnd();
      GlStateManager.disableTexture2D();
   }

   static int rgb(float r, float g, float b, float a) {
      return clamp255(a) << 24 | clamp255(r) << 16 | clamp255(g) << 8 | clamp255(b);
   }

   static int lerp(int c0, int c1, float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      int a = Math.round((c0 >>> 24) + ((c1 >>> 24) - (c0 >>> 24)) * t);
      int r = Math.round((c0 >> 16 & 255) + ((c1 >> 16 & 255) - (c0 >> 16 & 255)) * t);
      int g = Math.round((c0 >> 8 & 255) + ((c1 >> 8 & 255) - (c0 >> 8 & 255)) * t);
      int b = Math.round((c0 & 255) + ((c1 & 255) - (c0 & 255)) * t);
      return a << 24 | r << 16 | g << 8 | b;
   }

   static int withAlpha(int rgb, float a) {
      return clamp255(a) << 24 | rgb & 0xFFFFFF;
   }

   private static int clamp255(float v) {
      return Math.max(0, Math.min(255, Math.round(v * 255.0F)));
   }

  /** 固定伪随机（0..1），按序号不随帧变化。 */
   static float hash(int i) {
      float v = (float)Math.sin(i * 12.9898F + 78.233F) * 43758.547F;
      return v - (float)Math.floor(v);
   }
}
