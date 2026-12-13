package wtf.moonlight.module.impl.visual;

import wtf.moonlight.util.render.ColorUtil;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.neon.NeonPalette;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 梦核：整个世界画面过曝、泛白、柔光。
 * 高度雾（贴地浓、往上淡，迎着太阳偏暖发光）→ 多级泛光链 → 合成
 * （柔焦 + 暖色光晕 + 胶片曝光曲线 + 冷暗部/暖亮部分离色调 + 粉彩饱和 + 奶白雾 + 白色暗角 + 色散 + 光斑 + 颗粒）。
 * 在世界画完、HUD 之前运行，HUD 不受影响。
 */
@ModuleInfo(name = "Dreamcore", category = Categor.Visual)
public final class Dreamcore extends Module {
   private static final RenderPipeline DOWN = PostFx.pipeline("dream_down", "InSampler");
   private static final RenderPipeline UP = PostFx.pipeline("dream_up", "InSampler", "LowSampler");
   private static final RenderPipeline FOG = PostFx.pipeline("dream_fog", "InSampler", "DepthSampler");
   private static final RenderPipeline COMPOSITE = PostFx.pipeline("dream_composite", "InSampler", "BloomSampler");
   private static final int MAX_LEVELS = 6;

  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   private final ListValue preset = new ListValue("Preset", new String[]{"Warm", "Pastel", "Sakura", "Sky", "Mint", "Cycle"}, "Warm", this);
   private final BoolValue fog = new BoolValue("Aerial Fog", true, this);
   private final SliderValue fogStart = new SliderValue("Fog Start", 6.0F, 0.0F, 30.0F, 0.5F, this, this.fog::get);
   private final SliderValue fogDensity = new SliderValue("Fog Density", 0.025F, 0.005F, 0.15F, 0.005F, this, this.fog::get);
   private final SliderValue fogMax = new SliderValue("Fog Max", 0.85F, 0.3F, 1.0F, 0.02F, this, this.fog::get);
   private final SliderValue fogFalloff = new SliderValue("Fog Height", 14.0F, 2.0F, 64.0F, 1.0F, this, this.fog::get);
   private final SliderValue skyFog = new SliderValue("Sky Fog", 0.5F, 0.0F, 1.0F, 0.05F, this, this.fog::get);
   private final SliderValue sunGlow = new SliderValue("Sun Glow", 1.0F, 0.0F, 2.0F, 0.05F, this, this.fog::get);

  // ---- Bloom ----
   private final LabelValue groupBloom = this.group("Bloom");
   private final SliderValue bloom = new SliderValue("Bloom", 0.8F, 0.0F, 2.5F, 0.05F, this);
   private final SliderValue bloomSize = new SliderValue("Bloom Size", 5.0F, 1.0F, 6.0F, 1.0F, this);
   private final SliderValue threshold = new SliderValue("Bloom Threshold", 0.55F, 0.0F, 0.9F, 0.05F, this);

  // ---- Colors ----
   private final LabelValue groupColors = this.group("Colors");
   private final SliderValue exposure = new SliderValue("Exposure", 0.25F, 0.0F, 2.0F, 0.05F, this);
   private final SliderValue saturation = new SliderValue("Saturation", 0.9F, 0.0F, 1.5F, 0.05F, this);
   private final SliderValue tint = new SliderValue("Tint", 0.3F, 0.0F, 1.0F, 0.05F, this);
   private final SliderValue haze = new SliderValue("Haze", 0.25F, 0.0F, 1.0F, 0.05F, this);

  // ---- Film ----
   private final LabelValue groupFilm = this.group("Film");
   private final SliderValue softFocus = new SliderValue("Soft Focus", 0.25F, 0.0F, 1.0F, 0.05F, this);
   private final SliderValue vignette = new SliderValue("White Vignette", 0.25F, 0.0F, 1.0F, 0.05F, this);
   private final SliderValue chroma = new SliderValue("Chromatic", 0.0F, 0.0F, 1.5F, 0.05F, this);
   private final SliderValue bokeh = new SliderValue("Bokeh", 0.0F, 0.0F, 1.5F, 0.05F, this);
   private final SliderValue grain = new SliderValue("Grain", 0.06F, 0.0F, 1.0F, 0.05F, this);

   private RenderTarget scene, fogScene;
   private final RenderTarget[] down = new RenderTarget[MAX_LEVELS], up = new RenderTarget[MAX_LEVELS];
   private double fogBaseY = Double.NaN;
   private long lastFog;

  /**
  * Hook: after the level, before the hand clears depth. Height fog from the world depth buffer
  * (the hand stays clear, like a shader pack).
  */
   public void fogPass(Matrix4f projection, Matrix4fc viewRotation) {
      if (!this.isEnabled() || !this.fog.get() || mc.level == null || mc.player == null) return;
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!main.useDepth || main.getDepthTextureView() == null) return;
      int w = main.width, h = main.height;
      if (w <= 2 || h <= 2) return;
      this.fogScene = PostFx.ensure(this.fogScene, "dreamcore fog scene", w, h);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), this.fogScene.getColorTexture(), 0, 0, 0, 0, 0, w, h);

      Camera camera = mc.gameRenderer.mainCamera();
      float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      long now = System.currentTimeMillis();
      float dt = this.lastFog == 0 ? 0.0F : Math.min(0.1F, (now - this.lastFog) / 1000.0F);
      this.lastFog = now;
  // 雾的"地面"= 脚下地面，平滑跟随（站高台上往下看还能看清，平视远处才融进雾）
      Vec3 me = mc.player.getPosition(partial);
      double gy = NeonPalette.surroundGroundY(mc.level, me.x, me.y, me.z, 12.0, 48);
      if (Double.isNaN(gy)) gy = me.y;
      if (Double.isNaN(this.fogBaseY) || Math.abs(this.fogBaseY - gy) > 32) this.fogBaseY = gy;
      else this.fogBaseY += (gy - this.fogBaseY) * (1.0 - Math.exp(-dt * 0.8));

      float sunA = camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partial) * (float) (Math.PI / 180.0);
      float sx = -(float) Math.sin(sunA), sy = (float) Math.cos(sunA);
      float day = Math.max(0.0F, Math.min(1.0F, (sy + 0.1F) * 3.0F));

      float[] p = new float[64];
      new Matrix4f(projection).mul(viewRotation).invert().get(p, 0);
      int[] colors = this.presetColors();
      rgb(p, 16, colors[1]);
      p[19] = this.fogDensity.getValue();
      p[20] = this.fogStart.getValue();
      p[21] = this.skyFog.getValue();
      p[22] = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1.0F : 0.0F;
      p[23] = this.fogMax.getValue();
      p[24] = sx;
      p[25] = sy;
      p[26] = 0.0F;
      p[27] = this.fogFalloff.getValue();
      rgb(p, 28, ColorUtil.mixRgb(colors[0], 0xFFFFD9B0, 0.5F));
      p[31] = (float) (camera.position().y - this.fogBaseY);
      p[32] = this.sunGlow.getValue() * day;
      PostFx.run(FOG, main.getColorTextureView(), p, false,
         "InSampler", this.fogScene.getColorTextureView(), "DepthSampler", main.getDepthTextureView());
   }

  /** Hook: once per frame after the world (and hand) are drawn, before the GUI. */
   public void apply() {
      if (!this.isEnabled() || mc.level == null) {
         return;
      }
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      int w = main.width, h = main.height;
      if (w <= 2 || h <= 2) return;
      this.scene = PostFx.ensure(this.scene, "dreamcore scene", w, h);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, w, h);

  // 泛光：逐级降采样（第一级做柔和阈值）→ 逐级帐篷滤波升采样，比固定半分辨率反复模糊更宽更柔、没有条纹
      int levels = 0;
      int want = Math.max(1, Math.min(MAX_LEVELS, this.bloomSize.getValue().intValue()));
      for (int i = 0; i < want; i++) {
         int lw = w >> (i + 1), lh = h >> (i + 1);
         if (lw < 4 || lh < 4) break;
         this.down[i] = PostFx.ensure(this.down[i], "dreamcore down " + i, lw, lh);
         this.up[i] = PostFx.ensure(this.up[i], "dreamcore up " + i, lw, lh);
         levels++;
      }
      if (levels == 0) return;
      float th = this.threshold.getValue();
      for (int i = 0; i < levels; i++) {
         RenderTarget src = i == 0 ? this.scene : this.down[i - 1];
         PostFx.run(DOWN, this.down[i], new float[]{i == 0 ? 1.0F : 0.0F, th, 0.04F}, true, "InSampler", src.getColorTextureView());
      }
      RenderTarget low = this.down[levels - 1];
      for (int i = levels - 2; i >= 0; i--) {
         PostFx.run(UP, this.up[i], new float[]{0.62F}, true,
            "InSampler", this.down[i].getColorTextureView(), "LowSampler", low.getColorTextureView());
         low = this.up[i];
      }

      int[] colors = presetColors();
      float time = (System.currentTimeMillis() % 1000000L) / 1000.0F;
      float[] p = new float[24];
      p[0] = this.exposure.getValue();
      p[1] = this.bloom.getValue();
      p[2] = this.haze.getValue();
      p[3] = this.saturation.getValue();
      rgb(p, 4, colors[0]);
      p[7] = this.tint.getValue();
      p[8] = this.vignette.getValue();
      p[9] = this.chroma.getValue();
      p[10] = this.grain.getValue();
      p[11] = time;
      p[12] = this.bokeh.getValue();
      p[13] = (float) w / h;
      p[14] = this.softFocus.getValue();
      rgb(p, 16, colors[1]);
      rgb(p, 20, colors[2]);
      PostFx.run(COMPOSITE, main, p, true, "InSampler", this.scene.getColorTextureView(), "BloomSampler", low.getColorTextureView());
   }

  /** [tint（亮部）, haze（雾色/暗角的白）, shadow（暗部被抬到的颜色，偏冷形成分离色调）]。 */
   private int[] presetColors() {
      return switch (this.preset.getValue()) {
         case "Sakura" -> new int[]{0xFFFFC8DE, 0xFFFFE8F1, 0xFFC9B6E8};
         case "Sky" -> new int[]{0xFFD2E6FF, 0xFFEAF3FF, 0xFFA9B9E6};
         case "Mint" -> new int[]{0xFFD0FFE8, 0xFFECFFF6, 0xFFA8CDE0};
         case "Cycle" -> {
            float t = (System.currentTimeMillis() % 30000L) / 30000.0F;
            int c = NeonPalette.lerpN(NeonPalette.DREAM, t);
            int s = NeonPalette.lerpN(NeonPalette.DREAM, (t + 0.5F) % 1.0F);
            yield new int[]{c, ColorUtil.mixRgb(c, 0xFFFFFFFF, 0.55F), ColorUtil.mixRgb(s, 0xFF8C90C8, 0.45F)};
         }
         case "Pastel" -> new int[]{0xFFF4DAFF, 0xFFFFF1F7, 0xFFB7C3EE};
         default -> new int[]{0xFFFFE6CC, 0xFFFFF4E8, 0xFFC4B8E2};
      };
   }

   private static void rgb(float[] p, int at, int c) {
      p[at] = (c >> 16 & 0xFF) / 255.0F;
      p[at + 1] = (c >> 8 & 0xFF) / 255.0F;
      p[at + 2] = (c & 0xFF) / 255.0F;
   }
}
