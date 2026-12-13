package wtf.moonlight.module.impl.visual;

import com.mojang.blaze3d.GpuFormat;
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
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 极光：夜空里飘动的光幕。只画在天空像素上（深度为 0），在积水和体积雾之前，所以积水能倒映它、雾会挡住它。
 * 光幕是一层薄薄的发光体：在幕的底到顶之间取若干个水平面采样，每个面上幕是一条缓慢漂移、会折叠的噪声等值线，
 * 再被沿线的快速噪声切成一道道竖直光束；底边锐利偏绿、往上渐隐成紫红。下雨、白天看不见。
 */
@ModuleInfo(name = "Aurora", category = Categor.Visual)
public final class Aurora extends Module {
   private final ListValue palette = new ListValue("Palette", new String[]{"Classic", "Arctic", "Crimson", "Dream"}, "Classic", this);
   private final SliderValue intensity = new SliderValue("Intensity", 1.0F, 0.2F, 3.0F, 0.05F, this);
   private final SliderValue speed = new SliderValue("Speed", 1.0F, 0.0F, 4.0F, 0.1F, this);
   private final SliderValue size = new SliderValue("Size", 1.0F, 0.4F, 2.5F, 0.05F, this);
   private final ListValue quality = new ListValue("Quality", new String[]{"Low", "Medium", "High"}, "Medium", this);
   private final BoolValue nightOnly = new BoolValue("Night Only", true, this);
  /** Ray-march the curtains at half resolution (a quarter of the pixels) and upsample; the light is soft enough to look the same. */
   private final BoolValue halfRes = new BoolValue("Half Resolution", true, this);

  /** World altitude of the curtains' lower edge (blocks). */
   private static final float BASE_Y = 700.0F;
   private static final RenderPipeline MARCH = PostFx.pipeline("aurora", GpuFormat.RGBA16_FLOAT, "DepthSampler");
   private static final RenderPipeline COMPOSITE = PostFx.pipeline("aurora_composite", "InSampler", "GlowSampler", "DepthSampler");
   private RenderTarget scene;
   private RenderTarget glow;
   private double clock;
   private long lastFrame;
   private float visibility;
   private final float[] ambient = new float[3];

   @Override
   public void onEnable() {
      this.lastFrame = 0;
      this.visibility = 0;
   }

  /** Hook: level drawn (sky depth = 0), before NeonPuddles / DreamMist. With Moonlight on, Moonlight composites the glow itself. */
   public void skyPass(Matrix4f projection, Matrix4fc viewRotation) {
      if (MoonlightSky.handlesSky()) return;
      RenderTarget glow = this.glowPass(projection, viewRotation);
      if (glow == null) return;
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      this.scene = PostFx.ensure(this.scene, "aurora scene", main.width, main.height);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
      PostFx.run(COMPOSITE, main.getColorTextureView(), new float[0], false, "InSampler", this.scene.getColorTextureView(),
         "GlowSampler", new PostFx.Linear(glow.getColorTextureView()), "DepthSampler", main.getDepthTextureView());
   }

  /**
  * Ray-marches the curtains into the (usually half-res) RGBA16F glow target and returns it, or {@code null} when
  * nothing is visible this frame. Also updates {@link #ambient()}.
  */
   public RenderTarget glowPass(Matrix4f projection, Matrix4fc viewRotation) {
      this.ambient[0] = this.ambient[1] = this.ambient[2] = 0.0F;
      if (!this.isEnabled() || mc.level == null || mc.player == null) return null;
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!main.useDepth || main.getDepthTextureView() == null || main.width <= 2 || main.height <= 2) return null;
      float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      Camera camera = mc.gameRenderer.mainCamera();

      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0 ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;
      this.clock = (this.clock + dt * this.speed.getValue()) % 100000.0;

  // fades in after dusk, out before dawn; rain clouds hide it; only where the sky is visible at all
      float sunA = camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partial) * (float) (Math.PI / 180.0);
      float sy = (float) Math.cos(sunA);
      float night = this.nightOnly.get() ? smooth(0.05F, -0.2F, sy) : 1.0F;
      float target = night * (1.0F - mc.level.getRainLevel(partial)) * (mc.level.dimensionType().hasSkyLight() ? 1.0F : 0.0F);
      this.visibility += (target - this.visibility) * (1.0F - (float) Math.exp(-dt * 0.8));
      if (this.visibility <= 0.002F) return null;

      int ratio = this.halfRes.get() ? 2 : 1;
      this.glow = PostFx.ensure(this.glow, "aurora glow", Math.max(1, main.width / ratio), Math.max(1, main.height / ratio), GpuFormat.RGBA16_FLOAT);

      float[] p = new float[64];
      new Matrix4f(projection).mul(viewRotation).invert().get(p, 0);
      p[16] = (float) this.clock;
      p[17] = this.intensity.getValue();
      p[18] = this.visibility;
      p[19] = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1.0F : 0.0F;
      float[][] cols = switch (this.palette.getValue()) {
         case "Arctic" -> new float[][]{{0.25F, 1.0F, 0.75F}, {0.2F, 0.75F, 1.0F}, {0.35F, 0.35F, 1.0F}};
         case "Crimson" -> new float[][]{{1.0F, 0.35F, 0.45F}, {0.85F, 0.2F, 0.6F}, {0.5F, 0.15F, 0.75F}};
         case "Dream" -> new float[][]{{1.0F, 0.6F, 0.9F}, {0.6F, 0.65F, 1.0F}, {0.55F, 1.0F, 0.9F}};
         default -> new float[][]{{0.25F, 1.0F, 0.45F}, {0.35F, 0.9F, 0.75F}, {0.75F, 0.25F, 0.85F}};
      };
      System.arraycopy(cols[0], 0, p, 20, 3);
      p[23] = switch (this.quality.getValue()) {
         case "Low" -> 16.0F;
         case "High" -> 40.0F;
         default -> 26.0F;
      };
      System.arraycopy(cols[1], 0, p, 24, 3);
  // curtain units per (horizontal distance / height): a few folded bands across the visible sky
      p[27] = 1.1F / this.size.getValue();
      System.arraycopy(cols[2], 0, p, 28, 3);
  // the curtains hang at a fixed world altitude (BASE_Y .. ), so they stay put when the player moves;
  // camera xz in curtain units, wrapped in double precision to keep the noise exact far from spawn
      Vec3 cam = camera.position();
      double unit = p[27] / (BASE_Y - 64.0);
      p[32] = (float) ((cam.x * unit) % 4096.0);
      p[33] = (float) ((cam.z * unit) % 4096.0);
      p[34] = (float) cam.y;
      p[35] = BASE_Y;
      p[36] = ratio;
      PostFx.run(MARCH, this.glow, p, false, "DepthSampler", main.getDepthTextureView());
  // light the curtains throw on the ground: mostly the bright lower edge colour
      float k = this.visibility * this.intensity.getValue();
      for (int i = 0; i < 3; i++) {
         this.ambient[i] = (cols[0][i] * 0.7F + cols[1][i] * 0.3F) * k;
      }
      return this.glow;
   }

  /** Average curtain colour times visibility and intensity this frame (0 when hidden). */
   public float[] ambient() {
      return this.ambient;
   }

   private static float smooth(float e0, float e1, float x) {
      float t = Math.max(0.0F, Math.min(1.0F, (x - e0) / (e1 - e0)));
      return t * t * (3.0F - 2.0F * t);
   }
}
