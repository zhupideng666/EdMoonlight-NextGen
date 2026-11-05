package wtf.moonlight.module.impl.visual;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 1.8 loaded shaders/post/motion_blur.json (phosphor) as the entity renderer's shader group.
 * EdMoonlight 1.21: the same phosphor pass runs on the main target right before the GUI (hook: beforeGuiDraw).
 */
@ModuleInfo(
   name = "MotionBlur",
   category = Categor.Visual
)
public class MotionBlur extends Module {
   private static final RenderPipeline PHOSPHOR = PostFx.pipeline("motion_phosphor", "InSampler", "PrevSampler");
   public final SliderValue amount = new SliderValue("Motion Blur Amount", 1.0F, 1.0F, 10.0F, 1.0F, this);
   private RenderTarget current;
   private RenderTarget previous;
   private RenderTarget swap;
   private boolean primed;

   @Override
   public void onDisable() {
      this.primed = false;
   }

   /** Hook: once per frame after the world (and hand) are drawn, before the GUI. */
   public void apply() {
      if (!this.isEnabled() || mc.level == null) {
         this.primed = false;
         return;
      }

      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      int w = main.width;
      int h = main.height;
      this.current = PostFx.ensure(this.current, "motion blur current", w, h);
      this.previous = PostFx.ensure(this.previous, "motion blur previous", w, h);
      this.swap = PostFx.ensure(this.swap, "motion blur swap", w, h);
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      encoder.copyTextureToTexture(main.getColorTexture(), this.current.getColorTexture(), 0, 0, 0, 0, 0, w, h);
      if (!this.primed) {
         encoder.copyTextureToTexture(main.getColorTexture(), this.previous.getColorTexture(), 0, 0, 0, 0, 0, w, h);
         this.primed = true;
      }

      float phosphor = 1.0F - Math.min(this.amount.getValue() / 10.0F, 0.9F);
      PostFx.run(PHOSPHOR, this.swap, new float[]{phosphor}, false,
         "InSampler", this.current.getColorTextureView(), "PrevSampler", this.previous.getColorTextureView());
      encoder.copyTextureToTexture(this.swap.getColorTexture(), this.previous.getColorTexture(), 0, 0, 0, 0, 0, w, h);
      encoder.copyTextureToTexture(this.swap.getColorTexture(), main.getColorTexture(), 0, 0, 0, 0, 0, w, h);
   }
}
