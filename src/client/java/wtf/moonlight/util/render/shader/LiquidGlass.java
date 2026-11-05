package wtf.moonlight.util.render.shader;

import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.ShaderUtil;

/**
 * ReGlass（MIT, ReStudio By RedxAx, github.com/RedxAx/ReGlass）的液态玻璃移植。
 *
 * <p>原版用解析的圆角矩形 SDF；这里 BLUR 遮罩是任意形状，所以把遮罩画进独立 FBO，
 * 半分辨率算有界距离场（distance_h/distance_v），再用 ReGlass liquid_glass_gui.fsh 的折射/色散/菲涅尔/眩光公式合成。
 * 不依赖模板缓冲。</p>
 */
public final class LiquidGlass implements InstanceAccess {
   private static ShaderUtil distanceH;
   private static ShaderUtil distanceV;
   private static ShaderUtil blur;
   private static ShaderUtil glass;
   private static boolean failed;
   private static Framebuffer mask;
   private static Framebuffer fieldA;
   private static Framebuffer fieldB;
   private static Framebuffer blurA;
   private static Framebuffer blurB;

   private static final int FIELD_UNIT = 4;
   private static final int BLUR_UNIT = 5;

   private LiquidGlass() {
   }

   public static final class Params {
      public float blurRadius = 8.0F;
      public float compression = 2.0F;
      public float thickness = 13.15F;
      public float refraction = 1.4F;
      public float bend = 1.0F;
      public float dispersion = 7.0F;
      public float fresnelRange = 39.71F;
      public float fresnelHardness = 20.0F;
      public float fresnel = 20.0F;
      public float glareRange = 30.0F;
      public float glareHardness = 20.0F;
      public float glare = 90.0F;
      public float glareAngleDeg = 135.0F;
      public float tintR;
      public float tintG;
      public float tintB;
      public float tintA;
   }

   /** 着色器能用就返回 true；编译/链接失败一次后一直返回 false，PostProcessing 退回普通模糊。 */
   public static boolean available() {
      if (failed) {
         return false;
      }

      if (glass == null) {
         distanceH = new ShaderUtil("moonlight/shader/reglass/distance_h.frag");
         distanceV = new ShaderUtil("moonlight/shader/reglass/distance_v.frag");
         blur = new ShaderUtil("moonlight/shader/reglass/blur.frag");
         glass = new ShaderUtil("moonlight/shader/reglass/glass.frag");
         if (distanceH.getProgramID() == 0 || distanceV.getProgramID() == 0 || blur.getProgramID() == 0 || glass.getProgramID() == 0) {
            failed = true;
            org.apache.logging.log4j.LogManager.getLogger("EdMoonlight Render").warn("[LiquidGlass] shader unavailable, falling back to frosted blur");
            return false;
         }
      }

      return true;
   }

   /** 之后的 BLUR 遮罩绘制写进遮罩 FBO（任何 alpha > 0 的像素都算玻璃，对应原来的模板写入）。 */
   public static void beginMask() {
      mask = RenderUtil.createFrameBuffer(mask, false);
      mask.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
      mask.framebufferClear();
      mask.bindFramebuffer(true);
   }

   public static void render(Params p) {
      mask.unbindFramebuffer();
      int w = mc.displayWidth;
      int h = mc.displayHeight;
      int fw = Math.max(1, w / 2);
      int fh = Math.max(1, h / 2);
      fieldA = ensure(fieldA, fw, fh);
      fieldB = ensure(fieldB, fw, fh);
      blurA = ensure(blurA, fw, fh);
      blurB = ensure(blurB, fw, fh);

      // ReGlass 的像素常量按 1080p、GUI 缩放 2 左右调的：1 个 ReGlass px = scaleFactor/2 个帧缓冲像素
      float pxScale = Math.max(1.0F, new ScaledResolution(mc).getScaleFactor() / 2.0F);
      float fieldScale = (float)w / fw;
      float fresnelReach = (1.0F + p.fresnelHardness / 100.0F) * 1500.0F * sq(p.fresnelRange / 500.0F);
      float glareReach = (1.0F + p.glareHardness / 100.0F) * 1500.0F * sq(p.glareRange / 500.0F);
      float reach = Math.max(p.thickness, Math.max(fresnelReach, glareReach));
      float range = Math.min(64.0F, (float)Math.ceil(reach * pxScale / fieldScale) + 1.0F);

      boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
      GlStateManager.disableDepth();
      GlStateManager.disableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

      // 1. 有界距离场（半分辨率，单位：场像素）
      pass(fieldA, distanceH, mask.framebufferTexture, range, 1.0F / fw, 1.0F / fh);
      pass(fieldB, distanceV, fieldA.framebufferTexture, range, 1.0F / fw, 1.0F / fh);

      // 2. 背景模糊（半分辨率，和 KawaseBlur 低配路径同样的步长换算）
      float halfRadius = Math.min(64.0F, Math.max(1.0F, Math.round(p.blurRadius / 2.0F)));
      blurPass(blurA, mc.getFramebuffer().framebufferTexture, halfRadius, p.compression, 0.0F, 2.0F / w, 2.0F / h);
      blurPass(blurB, blurA.framebufferTexture, halfRadius, 0.0F, p.compression, 1.0F / fw, 1.0F / fh);

      // 3. 合成到主帧缓冲
      mc.getFramebuffer().bindFramebuffer(true);
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
      bindUnit(FIELD_UNIT, fieldB.framebufferTexture);
      bindUnit(BLUR_UNIT, blurB.framebufferTexture);
      GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
      GlStateManager.bindTexture(mask.framebufferTexture);
      glass.init();
      glass.setUniformi("mask", 0);
      glass.setUniformi("field", FIELD_UNIT);
      glass.setUniformi("blurred", BLUR_UNIT);
      glass.setUniformf("resolution", w, h);
      glass.setUniformf("fieldTexel", 1.0F / fw, 1.0F / fh);
      glass.setUniformf("range", range);
      glass.setUniformf("fieldScale", fieldScale);
      glass.setUniformf("pxScale", pxScale);
      glass.setUniformf("refThickness", p.thickness);
      glass.setUniformf("refFactor", p.refraction);
      glass.setUniformf("refDispersion", p.dispersion);
      glass.setUniformf("refStrength", p.bend);
      glass.setUniformf("fresnelRange", p.fresnelRange);
      glass.setUniformf("fresnelHardness", p.fresnelHardness);
      glass.setUniformf("fresnelFactor", p.fresnel);
      glass.setUniformf("glareRange", p.glareRange);
      glass.setUniformf("glareHardness", p.glareHardness);
      glass.setUniformf("glareFactor", p.glare);
      double a = Math.toRadians(p.glareAngleDeg);
      glass.setUniformf("glareDir", (float)Math.cos(a), (float)Math.sin(a));
      glass.setUniformf("tint", p.tintR, p.tintG, p.tintB, p.tintA);
      ShaderUtil.drawQuads();
      glass.unload();

      bindUnit(BLUR_UNIT, 0);
      bindUnit(FIELD_UNIT, 0);
      GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
      GlStateManager.bindTexture(0);
      if (depth) {
         GlStateManager.enableDepth();
      }

      RenderUtil.resetColor();
   }

   private static void pass(Framebuffer target, ShaderUtil shader, int source, float range, float tx, float ty) {
      target.framebufferClear();
      target.bindFramebuffer(true);
      shader.init();
      shader.setUniformi(shader == distanceH ? "mask" : "horizontal", 0);
      shader.setUniformf("texelSize", tx, ty);
      shader.setUniformf("range", range);
      GlStateManager.bindTexture(source);
      ShaderUtil.drawQuads();
      shader.unload();
   }

   private static void blurPass(Framebuffer target, int source, float radius, float dx, float dy, float tx, float ty) {
      target.framebufferClear();
      target.bindFramebuffer(true);
      blur.init();
      blur.setUniformi("textureIn", 0);
      blur.setUniformf("texelSize", tx, ty);
      blur.setUniformf("direction", dx, dy);
      blur.setUniformf("radius", radius);
      GlStateManager.bindTexture(source);
      ShaderUtil.drawQuads();
      blur.unload();
   }

   private static void bindUnit(int unit, int texture) {
      GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit + unit);
      GlStateManager.bindTexture(texture);
   }

   private static Framebuffer ensure(Framebuffer fb, int w, int h) {
      if (fb == null || fb.framebufferWidth != w || fb.framebufferHeight != h) {
         if (fb != null) {
            fb.deleteFramebuffer();
         }

         fb = new Framebuffer(w, h, false);
         fb.setFramebufferFilter(9729);
      }

      return fb;
   }

   private static float sq(float v) {
      return v * v;
   }
}
