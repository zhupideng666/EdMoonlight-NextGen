package wtf.moonlight.util.render.shader;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.GuiSplits;
import wtf.moonlight.util.render.engine.MaskCapture;
import wtf.moonlight.util.render.engine.PostFx;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * ReGlass（MIT, ReStudio By RedxAx, github.com/RedxAx/ReGlass）的液态玻璃移植。
 *
 * <p>原版用解析的圆角矩形 SDF；这里 BLUR 遮罩是任意形状，所以把遮罩画进独立 FBO，
 * 半分辨率算有界距离场（distance_h/distance_v），再用 ReGlass liquid_glass_gui.fsh 的折射/色散/菲涅尔/眩光公式合成。
 * 不依赖模板缓冲。</p>
 *
 * <p>26.2：遮罩形状由 {@link MaskCapture} 收集（BLUR 通道的 Draw2D 形状不上屏，画进遮罩）；背景模糊和合成在 GUI 分层点
 * 执行（{@link GuiSplits}，此时主帧缓冲里是这之前已经画好的画面，和 1.8 一样），结果作为一张全屏纹理提交给 GUI。
 * 所有通道走 {@link PostFx}（RenderPipeline），OpenGL / Vulkan 后端通用。</p>
 */
public final class LiquidGlass {
   private static final RenderPipeline DISTANCE_H = PostFx.pipeline("reglass_distance_h", "InSampler");
   private static final RenderPipeline DISTANCE_V = PostFx.pipeline("reglass_distance_v", "InSampler");
   private static final RenderPipeline BLUR = PostFx.pipeline("reglass_blur", "InSampler");
   private static final RenderPipeline GLASS = PostFx.pipeline("reglass_glass", "MaskSampler", "FieldSampler", "BlurSampler");
   private static boolean failed;
   /** One failure (e.g. a frame during a window resize) pauses the glass for a while instead of for the whole session. */
   private static int failures;
   private static long retryAt;
   private static @Nullable RenderTarget mask;
   private static @Nullable RenderTarget fieldA;
   private static @Nullable RenderTarget fieldB;
   private static @Nullable RenderTarget blurA;
   private static @Nullable RenderTarget blurB;
   private static @Nullable RenderTarget result;
   private static @Nullable ScreenRectangle maskBounds;
   private static boolean hasMask;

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

   /** 着色器能用就返回 true；第一次失败后一直返回 false，PostProcessing 退回普通模糊。 */
   public static boolean available() {
      if (failed && failures < 5 && System.currentTimeMillis() >= retryAt) {
         failed = false;
      }
      return !failed && RenderContext.graphics() != null;
   }

   /** 之后的 BLUR 遮罩绘制写进遮罩 FBO（任何 alpha > 0 的像素都算玻璃，对应原来的模板写入）。 */
   public static void beginMask() {
      Draw2D.setPass(Draw2D.Pass.BLUR, 0.0F);
      MaskCapture.begin();
   }

   public static void endMask() {
      Draw2D.setPass(Draw2D.Pass.NORMAL, 0.0F);
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      mask = PostFx.ensure(mask, "glass mask", main.width, main.height);
      try {
         hasMask = MaskCapture.end(mask);
         maskBounds = hasMask ? MaskCapture.bounds() : null;
      } catch (Throwable t) {
         fail();
         hasMask = false;
         maskBounds = null;
         throw t;
      }
   }

   private static void fail() {
      failed = true;
      failures++;
      retryAt = System.currentTimeMillis() + 2000L;
   }

   public static void render(Params p) {
      if (!hasMask) {
         return;
      }
      hasMask = false;
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g == null) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      int w = main.width;
      int h = main.height;
      // full resolution: the glass edge is the mask's anti-aliased coverage and must line up with the panel drawn on top
      result = PostFx.ensure(result, "glass result", w, h);
      // copy of the parameters: the composite runs later, when the GUI reaches this stratum
      Params q = copy(p);
      GuiSplits.splitBeforeThisStratum(g, () -> {
         try {
            composite(q);
            failures = 0;
         } catch (Throwable t) {
            fail();
            org.apache.logging.log4j.LogManager.getLogger("EdMoonlight Render").warn("[LiquidGlass] shader unavailable, falling back to frosted blur", t);
            PostFx.clear(result);
         }
      });
      TextureSetup texture = TextureSetup.singleTexture(result.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
      float gw = mc.getWindow().getGuiScaledWidth();
      float gh = mc.getWindow().getGuiScaledHeight();
      g.pose().pushMatrix();
      g.pose().identity();
      Draw2D.texture(texture, 0.0F, 0.0F, gw, gh, 0.0F, 1.0F, 1.0F, 0.0F, -1);
      g.pose().popMatrix();
   }

   private static void composite(Params p) {
      Minecraft mc = Minecraft.getInstance();
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      int w = main.width;
      int h = main.height;
      int fw = Math.max(1, w / 2);
      int fh = Math.max(1, h / 2);
      fieldA = PostFx.ensure(fieldA, "glass field h", fw, fh);
      fieldB = PostFx.ensure(fieldB, "glass field", fw, fh);
      blurA = PostFx.ensure(blurA, "glass blur h", fw, fh);
      blurB = PostFx.ensure(blurB, "glass blur", fw, fh);
      // ReGlass 的像素常量按 1080p、GUI 缩放 2 左右调的：1 个 ReGlass px = scaleFactor/2 个帧缓冲像素
      float pxScale = Math.max(1.0F, mc.getWindow().getGuiScale() / 2.0F);
      float fieldScale = (float) w / fw;
      float fresnelReach = (1.0F + p.fresnelHardness / 100.0F) * 1500.0F * sq(p.fresnelRange / 500.0F);
      float glareReach = (1.0F + p.glareHardness / 100.0F) * 1500.0F * sq(p.glareRange / 500.0F);
      float reach = Math.max(p.thickness, Math.max(fresnelReach, glareReach));
      float range = Math.min(64.0F, (float) Math.ceil(reach * pxScale / fieldScale) + 1.0F);
      PostFx.Scissor horizontalFieldScissor = glassScissor(fw, fh, 2.0F, range + 3.0F);
      PostFx.Scissor verticalFieldScissor = glassScissor(fw, fh, 2.0F, 2.0F);
      // 1. 有界距离场（半分辨率，单位：场像素）
      // linear: each half-resolution field texel reads the average coverage of its 2x2 mask pixels (sub-pixel edge)
      PostFx.runClipped(DISTANCE_H, fieldA.getColorTextureView(), new float[]{1.0F / fw, 1.0F / fh, range, 0.0F}, true, horizontalFieldScissor,
         "InSampler", mask.getColorTextureView());
      PostFx.runClipped(DISTANCE_V, fieldB.getColorTextureView(), new float[]{1.0F / fw, 1.0F / fh, range, 0.0F}, false, verticalFieldScissor,
         "InSampler", fieldA.getColorTextureView());
      // 2. 背景模糊（半分辨率，和 KawaseBlur 低配路径同样的步长换算）
      float halfRadius = Math.min(64.0F, Math.max(1.0F, Math.round(p.blurRadius / 2.0F)));
      float refractionPixels = 0.08F * (float) Math.sqrt(Math.max(0.0F, p.refraction * p.refraction - 1.0F))
         * Math.abs(p.bend) * h * (1.0F + 0.015F * Math.abs(p.dispersion));
      float refractionHalfPixels = refractionPixels / fieldScale;
      float blurKernelPad = halfRadius * Math.max(1.0F, Math.abs(p.compression)) + 1.0F;
      float blurPadX = refractionHalfPixels + blurKernelPad;
      float blurPadY = refractionHalfPixels + blurKernelPad;
      float blurResultPad = refractionHalfPixels + 2.0F;
      PostFx.runClipped(BLUR, blurA.getColorTextureView(), new float[]{2.0F / w, 2.0F / h, p.compression, 0.0F, halfRadius, 0, 0, 0}, true,
         glassScissor(fw, fh, blurPadX, blurPadY), "InSampler", main.getColorTextureView());
      PostFx.runClipped(BLUR, blurB.getColorTextureView(), new float[]{1.0F / fw, 1.0F / fh, 0.0F, p.compression, halfRadius, 0, 0, 0}, true,
         glassScissor(fw, fh, blurResultPad, blurResultPad), "InSampler", blurA.getColorTextureView());
      // 3. 合成（不混合，写进结果纹理；结果的 alpha = 遮罩覆盖率，由 GUI 按 alpha 叠到画面上）
      double a = Math.toRadians(p.glareAngleDeg);
      float[] params = {
         w, h, 1.0F / fw, 1.0F / fh,
         range, fieldScale, pxScale, p.thickness,
         p.refraction, p.dispersion, p.bend, p.fresnelRange,
         p.fresnelHardness, p.fresnel, p.glareRange, p.glareHardness,
         p.glare, (float) Math.cos(a), (float) Math.sin(a), 0.0F,
         p.tintR, p.tintG, p.tintB, p.tintA
      };
      PostFx.clear(result);
      PostFx.runClipped(GLASS, result.getColorTextureView(), params, true, glassScissor(w, h, 2.0F, 2.0F),
         "MaskSampler", mask.getColorTextureView(), "FieldSampler", fieldB.getColorTextureView(), "BlurSampler", blurB.getColorTextureView());
   }

   /** Converts GUI coordinates to the bottom-left origin used by RenderPass scissor rectangles. */
   private static PostFx.@Nullable Scissor glassScissor(int targetWidth, int targetHeight, float paddingX, float paddingY) {
      if (maskBounds == null) {
         return null;
      }
      Minecraft mc = Minecraft.getInstance();
      int windowWidth = Math.max(1, mc.getWindow().getWidth());
      int windowHeight = Math.max(1, mc.getWindow().getHeight());
      int guiScale = Math.max(1, mc.getWindow().getGuiScale());
      int left = (int) Math.floor(maskBounds.left() * (double) guiScale * targetWidth / windowWidth - paddingX);
      int right = (int) Math.ceil(maskBounds.right() * (double) guiScale * targetWidth / windowWidth + paddingX);
      int top = (int) Math.floor(maskBounds.top() * (double) guiScale * targetHeight / windowHeight - paddingY);
      int bottom = (int) Math.ceil(maskBounds.bottom() * (double) guiScale * targetHeight / windowHeight + paddingY);
      left = Math.max(0, Math.min(targetWidth - 1, left));
      right = Math.max(left + 1, Math.min(targetWidth, right));
      top = Math.max(0, Math.min(targetHeight - 1, top));
      bottom = Math.max(top + 1, Math.min(targetHeight, bottom));
      return new PostFx.Scissor(left, targetHeight - bottom, right - left, bottom - top);
   }

   private static Params copy(Params p) {
      Params q = new Params();
      q.blurRadius = p.blurRadius;
      q.compression = p.compression;
      q.thickness = p.thickness;
      q.refraction = p.refraction;
      q.bend = p.bend;
      q.dispersion = p.dispersion;
      q.fresnelRange = p.fresnelRange;
      q.fresnelHardness = p.fresnelHardness;
      q.fresnel = p.fresnel;
      q.glareRange = p.glareRange;
      q.glareHardness = p.glareHardness;
      q.glare = p.glare;
      q.glareAngleDeg = p.glareAngleDeg;
      q.tintR = p.tintR;
      q.tintG = p.tintG;
      q.tintB = p.tintB;
      q.tintA = p.tintA;
      return q;
   }

   private static float sq(float v) {
      return v * v;
   }
}
