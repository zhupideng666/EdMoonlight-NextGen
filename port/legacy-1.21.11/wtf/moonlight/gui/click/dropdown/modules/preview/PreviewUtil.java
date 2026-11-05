// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.display.Interface;

/** 预览共用的小工具：舞台底、颜色、在 HUD 坐标系里画原生 HUD、状态复位。 */
public final class PreviewUtil {
   private PreviewUtil() {
   }

   public static <M extends Module> M module(Class<M> c) {
      return Client.INSTANCE.getModuleManager().getModule(c);
   }

   /** Interface 的主题色（随 Color Mode 变化）；counter 用于渐变 / 彩虹的偏移。 */
   public static int theme(int counter) {
      return module(Interface.class).color(counter);
   }

   public static Color withAlpha(Color c, float a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, Math.round(c.getAlpha() * a))));
   }

   public static int withAlpha(int argb, float a) {
      int al = argb >>> 24;
      return Math.max(0, Math.min(255, Math.round(al * a))) << 24 | argb & 0xFFFFFF;
   }

   /** GL 颜色（乘整体透明度）。 */
   public static void color(int argb, float alpha) {
      GlStateManager.color((argb >> 16 & 255) / 255.0F, (argb >> 8 & 255) / 255.0F, (argb & 255) / 255.0F, (argb >>> 24) / 255.0F * alpha);
   }

   /**
    * 舞台底：上浅下深的夜空 + 十几颗缓慢闪烁的星（位置按序号固定，不随机抖动）。克制：星很小、很淡。
    */
   public static void drawNightStage(float x, float y, float w, float h, long now) {
      Color accent = DropdownStyle.accent();
      DropdownStyle.gradientRound(x, y, w, h, 6.0F,
         new Color(6, 7, 12, 150), withAlpha(accent, 0.11F), new Color(6, 7, 12, 150), withAlpha(accent, 0.05F));
      int stars = Math.max(6, Math.round(w * h / 1600.0F));
      for (int i = 0; i < stars; i++) {
         float fx = fract((float)Math.sin(i * 12.9898F) * 43758.547F);
         float fy = fract((float)Math.sin(i * 78.233F) * 12345.678F);
         float sx = x + 6.0F + fx * (w - 12.0F);
         float sy = y + 18.0F + fy * fy * (h - 30.0F) * 0.75F;
         float tw = 0.5F + 0.5F * (float)Math.sin(now / 900.0 + i * 1.7);
         float size = i % 5 == 0 ? 1.2F : 0.8F;
         DropdownStyle.round(sx, sy, size, size, size / 2.0F, DropdownStyle.white(Math.round(24 + 50 * tw)));
      }
   }

   private static float fract(float v) {
      return v - (float)Math.floor(v);
   }

   /** 每个预览画完后复位常用 GL 状态，防止某个预览漏恢复影响后面的界面。 */
   static void resetState() {
      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.disableDepth();
      GlStateManager.depthMask(true);
      GlStateManager.enableAlpha();
      GlStateManager.alphaFunc(516, 0.1F);
      GlStateManager.disableLighting();
      GlStateManager.enableCull();
      GL11.glShadeModel(GL11.GL_FLAT);
      GL11.glLineWidth(1.0F);
      // 先作废颜色缓存再设白色：预览里复用的模块代码 / Tessellator 顶点色会改 GL 当前色而不经过缓存
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   /** 虚拟坐标 → HUD（ScaledResolution）坐标的比例。 */
   public static float hudScale(DropdownGUI gui) {
      return gui.getPixelScale() / new ScaledResolution(Minecraft.getInstance()).getScaleFactor();
   }

   /**
    * 在 HUD 坐标系里画原生 HUD（水印、TargetHUD 等现成的绘制代码）：内容原点 (0,0) 落在虚拟坐标 (vx, vy)，
    * 再整体缩放 fit 倍（1 = 与游戏里同样大小）。这些绘制不吃卡片透明度，配合 {@link Preview.Stage#solid()} 使用。
    */
   public static void inHud(DropdownGUI gui, float vx, float vy, float fit, Runnable draw) {
      float k = hudScale(gui);
      GlStateManager.pushMatrix();
      GlStateManager.translate(vx, vy, 0.0F);
      GlStateManager.scale(fit / k, fit / k, 1.0F);
      try {
         draw.run();
      } finally {
         GlStateManager.popMatrix();
         resetState();
      }
   }
}
