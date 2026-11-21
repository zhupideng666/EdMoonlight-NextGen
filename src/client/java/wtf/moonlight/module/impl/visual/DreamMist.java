package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.neon.NeonPalette;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 梦核雾：体积雾（光线步进）。贴地的一层 3D 噪声雾，随风漂移、慢慢翻滚，被方块正确遮挡，走进去会被包住；
 * 迎着太阳看会透出前向散射的光晕，雾顶被照亮、底部带一点自阴影。
 * 半分辨率步进 → 保留透射率的模糊 → 合成到世界画面（手持物品之前，手不受影响）。
 */
@ModuleInfo(name = "DreamMist", category = Categor.Visual)
public final class DreamMist extends Module {
   private static final RenderPipeline MARCH = PostFx.pipeline("mist_march", "DepthSampler");
   private static final RenderPipeline BLUR = PostFx.pipeline("mist_blur", "InSampler");
   private static final RenderPipeline COMPOSITE = PostFx.pipeline("mist_composite", "InSampler", "MistSampler");
   private static final double PERIOD = 4096.0;

   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Dreamcore", this);
   private final ListValue quality = new ListValue("Quality", new String[]{"Low", "Medium", "High"}, "Medium", this);
   private final SliderValue distance = new SliderValue("Distance", 64.0F, 16.0F, 160.0F, 4.0F, this);
   private final SliderValue density = new SliderValue("Density", 0.3F, 0.05F, 1.5F, 0.05F, this);
   private final SliderValue height = new SliderValue("Height", 4.0F, 1.0F, 16.0F, 0.5F, this);
   private final SliderValue coverage = new SliderValue("Coverage", 0.55F, 0.1F, 1.0F, 0.05F, this);
   private final SliderValue opacity = new SliderValue("Opacity", 0.85F, 0.1F, 1.0F, 0.05F, this);
   private final SliderValue wind = new SliderValue("Wind Speed", 1.0F, 0.0F, 4.0F, 0.1F, this);
   private final SliderValue sunGlow = new SliderValue("Sun Glow", 1.0F, 0.0F, 2.5F, 0.05F, this);

   private RenderTarget mistA, mistB, scene;
   private double baseY = Double.NaN;
   private double driftX, driftZ;
   private long lastFrame;

   @Override
   public void onEnable() {
      this.baseY = Double.NaN;
      this.lastFrame = 0;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.baseY = Double.NaN;
   }

   /** Hook: level drawn, depth intact, hand not drawn yet (before Dreamcore's aerial fog). */
   public void fogPass(Matrix4f projection, Matrix4fc viewRotation) {
      if (!this.isEnabled() || mc.level == null || mc.player == null) return;
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!main.useDepth || main.getDepthTextureView() == null) return;
      int w = main.width, h = main.height;
      if (w <= 2 || h <= 2) return;
      int hw = Math.max(1, w / 2), hh = Math.max(1, h / 2);
      this.mistA = PostFx.ensure(this.mistA, "dreammist a", hw, hh);
      this.mistB = PostFx.ensure(this.mistB, "dreammist b", hw, hh);
      this.scene = PostFx.ensure(this.scene, "dreammist scene", w, h);

      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0 ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;
      Camera camera = mc.gameRenderer.mainCamera();
      Vec3 cam = camera.position();
      float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

      // 雾层底部 = 周围地面的中位高度（平滑跟随；站上高台雾留在下面）
      Vec3 me = mc.player.getPosition(partial);
      double gy = NeonPalette.surroundGroundY(mc.level, me.x, me.y, me.z, 10.0, 40);
      if (Double.isNaN(gy)) gy = me.y;
      if (Double.isNaN(this.baseY) || Math.abs(this.baseY - gy) > 24) this.baseY = gy;
      else this.baseY += (gy - this.baseY) * (1.0 - Math.exp(-dt * 1.2));

      // 风：噪声空间整体平移（周期 4096，相机原点取模，图案不跳）
      double ws = this.wind.getValue() * 1.2;
      this.driftX = (this.driftX + ws * 0.8 * dt) % PERIOD;
      this.driftZ = (this.driftZ + ws * 0.6 * dt) % PERIOD;
      double ox = mod(cam.x - this.driftX), oy = mod(cam.y), oz = mod(cam.z - this.driftZ);
      float time = (float) ((now % 4_000_000L) / 1000.0 * (0.4 + this.wind.getValue() * 0.3));

      float sunA = mc.level == null ? 0.0F
         : camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partial) * (float) (Math.PI / 180.0);
      // SkyRenderer: Y(-90°) * X(sunAngle) applied to +Y
      float sx = -(float) Math.sin(sunA), sy = (float) Math.cos(sunA);
      float daylight = Math.max(0.15F, Math.min(1.0F, (sy + 0.15F) * 2.5F)) * (1.0F - mc.level.getRainLevel(partial) * 0.6F);

      float[] p = new float[64];
      new Matrix4f(projection).mul(viewRotation).invert().get(p, 0);
      p[16] = (float) ox;
      p[17] = (float) oy;
      p[18] = (float) oz;
      p[19] = time;
      p[20] = sx;
      p[21] = sy;
      p[22] = 0.0F;
      p[23] = this.density.getValue() * 0.6F;
      String pal = this.palette.getValue();
      int c0 = NeonPalette.color(pal, 0.0F, 0.01F, 1.0F), c1 = NeonPalette.color(pal, 0.45F, 0.01F, 1.0F);
      // 暗处偏粉彩、亮处接近奶白
      int amb = NeonPalette.mix(c0, 0xFFFFFFFF, 0.35F), amb2 = NeonPalette.mix(c1, 0xFFFFFFFF, 0.35F);
      float night = 1.0F - daylight;
      amb = NeonPalette.mix(amb, 0xFF6A6F9A, night * 0.6F);
      amb2 = NeonPalette.mix(amb2, 0xFF5A5F8A, night * 0.6F);
      rgb(p, 24, amb);
      p[27] = (float) (this.baseY - cam.y);
      rgb(p, 28, NeonPalette.mix(c0, 0xFFFFFFFF, 0.8F));
      p[31] = this.height.getValue();
      rgb(p, 32, amb2);
      p[35] = this.distance.getValue();
      rgb(p, 36, 0xFFFFE2C2);
      p[39] = this.coverage.getValue();
      p[40] = switch (this.quality.getValue()) {
         case "Low" -> 12.0F;
         case "High" -> 36.0F;
         default -> 22.0F;
      };
      p[41] = this.sunGlow.getValue();
      p[42] = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1.0F : 0.0F;
      p[43] = daylight;

      PostFx.run(MARCH, this.mistA, p, false, "DepthSampler", main.getDepthTextureView());
      PostFx.run(BLUR, this.mistB, new float[]{1.0F, 0.0F}, true, "InSampler", this.mistA.getColorTextureView());
      PostFx.run(BLUR, this.mistA, new float[]{0.0F, 1.0F}, true, "InSampler", this.mistB.getColorTextureView());

      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, w, h);
      PostFx.run(COMPOSITE, main.getColorTextureView(), new float[]{this.opacity.getValue()}, true,
         "InSampler", this.scene.getColorTextureView(), "MistSampler", this.mistA.getColorTextureView());
   }

   private static double mod(double v) {
      double r = v % PERIOD;
      return r < 0 ? r + PERIOD : r;
   }

   private static void rgb(float[] p, int at, int c) {
      p[at] = (c >> 16 & 0xFF) / 255.0F;
      p[at + 1] = (c >> 8 & 0xFF) / 255.0F;
      p[at + 2] = (c & 0xFF) / 255.0F;
   }
}
