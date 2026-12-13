package wtf.moonlight.module.impl.fun;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.util.Mth;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 飞蚊症：眼前飘的黑色小丝线 / 小点，像玻璃体里的浑浊物。
 * 它在视网膜前面，所以就算近视把世界糊掉，它也相对清晰；在亮背景（天空、白墙）上最明显。
 * 每只“蚊子”缓慢漂移，转头时整体滞后游动、然后慢慢归位。
 * 画在最终画面之上、不依赖深度，眨眼也不会把它清掉。
 */
@ModuleInfo(name = "Floaters", category = Categor.Fun)
public final class Floaters extends Module {
   private static final RenderPipeline FILTER = PostFx.pipeline("floaters", "InSampler");

   private final SliderValue count = new SliderValue("Count", 8.0F, 1.0F, 16.0F, 1.0F, this);
   private final SliderValue size = new SliderValue("Size", 1.0F, 0.4F, 2.5F, 0.05F, this);
   private final SliderValue opacity = new SliderValue("Opacity", 0.35F, 0.05F, 1.0F, 0.05F, this);
   private final SliderValue brightness = new SliderValue("Bright BG", 0.5F, 0.0F, 1.0F, 0.05F, this);
   private final SliderValue cameraLag = new SliderValue("Camera Lag", 1.0F, 0.0F, 2.5F, 0.05F, this);

   private RenderTarget scene;
   private float swimX, swimY;
   private float lastYaw = Float.NaN, lastPitch;
   private long lastNs;

   @Override
   public void onDisable() {
      this.swimX = 0.0F;
      this.swimY = 0.0F;
      this.lastYaw = Float.NaN;
      this.lastNs = 0L;
   }

   /** Hook: world (and hand) finished, before the GUI. */
   public void apply() {
      if (!this.isEnabled() || mc.level == null || mc.player == null) {
         return;
      }
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      int width = main.width, height = main.height;
      if (width <= 2 || height <= 2) {
         return;
      }

      long now = System.nanoTime();
      float dt = this.lastNs == 0L ? 0.016F : Math.min(0.1F, (now - this.lastNs) / 1.0E9F);
      this.lastNs = now;
      float yaw = mc.player.getYRot();
      float pitch = mc.player.getXRot();
      if (Float.isNaN(this.lastYaw)) {
         this.lastYaw = yaw;
         this.lastPitch = pitch;
      }
      float dy = (float) Mth.wrapDegrees((double) (yaw - this.lastYaw));
      float dp = pitch - this.lastPitch;
      this.lastYaw = yaw;
      this.lastPitch = pitch;

      // 转头时蚊子朝反方向滑一下，随后弹回：swim 是指数衰减的弹簧
      float lag = this.cameraLag.getValue();
      this.swimX += -dy * 0.0035F * lag;
      this.swimY += dp * 0.0035F * lag;
      float decay = (float) Math.exp(-dt * 10.0F);
      this.swimX = Mth.clamp(this.swimX * decay, -0.12F, 0.12F);
      this.swimY = Mth.clamp(this.swimY * decay, -0.12F, 0.12F);

      this.scene = PostFx.ensure(this.scene, "floaters scene", width, height);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
         main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, width, height);

      float[] p = new float[64];
      p[0] = (System.currentTimeMillis() % 1_000_000L) / 1000.0F;
      p[1] = this.swimX;
      p[2] = this.swimY;
      p[3] = this.count.getValue();
      p[4] = this.size.getValue();
      p[5] = this.opacity.getValue();
      p[6] = this.brightness.getValue();
      p[7] = 7.31F;
      PostFx.run(FILTER, main.getColorTextureView(), p, false, "InSampler", this.scene.getColorTextureView());
   }
}
