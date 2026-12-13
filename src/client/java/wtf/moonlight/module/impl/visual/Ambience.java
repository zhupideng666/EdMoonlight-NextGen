package wtf.moonlight.module.impl.visual;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;
import static wtf.moonlight.util.render.ColorUtil.mixRgb;

/**
 * 氛围：给积水 / 体积雾这套写实视觉配的几样克制的效果，都锚在世界里，不是整屏滤镜。
 * - 环境光遮蔽（SSAO）：墙角、方块接缝、物体贴地处变暗，最能去掉“塑料感”
 * - 空气透视：24 格以外的远景慢慢偏向天空色、对比度降低，迎着太阳偏暖；近处完全不变
 * - 高光泛光：只有太阳、积水反光、灯这类高光会溢出一点光
 * - 雨天氛围：下雨时整体略灰、略暗
 * 顺序：AO 在积水 / 雾之前乘进画面；空气透视 + 泛光 + 雨天在雾之后、手之前。
 */
@ModuleInfo(name = "Ambience", category = Categor.Visual)
public final class Ambience extends Module {
   private final BoolValue ao = new BoolValue("Ambient Occlusion", true, this);
   private final SliderValue aoStrength = new SliderValue("AO Strength", 0.6F, 0.1F, 1.0F, 0.05F, this);
   private final SliderValue aoRadius = new SliderValue("AO Radius", 0.8F, 0.3F, 2.0F, 0.1F, this);
   private final BoolValue aerial = new BoolValue("Aerial Perspective", true, this);
   private final SliderValue aerialStrength = new SliderValue("Aerial Strength", 1.0F, 0.2F, 3.0F, 0.1F, this);
   private final BoolValue bloom = new BoolValue("Bloom", true, this);
   private final SliderValue bloomStrength = new SliderValue("Bloom Strength", 0.35F, 0.05F, 1.0F, 0.05F, this);
   private final BoolValue rainMood = new BoolValue("Rain Mood", true, this);

   private static final RenderPipeline AO = PostFx.pipeline("amb_ao", "DepthSampler");
   private static final RenderPipeline AO_BLUR = PostFx.pipeline("amb_ao_blur", "InSampler", "DepthSampler");
   private static final RenderPipeline AO_APPLY = PostFx.pipeline("amb_ao_apply", "InSampler", "AoSampler");
   private static final RenderPipeline BRIGHT = PostFx.pipeline("amb_bright", GpuFormat.RGBA16_FLOAT, "InSampler");
   private static final RenderPipeline DOWN = PostFx.pipeline("amb_down", GpuFormat.RGBA16_FLOAT, "InSampler");
   private static final RenderPipeline UP = PostFx.pipeline("amb_up", GpuFormat.RGBA16_FLOAT, "InSampler", "LowSampler");
   private static final RenderPipeline FINAL = PostFx.pipeline("amb_final", "InSampler", "DepthSampler", "BloomSampler");
   private static final int LEVELS = 4;

   private RenderTarget aoA, aoB, scene;
   private final RenderTarget[] down = new RenderTarget[LEVELS];
   private final RenderTarget[] up = new RenderTarget[LEVELS];
   private int frame;

   private boolean ready(RenderTarget main) {
      return this.isEnabled() && mc.level != null && mc.player != null && main.useDepth && main.getDepthTextureView() != null
         && main.width > 8 && main.height > 8;
   }

   private RenderTarget copyScene(RenderTarget main) {
      this.scene = PostFx.ensure(this.scene, "ambience scene", main.width, main.height);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
      return this.scene;
   }

  /** Hook: level drawn, before NeonPuddles / DreamMist / Dreamcore fog. */
   public void aoPass(Matrix4f projection, Matrix4fc viewRotation) {
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!this.ready(main) || !this.ao.get()) return;
      int hw = Math.max(1, main.width / 2), hh = Math.max(1, main.height / 2);
      this.aoA = PostFx.ensure(this.aoA, "ambience ao a", hw, hh);
      this.aoB = PostFx.ensure(this.aoB, "ambience ao b", hw, hh);
      Matrix4f viewProj = new Matrix4f(projection).mul(viewRotation);
      Matrix4f inv = new Matrix4f(viewProj).invert();
      boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
  // texCoord and NDC agree on every backend: no y flip
      boolean flip = false;

      float[] p = new float[64];
      inv.get(p, 0);
      viewProj.get(p, 16);
      p[32] = this.aoRadius.getValue();
      p[33] = zeroToOne ? 1.0F : 0.0F;
      p[34] = flip ? 1.0F : 0.0F;
      p[35] = this.frame++ % 64;
      p[36] = 64.0F;
      PostFx.run(AO, this.aoA, p, false, "DepthSampler", main.getDepthTextureView());

      float[] b = new float[64];
      inv.get(b, 4);
      b[2] = zeroToOne ? 1.0F : 0.0F;
      b[3] = flip ? 1.0F : 0.0F;
      b[0] = 1.0F;
      b[1] = 0.0F;
      PostFx.run(AO_BLUR, this.aoB, b, false, "InSampler", this.aoA.getColorTextureView(), "DepthSampler", main.getDepthTextureView());
      b[0] = 0.0F;
      b[1] = 1.0F;
      PostFx.run(AO_BLUR, this.aoA, b, false, "InSampler", this.aoB.getColorTextureView(), "DepthSampler", main.getDepthTextureView());

      RenderTarget src = this.copyScene(main);
      PostFx.run(AO_APPLY, main.getColorTextureView(), new float[]{this.aoStrength.getValue()}, true,
         "InSampler", src.getColorTextureView(), "AoSampler", this.aoA.getColorTextureView());
   }

  /** Hook: after DreamMist / Dreamcore fog, before the hand. */
   public void finalPass(Matrix4f projection, Matrix4fc viewRotation) {
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!this.ready(main)) return;
      boolean doBloom = this.bloom.get(), doAerial = this.aerial.get();
      float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      float rain = mc.level.getRainLevel(partial);
      boolean doRain = this.rainMood.get() && rain > 0.01F;
      if (!doBloom && !doAerial && !doRain) return;

      RenderTarget src = this.copyScene(main);
      RenderTarget bloomTex = null;
      if (doBloom) {
         int w = main.width, h = main.height;
         for (int i = 0; i < LEVELS; i++) {
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
            this.down[i] = PostFx.ensure(this.down[i], "ambience bloom down " + i, w, h, GpuFormat.RGBA16_FLOAT);
            this.up[i] = PostFx.ensure(this.up[i], "ambience bloom up " + i, w, h, GpuFormat.RGBA16_FLOAT);
         }
         PostFx.run(BRIGHT, this.down[0], new float[]{0.82F}, true, "InSampler", src.getColorTextureView());
         for (int i = 1; i < LEVELS; i++) {
            PostFx.run(DOWN, this.down[i], new float[0], true, "InSampler", this.down[i - 1].getColorTextureView());
         }
         RenderTarget low = this.down[LEVELS - 1];
         for (int i = LEVELS - 2; i >= 0; i--) {
            PostFx.run(UP, this.up[i], new float[0], true, "InSampler", this.down[i].getColorTextureView(), "LowSampler", low.getColorTextureView());
            low = this.up[i];
         }
         bloomTex = this.up[0];
      } else {
         this.up[0] = PostFx.ensure(this.up[0], "ambience bloom up 0", 2, 2, GpuFormat.RGBA16_FLOAT);
         bloomTex = this.up[0];
      }

      Camera camera = mc.gameRenderer.mainCamera();
      Matrix4f inv = new Matrix4f(projection).mul(viewRotation).invert();
      float[] p = new float[64];
      inv.get(p, 0);
      int sky = camera.attributeProbe().getValue(EnvironmentAttributes.SKY_COLOR, partial);
      int fog = camera.attributeProbe().getValue(EnvironmentAttributes.FOG_COLOR, partial);
  // haze colour: between the horizon fog colour and the sky
      int haze = mixRgb(fog, sky, 0.35F);
      p[16] = (haze >> 16 & 0xFF) / 255.0F;
      p[17] = (haze >> 8 & 0xFF) / 255.0F;
      p[18] = (haze & 0xFF) / 255.0F;
      p[19] = doAerial ? this.aerialStrength.getValue() : 0.0F;
      float sunA = camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partial) * (float) (Math.PI / 180.0);
      float sx = -(float) Math.sin(sunA), sy = (float) Math.cos(sunA);
      p[20] = sx;
      p[21] = sy;
      p[22] = 0.0F;
      p[23] = Math.max(0.0F, Math.min(1.0F, sy * 3.0F)) * (1.0F - rain * 0.8F);
  // warm scattering towards a low sun, paler at noon
      float low = 1.0F - Math.max(0.0F, Math.min(1.0F, sy * 1.5F));
      p[24] = 1.0F;
      p[25] = 0.86F - low * 0.18F;
      p[26] = 0.70F - low * 0.30F;
      p[27] = doBloom ? this.bloomStrength.getValue() * 0.5F : 0.0F;
      p[28] = rain;
      p[29] = doRain ? 1.0F : 0.0F;
      p[30] = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1.0F : 0.0F;
      p[31] = 24.0F;
      PostFx.run(FINAL, main.getColorTextureView(), p, false,
         "InSampler", src.getColorTextureView(), "DepthSampler", main.getDepthTextureView(), "BloomSampler", bloomTex.getColorTextureView());
   }

}
