package wtf.moonlight.module.impl.visual.classic;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.BlendFactor;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * ClassicGlowESP 的绘制流程：按实体颜色画进遮罩 → 两遍描边 → 高斯（或 Kawase）光晕 → 叠到画面上。
 * EdMoonlight 1.21：遮罩就是原版的实体描边目标，每个实体的描边颜色由 {@link #getColor} 给出（1.8 用 chams 着色器逐个上色）；
 * 其余各遍照搬，改成 {@link PostFx} 的全屏 pass。
 */
public final class ClassicGlowESP implements InstanceAccess {
  /** glBlendFunc(770, 771) */
   private static final BlendFunction NORMAL = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA);
  /** glBlendFunc(1, 1) */
   private static final BlendFunction ADD = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE);
   private static final RenderPipeline OUTLINE = PostFx.blended("classic_glow_outline", NORMAL, "InSampler");
   private static final RenderPipeline GLOW_ADD = PostFx.blended("classic_glow_blur", ADD, "InSampler");
   private static final RenderPipeline GLOW_NORMAL = PostFx.blended("classic_glow_blur", NORMAL, "InSampler");
   private static final RenderPipeline KAWASE_DOWN = PostFx.blended("classic_kawase_down", ADD, "InSampler");
   private static final RenderPipeline KAWASE_UP = PostFx.blended("classic_kawase_up", ADD, "InSampler");
   private static final RenderPipeline BLIT = PostFx.blended("postfx_blit", NORMAL, "InSampler");

   private RenderTarget outlineFrameBuffer;
   private RenderTarget glowFrameBuffer;
   private final Map<Object, Color> entityColorMap = new HashMap<>();
   private Animation fadeIn = new DecelerateAnimation(250, 1.0);
   private int currentIterations;
   private final List<RenderTarget> framebufferList = new ArrayList<>();

   public static final class Settings {
      public boolean kawaseGlow;
      public String colorMode;
      public Color playerColor;
      public Color hurtTimeColor;
      public Color syncColor;
      public float radius;
      public int iterations;
      public int offset;
      public float exposure;
   }

   public void reset() {
      this.entityColorMap.clear();
      this.fadeIn = new DecelerateAnimation(250, 1.0);
   }

   public void onWorld() {
      this.entityColorMap.clear();
   }

  /** 1.8 onRender2D：mask = 已按实体颜色画好的剪影。 */
   public void render(RenderTarget mask, Settings s) {
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      int w = main.width;
      int h = main.height;
      this.outlineFrameBuffer = PostFx.ensure(this.outlineFrameBuffer, "classic glow outline", w, h);
      PostFx.clear(this.outlineFrameBuffer);
      PostFx.run(OUTLINE, this.outlineFrameBuffer, this.outlineParams(0.0F, 1.0F, s, w, h), false, "InSampler", mask.getColorTextureView());
      PostFx.run(OUTLINE, this.outlineFrameBuffer, this.outlineParams(1.0F, 0.0F, s, w, h), false, "InSampler", mask.getColorTextureView());
      if (s.kawaseGlow) {
         int offset = Math.max(2, Math.min(10, s.offset));
  // A sparse outline disappears in RGBA8 when deep levels spread it over
  // most of the screen. Keep the coarsest level large enough for a visible
  // halo, including when a high iteration setting is loaded on a small window.
         int maxIterations = 1;
         while (maxIterations < 6 && (Math.min(w, h) >> (maxIterations + 1)) >= 64) {
            maxIterations++;
         }
         int iterations = Math.max(1, Math.min(maxIterations, Math.max(2, s.iterations)));
         if (this.framebufferList.isEmpty() || this.currentIterations != iterations || this.framebufferList.get(0).width != w || this.framebufferList.get(0).height != h) {
            this.initFramebuffers(iterations, w, h);
            this.currentIterations = iterations;
         }

         renderFBO(this.framebufferList.get(1), this.outlineFrameBuffer, KAWASE_DOWN, offset, 0.0F, 0.0F);

         for (int i = 1; i < iterations; i++) {
            renderFBO(this.framebufferList.get(i + 1), this.framebufferList.get(i), KAWASE_DOWN, offset, 0.0F, 0.0F);
         }

         for (int i = iterations; i > 1; i--) {
  // 1.8 没在这几遍设置 exposure，着色器沿用上一帧最后一遍留下的值
            renderFBO(this.framebufferList.get(i - 1), this.framebufferList.get(i), KAWASE_UP, offset, 0.0F, (float)(s.exposure * this.fadeIn.getOutput()));
         }

         RenderTarget lastBuffer = this.framebufferList.get(0);
         renderFBO(lastBuffer, this.framebufferList.get(1), KAWASE_UP, offset, 1.0F, (float)(s.exposure * this.fadeIn.getOutput()));
         PostFx.run(BLIT, main, new float[0], false, "InSampler", lastBuffer.getColorTextureView());
      } else {
         if (!this.framebufferList.isEmpty()) {
            for (RenderTarget fb : this.framebufferList) {
               fb.destroyBuffers();
            }

            this.glowFrameBuffer = null;
            this.framebufferList.clear();
            this.currentIterations = 0;
         }

         this.glowFrameBuffer = PostFx.ensure(this.glowFrameBuffer, "classic glow", w, h);
         PostFx.clear(this.glowFrameBuffer);
         PostFx.run(GLOW_ADD, this.glowFrameBuffer, this.glowParams(1.0F, 0.0F, s, w, h), false, "InSampler", this.outlineFrameBuffer.getColorTextureView());
         PostFx.run(GLOW_NORMAL, main, this.glowParams(0.0F, 1.0F, s, w, h), false, "InSampler", this.glowFrameBuffer.getColorTextureView());
      }
   }

   private void initFramebuffers(int iterations, int w, int h) {
      for (RenderTarget fb : this.framebufferList) {
         fb.destroyBuffers();
      }

      this.framebufferList.clear();
      if (this.glowFrameBuffer != null && this.currentIterations == 0) {
         this.glowFrameBuffer.destroyBuffers();
      }
      this.glowFrameBuffer = PostFx.ensure(null, "classic glow", w, h);
      this.framebufferList.add(this.glowFrameBuffer);

      for (int i = 1; i <= iterations; i++) {
         this.framebufferList.add(PostFx.ensure(null, "classic kawase " + i, Math.max(1, w >> i), Math.max(1, h >> i)));
      }
   }

   private static void renderFBO(RenderTarget framebuffer, RenderTarget input, RenderPipeline pipeline, float offset, float lastPass, float exposure) {
      PostFx.clear(framebuffer);
      PostFx.run(pipeline, framebuffer, new float[]{offset, offset, 1.0F / framebuffer.width, 1.0F / framebuffer.height, lastPass, exposure}, true,
         "InSampler", input.getColorTextureView());
   }

   private float[] glowParams(float dir1, float dir2, Settings s, int w, int h) {
      return new float[]{1.0F / w, 1.0F / h, dir1, dir2, s.radius, (float)(s.exposure * this.fadeIn.getOutput())};
   }

   private float[] outlineParams(float dir1, float dir2, Settings s, int w, int h) {
      float iterations = s.kawaseGlow ? s.iterations * 2.0F : s.radius / 1.5F;
      return new float[]{1.0F / w, 1.0F / h, dir1, dir2, iterations};
   }

   public Color getColor(Object entity, Settings s) {
      Color color = Color.WHITE;
      switch (s.colorMode) {
         case "Custom":
            if (entity instanceof Player) {
               color = s.playerColor;
            }
            break;
         case "Sync":
            color = s.syncColor;
            break;
         case "Random":
            color = this.entityColorMap.computeIfAbsent(
               entity, k -> new Color(Color.HSBtoRGB((float)Math.random(), (float)(0.5 + Math.random() / 2.0), (float)(0.5 + Math.random() / 2.0)))
            );
      }

      if (entity instanceof LivingEntity living && living.hurtTime > 0) {
         color = ColorUtil.interpolateColorC(color, s.hurtTimeColor, (float)Math.sin(living.hurtTime * (Math.PI / 10.0)));
      }

      return color;
   }
}
