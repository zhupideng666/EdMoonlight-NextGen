package wtf.moonlight.module.impl.fun;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

@ModuleInfo(name = "EyeCare", category = Categor.Fun)
public final class EyeCare extends Module {
   private static final RenderPipeline FILTER = PostFx.pipeline("eye_care", "InSampler");
   private final SliderValue blueReduction = new SliderValue("Blue Reduction", 0.35F, 0.0F, 0.65F, 0.01F, this);
   private RenderTarget scene;

   public void apply() {
      if (!this.isEnabled() || mc.level == null || this.blueReduction.getValue() <= 0.0F) {
         return;
      }

      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      int width = main.width;
      int height = main.height;
      if (width <= 2 || height <= 2) {
         return;
      }

      this.scene = PostFx.ensure(this.scene, "eyecare scene", width, height);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
         main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, width, height);
      PostFx.run(FILTER, main, new float[]{this.blueReduction.getValue()}, true,
         "InSampler", this.scene.getColorTextureView());
   }
}
