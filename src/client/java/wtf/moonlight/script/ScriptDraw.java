package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * 2D 绘制状态：脚本的平移/缩放（用来算裁剪区和模糊遮罩的屏幕坐标）、裁剪层数、
 * draw.panel / draw.blur / draw.shadow 记下的遮罩（下一帧 PostProcessing 的模糊/阴影阶段重画）。
 * 只在主线程用。
 */
final class ScriptDraw {
   static final Minecraft mc = Minecraft.getInstance();
  /** 当前局部坐标 → 屏幕坐标：screen = offset + local * scale。 */
   static float ox;
   static float oy;
   static float scale = 1.0F;
   private static final float[] stack = new float[3 * 64];
   private static int depth;
   private static int baseDepth;
   private static int scissors;
   static ScaledResolution sr;

  /** 一个遮罩：屏幕坐标的圆角矩形；blur / shadow 表示参与哪个阶段。 */
   record Mask(Script owner, float x, float y, float w, float h, float r, boolean blur, boolean shadow) {
   }

   private static final List<Mask> masks = new ArrayList<>();

   private ScriptDraw() {
   }

   static ScaledResolution res() {
      if (sr == null) {
         sr = new ScaledResolution(mc);
      }

      return sr;
   }

  /** 每帧 Render2D 开头：清遮罩、刷新缩放分辨率。 */
   static void beginFrame(ScaledResolution res) {
      sr = res;
      masks.clear();
      ox = 0.0F;
      oy = 0.0F;
      scale = 1.0F;
      depth = 0;
   }

  /** 一次脚本绘制回调之前（HUD 元素传入左上角和缩放，其余传 0,0,1）。 */
   static void beginLocal(float x, float y, float k) {
      GlStateManager.pushMatrix();
      if (x != 0.0F || y != 0.0F) {
         GlStateManager.translate(x, y, 0.0F);
      }

      if (k != 1.0F) {
         GlStateManager.scale(k, k, 1.0F);
      }

      ox = x;
      oy = y;
      scale = k;
      baseDepth = depth;
      scissors = 0;
   }

  /**
  * 外层已经做了以 (x, y) 为原点、k 倍的 GL 缩放（WidgetManager 的 Scale）：GL 上只平移到 (x, y)，
  * 记下的屏幕变换是 offset = (x, y)、scale = k（裁剪区和模糊遮罩要用）。
  */
   static void beginLocalTracked(float x, float y, float k) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, 0.0F);
      ox = x;
      oy = y;
      scale = k;
      baseDepth = depth;
      scissors = 0;
   }

  /** 回调之后：补齐脚本忘了 pop 的矩阵、关掉忘了关的裁剪，恢复颜色。 */
   static void endLocal() {
      while (scissors > 0) {
         endScissor();
      }

      while (depth > baseDepth) {
         pop();
      }

      GlStateManager.popMatrix();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.enableTexture2D();
      ox = 0.0F;
      oy = 0.0F;
      scale = 1.0F;
   }

   static void push() {
      if (depth >= 64) {
         throw Js.error("draw.push: too deep (missing draw.pop?)");
      }

      stack[depth * 3] = ox;
      stack[depth * 3 + 1] = oy;
      stack[depth * 3 + 2] = scale;
      depth++;
      GlStateManager.pushMatrix();
   }

   static void pop() {
      if (depth <= baseDepth) {
         return;
      }

      depth--;
      ox = stack[depth * 3];
      oy = stack[depth * 3 + 1];
      scale = stack[depth * 3 + 2];
      GlStateManager.popMatrix();
   }

   static void translate(float x, float y) {
      ox += x * scale;
      oy += y * scale;
      GlStateManager.translate(x, y, 0.0F);
   }

   static void scale(float k) {
      scale *= k;
      GlStateManager.scale(k, k, 1.0F);
   }

  /** 局部坐标的裁剪区（不支持旋转后的裁剪）。 */
   static void scissor(float x, float y, float w, float h) {
      float f = res().getScaleFactor();
      int px = Math.round((ox + x * scale) * f);
      int py = Math.round(mc.getWindow().getHeight() - (oy + (y + h) * scale) * f);
      wtf.moonlight.util.render.RenderUtil.startGlScissorPhysical(px, py, Math.max(0, Math.round(w * scale * f)), Math.max(0, Math.round(h * scale * f)));
      scissors++;
   }

   static void endScissor() {
      if (scissors > 0) {
         scissors--;
         wtf.moonlight.util.render.RenderUtil.stopGlScissor();
      }
   }

   static void mask(Script owner, float x, float y, float w, float h, float r, boolean blur, boolean shadow) {
      masks.add(new Mask(owner, ox + x * scale, oy + y * scale, w * scale, h * scale, r * scale, blur, shadow));
   }

  /** PostProcessing 的模糊（blur=true）/ 阴影阶段：把本帧记下的遮罩画进模板。 */
   static void drawMasks(boolean blurPass) {
      if (masks.isEmpty()) {
         return;
      }

      java.awt.Color shadow = new java.awt.Color(ui().bgColor(), true);
      for (Mask m : masks) {
         if (blurPass ? m.blur() : m.shadow()) {
            RoundedUtil.drawRound(m.x(), m.y(), m.w(), m.h(), m.r(), blurPass ? java.awt.Color.WHITE : shadow);
         }
      }

      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   static boolean hasMasks() {
      return !masks.isEmpty();
   }

   static void release(Script script) {
      masks.removeIf(m -> m.owner() == script);
      ScriptImages.release(script);
   }

   static Interface ui() {
      return Client.INSTANCE.getModuleManager().getModule(Interface.class);
   }

  /** 鼠标在当前局部坐标系里的位置。 */
   static float[] mouseLocal() {
      float[] m = mouseScreen();
      return new float[]{(m[0] - ox) / scale, (m[1] - oy) / scale};
   }

   static float[] mouseScreen() {
      ScaledResolution r = res();
      float f = r.getScaleFactor();
  // 26.2：MouseHandler 给的是窗口坐标（原点左上），直接换成 GUI 坐标
      return new float[]{(float)mc.mouseHandler.getScaledXPos(mc.getWindow()), (float)mc.mouseHandler.getScaledYPos(mc.getWindow())};
   }

  /** 原始 GL 画线 / 多边形之前（关纹理、开混合）。 */
   static void beginShape(int color) {
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GlStateManager.color((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, (color >>> 24) / 255.0F);
   }

   static void endShape() {
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
      GlStateManager.enableTexture2D();
      GlStateManager.disableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }
}
