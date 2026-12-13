package wtf.moonlight.module.impl.visual;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.core.Holder;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * Moonlight：把主世界锁在满月的夜里，天空换成会自转的星空，加流星、银河、薄云、月晕和一轮大月亮，
 * 地面打上清冷的月光和屏幕空间光线步进的动态阴影，月亮周围有体积光束。
 * <p>
 * 时间：{@code ClientClockManagerMixin} 把主世界时钟读数换成 {@link #forcedTicks}（只影响客户端画面，不发包）。
 * 星空只取决于视线方向，玩家平移时不动；星空绕倾斜的天极自己慢慢转，月亮沿方位角缓慢漂移，阴影随之变化。
 * 两个 pass：月亮光束（半分辨率）→ 合成（天空像素重画星空 / 月亮，地形像素做月光、阴影、远景雾、冷色调）。
 * 挂在 Ambience AO 之后、Aurora 之前，所以极光叠在星空上、积水和雾在月光之后。
 */
@ModuleInfo(name = "Moonlight", category = Categor.Visual)
public final class MoonlightSky extends Module {
   private final LabelValue groupSky = this.group("Sky");
   private final SliderValue nightTime = new SliderValue("Night Time", 18000.0F, 13000.0F, 23000.0F, 100.0F, this);
   private final SliderValue starDensity = new SliderValue("Star Density", 1.0F, 0.3F, 2.5F, 0.05F, this);
   private final SliderValue starBrightness = new SliderValue("Star Brightness", 1.0F, 0.2F, 3.0F, 0.05F, this);
   private final SliderValue starSpin = new SliderValue("Star Spin", 1.0F, 0.0F, 6.0F, 0.1F, this);
   private final BoolValue milkyWay = new BoolValue("Milky Way", true, this);
   private final BoolValue meteors = new BoolValue("Meteors", true, this);
   private final SliderValue meteorRate = new SliderValue("Meteor Rate", 8.0F, 1.0F, 40.0F, 1.0F, this, this.meteors::get);
   private final SliderValue clouds = new SliderValue("Night Clouds", 0.3F, 0.0F, 1.0F, 0.05F, this);

   private final LabelValue groupMoon = this.group("Moon");
  /** 1.0 = a moon about 22 degrees across, resting on the horizon: big enough to make the player feel small. */
   private final SliderValue moonSize = new SliderValue("Moon Size", 1.0F, 0.15F, 1.8F, 0.05F, this);
  /** Height of the moon's lower edge above the horizon, in degrees (negative: partly hidden below it). */
   private final SliderValue moonAltitude = new SliderValue("Moon Altitude", -6.0F, -15.0F, 60.0F, 1.0F, this);
   private final SliderValue moonDrift = new SliderValue("Moon Drift", 0.5F, 0.0F, 5.0F, 0.1F, this);
   private final BoolValue moonHalo = new BoolValue("Moon Halo", true, this);
   private final BoolValue shafts = new BoolValue("Light Shafts", true, this);
   private final SliderValue shaftStrength = new SliderValue("Shaft Strength", 0.6F, 0.05F, 2.0F, 0.05F, this, this.shafts::get);

   private final LabelValue groupLight = this.group("Light");
   private final SliderValue moonlight = new SliderValue("Moonlight", 1.0F, 0.0F, 2.5F, 0.05F, this);
   private final BoolValue shadows = new BoolValue("Shadows", true, this);
   private final SliderValue shadowStrength = new SliderValue("Shadow Strength", 0.75F, 0.1F, 1.0F, 0.05F, this, this.shadows::get);
  /** Blocks from the camera up to which surfaces receive shadows (traced through the world, not the screen). */
   private final SliderValue shadowRange = new SliderValue("Shadow Range", 192.0F, 32.0F, 256.0F, 8.0F, this, this.shadows::get);
   private final ListValue quality = new ListValue("Quality", new String[]{"Low", "Medium", "High"}, "Medium", this);
   private final BoolValue starlight = new BoolValue("Starlight", true, this);
   private final BoolValue coldGrade = new BoolValue("Cold Grade", true, this);
   private final BoolValue horizonMist = new BoolValue("Horizon Mist", true, this);

   private final LabelValue groupMood = this.group("Mood");
  /** Emptier, darker, less saturated world, deeper vignette, a little film grain. */
   private final BoolValue lonely = new BoolValue("Lonely Mood", true, this);
  /** Moonlit mist lying in the low ground; glows towards the moon and turns what stands in front of it into silhouettes. */
   private final SliderValue groundFog = new SliderValue("Ground Fog", 0.6F, 0.0F, 2.0F, 0.05F, this);

   private static final RenderPipeline SHAFTS = PostFx.pipeline("moonlight_shafts", GpuFormat.RGBA16_FLOAT, "DepthSampler");
   private static final RenderPipeline COMPOSITE = PostFx.pipeline("moonlight", "InSampler", "DepthSampler", "ShaftSampler", "AuroraSampler",
      "VoxelSampler", "FlagSampler", "HeightSampler");
   /** Entities with shadows (bounding capsule + range of parts) at P[77 ..], body-part boxes at P[101 ..]. */
   private static final int SHADOW_ENTITIES = 12;
   private static final int PARTS = 72;
   private static final int ENTITY_BASE = 308;
   private static final int PART_BASE = 404;
   private static final int METEORS = 4;
   /** Bright stars drawn one by one in screen space (halo, diffraction spikes), not on the star grid. */
   private static final int BRIGHT_STARS = 40;
   /** {x, y, z, class + magnitude} in star space, fixed seed so the sky is the same every time. */
   private static final float[][] BRIGHT = brightCatalogue();
   /** Full moon (phase 0 starts at tick 0 of the 8-day cycle) at the chosen night time. */
   private static final long MOON_CYCLE = 24000L * 8L;

   private RenderTarget scene;
   private RenderTarget shaftTex;
   /** Bound as AuroraSampler when Aurora draws nothing this frame. */
   private RenderTarget noAurora;
   /** Bound in place of the world textures while shadows are off. */
   private RenderTarget dummy;
   private final MoonShadows world = new MoonShadows();
   private final Meteor[] meteorSlots = new Meteor[METEORS];
   private final Random random = new Random();
   private double clock;
   private long lastFrame;
   private float meteorTimer;
   private float visibility;
   /** 1 under the open sky, 0 deep in a cave (sky light at the camera, smoothed): moonlight and fog fade with it. */
   private float outdoor = 1.0F;

   private static final class Meteor {
      final Vector3f start = new Vector3f();
      final Vector3f tangent = new Vector3f();
      float age;
      float life;
      float speed;
      float length;
      float brightness;
   }

   @Override
   public void onEnable() {
      this.lastFrame = 0;
      this.visibility = 0.0F;
      this.meteorTimer = 1.5F;
      for (int i = 0; i < METEORS; i++) this.meteorSlots[i] = null;
      this.world.reset();
      MoonShadows.setActive(true);
   }

   @Override
   public void onDisable() {
      MoonShadows.setActive(false);
   }

   /**
    * Called from {@code ClientClockManagerMixin} for every clock read on the client.
    * Returns the overworld clock frozen at the chosen night time (full moon), or {@code real} unchanged.
    */
   /** True when this module repaints the sky this frame (Aurora then hands its glow over instead of compositing it). */
   public static boolean handlesSky() {
      Client client = Client.INSTANCE;
      if (client == null || client.getModuleManager() == null || mc.level == null) return false;
      MoonlightSky module = client.getModuleManager().getModule(MoonlightSky.class);
      return module != null && module.isEnabled() && mc.level.dimensionType().hasSkyLight();
   }

   public static long forcedTicks(Holder<WorldClock> clock, long real) {
      Client client = Client.INSTANCE;
      if (client == null || client.getModuleManager() == null) return real;
      MoonlightSky module = client.getModuleManager().getModule(MoonlightSky.class);
      if (module == null || !module.isEnabled() || !clock.is(WorldClocks.OVERWORLD)) return real;
      return Math.floorDiv(real, MOON_CYCLE) * MOON_CYCLE + (long) module.nightTime.getValue().floatValue();
   }

   /** Hook: level drawn (sky depth = 0), after Ambience AO, before Aurora / NeonPuddles / DreamMist. */
   public void scenePass(Matrix4f projection, Matrix4fc viewRotation) {
      if (!this.isEnabled() || mc.level == null || mc.player == null) return;
      if (!mc.level.dimensionType().hasSkyLight()) return;
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!main.useDepth || main.getDepthTextureView() == null || main.width <= 8 || main.height <= 8) return;
      float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      Camera camera = mc.gameRenderer.mainCamera();

      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0 ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;
      this.clock = (this.clock + dt) % 1000000.0;
      this.visibility = Math.min(1.0F, this.visibility + dt * 0.8F);
      float rain = mc.level.getRainLevel(partial);
      float thunder = mc.level.getThunderLevel(partial);
      this.tickMeteors(dt);
      int sky = mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, net.minecraft.core.BlockPos.containing(camera.position()));
      float outdoorTarget = Math.min(1.0F, sky / 12.0F);
      this.outdoor += (outdoorTarget - this.outdoor) * (1.0F - (float) Math.exp(-dt * 1.5));

      Matrix4f viewProj = new Matrix4f(projection).mul(viewRotation);
      Matrix4f inv = new Matrix4f(viewProj).invert();
      boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();

      // moon: fixed elevation, azimuth drifting slowly so the shadows move
      float radius = (float) Math.toRadians(11.0) * this.moonSize.getValue();
      float elev = (float) Math.toRadians(this.moonAltitude.getValue()) + radius;
      float az = (float) (2.2 + this.clock * this.moonDrift.getValue() * 0.004);
      Vector3f moon = new Vector3f((float) (Math.cos(elev) * Math.sin(az)), (float) Math.sin(elev), (float) (Math.cos(elev) * Math.cos(az)));
      Vector4f clip = viewProj.transform(new Vector4f(moon.x * 100.0F, moon.y * 100.0F, moon.z * 100.0F, 1.0F));
      boolean onScreen = clip.w > 0.0F;
      float msx = onScreen ? (clip.x / clip.w) * 0.5F + 0.5F : 0.5F;
      float msy = onScreen ? (clip.y / clip.w) * 0.5F + 0.5F : 0.5F;

      // stars turn around a tilted celestial pole
      float starAngle = (float) (this.clock * this.starSpin.getValue() * 0.006 % (Math.PI * 2.0));
      Matrix3f starRot = new Matrix3f().rotateX((float) Math.toRadians(-50.0)).rotateY(starAngle);

      float pixelAngle = 2.0F / (projection.m11() * main.height);
      float weather = 1.0F - rain * 0.85F;

      // ---- light shafts (half resolution)
      boolean doShafts = this.shafts.get() && onScreen && weather > 0.05F;
      int sw = Math.max(1, main.width / 2), sh = Math.max(1, main.height / 2);
      this.shaftTex = PostFx.ensure(this.shaftTex, "moonlight shafts", doShafts ? sw : 2, doShafts ? sh : 2, GpuFormat.RGBA16_FLOAT);
      if (doShafts) {
         float[] s = new float[32];
         inv.get(s, 0);
         s[16] = moon.x;
         s[17] = moon.y;
         s[18] = moon.z;
         s[19] = zeroToOne ? 1.0F : 0.0F;
         s[20] = msx;
         s[21] = msy;
         s[22] = radius;
         s[23] = (float) this.clock;
         PostFx.run(SHAFTS, this.shaftTex, s, false, "DepthSampler", main.getDepthTextureView());
      } else {
         PostFx.clear(this.shaftTex);
      }

      // ---- composite
      float[] p = new float[1268];
      inv.get(p, 0);
      viewProj.get(p, 16);
      p[32] = (float) this.clock;
      p[33] = zeroToOne ? 1.0F : 0.0F;
      p[34] = this.moonlight.getValue() * this.visibility * (1.0F - rain * 0.6F) * (0.25F + 0.75F * this.outdoor);
      p[35] = this.shadows.get() ? this.shadowStrength.getValue() * weather : 0.0F;
      p[36] = moon.x;
      p[37] = moon.y;
      p[38] = moon.z;
      p[39] = radius;
      // moonlight: silver with a little blue, not icy
      p[40] = 0.76F;
      p[41] = 0.84F;
      p[42] = 1.0F;
      p[43] = this.starDensity.getValue();
      Vector3f col = new Vector3f();
      for (int i = 0; i < 3; i++) {
         starRot.getColumn(i, col);
         p[44 + i * 4] = col.x;
         p[45 + i * 4] = col.y;
         p[46 + i * 4] = col.z;
      }
      p[47] = this.starBrightness.getValue() * weather * this.visibility;
      p[51] = pixelAngle;
      p[55] = thunder;
      p[57] = this.shadowRange.getValue();
      p[58] = mc.options.getEffectiveRenderDistance() * 16.0F;
      p[59] = this.horizonMist.get() ? 1.0F : 0.0F;
      int fog = camera.attributeProbe().getValue(EnvironmentAttributes.FOG_COLOR, partial);
      p[60] = (fog >> 16 & 0xFF) / 255.0F;
      p[61] = (fog >> 8 & 0xFF) / 255.0F;
      p[62] = (fog & 0xFF) / 255.0F;
      p[63] = Math.min(1.0F, this.clouds.getValue() + rain * 0.6F);
      p[64] = msx;
      p[65] = msy;
      p[66] = doShafts ? 1.0F : 0.0F;
      p[67] = this.shaftStrength.getValue() * weather;
      for (int i = 0; i < METEORS; i++) {
         Meteor m = this.meteorSlots[i];
         int o = 68 + i * 8;
         if (m == null || !this.meteors.get()) continue;
         float travel = m.speed * m.age;
         Vector3f head = rotateToward(m.start, m.tangent, travel);
         Vector3f tail = rotateToward(m.start, m.tangent, Math.max(0.0F, travel - m.length));
         float k = m.age / m.life;
         float env = (float) Math.sin(Math.PI * Math.min(1.0F, k)) * (k < 0.15F ? k / 0.15F : 1.0F);
         p[o] = head.x;
         p[o + 1] = head.y;
         p[o + 2] = head.z;
         p[o + 3] = env * m.brightness * weather;
         p[o + 4] = tail.x;
         p[o + 5] = tail.y;
         p[o + 6] = tail.z;
         p[o + 7] = 1.0F;
      }
      p[100] = this.milkyWay.get() ? 1.0F : 0.0F;
      p[101] = this.moonHalo.get() ? weather : 0.0F;
      p[102] = this.coldGrade.get() ? 1.0F : 0.0F;
      p[103] = this.starlight.get() ? weather : 0.0F;
      // camera xz for the cloud layer, wrapped in double precision
      Vec3 cam = camera.position();
      p[104] = (float) ((cam.x / 600.0) % 2048.0);
      p[105] = (float) ((cam.z / 600.0) % 2048.0);
      // bright stars: rotate from star space into the world (starRot maps world -> star space)
      int bright = Math.round(BRIGHT_STARS * Math.min(1.0F, this.starDensity.getValue() / 1.5F));
      p[106] = bright;
      p[272] = (float) camera.position().y;
      p[273] = this.groundFog.getValue() * (1.0F + rain * 0.5F) * this.outdoor;
      p[274] = mc.level.getSeaLevel();
      p[275] = this.lonely.get() ? 1.0F : 0.0F;
      // light on the ground comes from the moon's side but at least 25 degrees up: a moon resting on the horizon
      // would otherwise only graze the ground and leave the world black
      float lightElev = Math.max(elev, (float) Math.toRadians(25.0));
      p[276] = (float) (Math.cos(lightElev) * Math.sin(az));
      p[277] = (float) Math.sin(lightElev);
      p[278] = (float) (Math.cos(lightElev) * Math.cos(az));
      Vector3f sd = new Vector3f();
      for (int i = 0; i < bright; i++) {
         float[] b = BRIGHT[i];
         starRot.transformTranspose(sd.set(b[0], b[1], b[2]));
         int o = 112 + i * 4;
         p[o] = sd.x;
         p[o + 1] = sd.y;
         p[o + 2] = sd.z;
         p[o + 3] = b[3];
      }
      p[107] = rain;
      boolean worldShadows = this.shadows.get() && p[35] > 0.0F;
      if (worldShadows) {
         this.fillShadowParams(p, cam, partial);
      }
      // Aurora: composited here, behind the night clouds, washed out by the moon, lighting the ground a little
      RenderTarget auroraGlow = null;
      Aurora aurora = Client.INSTANCE.getModuleManager().getModule(Aurora.class);
      if (aurora != null) {
         auroraGlow = aurora.glowPass(projection, viewRotation);
      }
      if (auroraGlow != null) {
         float[] amb = aurora.ambient();
         p[108] = amb[0];
         p[109] = amb[1];
         p[110] = amb[2];
         p[111] = 1.0F;
      } else {
         this.noAurora = PostFx.ensure(this.noAurora, "moonlight no aurora", 2, 2, GpuFormat.RGBA16_FLOAT);
         PostFx.clear(this.noAurora);
         auroraGlow = this.noAurora;
      }

      this.scene = PostFx.ensure(this.scene, "moonlight scene", main.width, main.height);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
      PostFx.run(COMPOSITE, main.getColorTextureView(), p, false, "InSampler", this.scene.getColorTextureView(),
         "DepthSampler", main.getDepthTextureView(), "ShaftSampler", new PostFx.Linear(this.shaftTex.getColorTextureView()),
         "AuroraSampler", new PostFx.Linear(auroraGlow.getColorTextureView()),
         "VoxelSampler", worldShadows ? this.world.voxels().getColorTextureView() : this.dummy().getColorTextureView(),
         "FlagSampler", worldShadows ? this.world.flagTexture().getColorTextureView() : this.dummy().getColorTextureView(),
         "HeightSampler", worldShadows ? this.world.heights().getColorTextureView() : this.dummy().getColorTextureView());
   }

   private RenderTarget dummy() {
      if (this.dummy == null) {
         this.dummy = PostFx.ensure(null, "moonlight dummy", 2, 2);
         PostFx.clear(this.dummy);
      }
      return this.dummy;
   }

   /**
    * Uploads this frame's share of world data and writes the shadow parameters (P[72 ..]): voxel and heightmap
    * windows relative to the camera block (small integers, exact in floats), quality, and the entity body parts.
    */
   private void fillShadowParams(float[] p, Vec3 cam, float partial) {
      this.world.update(mc.level, cam.x, cam.y, cam.z, 24);
      int bx = (int) Math.floor(cam.x), by = (int) Math.floor(cam.y), bz = (int) Math.floor(cam.z);
      p[288] = bx & 127;
      p[289] = by & 127;
      p[290] = bz & 127;
      p[291] = mc.level.getMinY() - by;
      p[292] = (float) (cam.x - bx);
      p[293] = (float) (cam.y - by);
      p[294] = (float) (cam.z - bz);
      p[296] = this.world.winX * 16 - bx;
      p[297] = this.world.winY * 16 - by;
      p[298] = this.world.winZ * 16 - bz;
      int[] steps = switch (this.quality.getValue()) {
         case "Low" -> new int[]{96, 96};
         case "High" -> new int[]{240, 256};
         default -> new int[]{160, 160};
      };
      p[299] = steps[0];
      p[300] = bx & (MoonShadows.H_SIZE - 1);
      p[301] = bz & (MoonShadows.H_SIZE - 1);
      p[302] = this.world.hWinX * 16 - bx;
      p[303] = this.world.hWinZ * 16 - bz;
      p[304] = steps[1];
      p[305] = this.shadowRange.getValue();
      p[306] = mc.level.getMaxY() + 1 - by;
      p[307] = this.world.maxTop(mc.level.getMaxY() + 1) - by;

      // entities: the player first (so the own shadow shows in first person), then the closest others
      java.util.List<net.minecraft.world.entity.LivingEntity> list = new java.util.ArrayList<>();
      if (mc.player != null && !mc.player.isInvisible() && !mc.player.isSpectator()) list.add(mc.player);
      net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(cam, cam).inflate(48.0);
      java.util.List<net.minecraft.world.entity.LivingEntity> others = mc.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box,
         e -> e != mc.player && !e.isInvisible() && !e.isSpectator());
      others.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(cam)));
      for (net.minecraft.world.entity.LivingEntity e : others) {
         if (list.size() >= SHADOW_ENTITIES) break;
         list.add(e);
      }
      BodyParts parts = new BodyParts(p, cam);
      int n = 0;
      for (net.minecraft.world.entity.LivingEntity e : list) {
         int start = parts.count;
         if (!parts.addEntity(e, partial)) break;
         int count = parts.count - start;
         // bounding capsule: generous, limbs swing out of the hitbox
         Vec3 pos = e.getPosition(partial);
         float w = e.getBbWidth(), h = e.getBbHeight();
         float rb = Math.max(w, h * 0.35F) * 0.75F + 0.35F;
         int o = ENTITY_BASE + n * 8;
         p[o] = (float) (pos.x - cam.x);
         p[o + 1] = (float) (pos.y - cam.y) + Math.min(rb, h * 0.5F);
         p[o + 2] = (float) (pos.z - cam.z);
         p[o + 3] = rb;
         p[o + 4] = (float) (pos.x - cam.x);
         p[o + 5] = (float) (pos.y - cam.y) + Math.max(h - rb, h * 0.5F);
         p[o + 6] = (float) (pos.z - cam.z);
         p[o + 7] = start + count * 64.0F;
         n++;
      }
      p[295] = n;
   }

   /**
    * Splits an entity into oriented boxes for its shadow, posed from its body yaw and walk animation: head, torso,
    * arms and legs in the proportions of the model, so a player throws a player-shaped silhouette. Animals get a body,
    * four legs and a head; swimming / gliding / sleeping bodies lie down. Boxes are not softened here: the shader adds
    * the penumbra.
    */
   private static final class BodyParts {
      private final float[] p;
      private final Vec3 cam;
      int count;
      private double ox, oy, oz, fx, fz, rx, rz;

      BodyParts(float[] p, Vec3 cam) {
         this.p = p;
         this.cam = cam;
      }

      boolean addEntity(net.minecraft.world.entity.LivingEntity e, float partial) {
         Vec3 pos = e.getPosition(partial);
         float w = e.getBbWidth(), h = e.getBbHeight();
         double yaw = Math.toRadians(net.minecraft.util.Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot));
         this.ox = pos.x - this.cam.x;
         this.oy = pos.y - this.cam.y;
         this.oz = pos.z - this.cam.z;
         this.fx = -Math.sin(yaw);
         this.fz = Math.cos(yaw);
         this.rx = Math.cos(yaw);
         this.rz = Math.sin(yaw);
         float speed = Math.min(1.0F, e.walkAnimation.speed(partial));
         float phase = e.walkAnimation.position(partial) * 0.6662F;
         net.minecraft.world.entity.Pose pose = e.getPose();
         if (pose == net.minecraft.world.entity.Pose.SWIMMING || pose == net.minecraft.world.entity.Pose.FALL_FLYING
            || pose == net.minecraft.world.entity.Pose.SLEEPING || pose == net.minecraft.world.entity.Pose.SPIN_ATTACK) {
            // lying along the body's forward: up = forward
            double len = Math.max(0.5, h * 0.42);
            return this.box(0.0, Math.max(0.2, w * 0.4), 0.0, 1.0, 0.0, 0.0, Math.max(0.16, w * 0.42), len, Math.max(0.16, w * 0.3));
         }
         if (h > w * 1.3F) {
            return this.humanoid(e, w, h, speed, phase, partial);
         }
         return this.animal(w, h, speed, phase);
      }

      /** Upright bodies: the model's proportions (1.8 blocks tall for a player). */
      private boolean humanoid(net.minecraft.world.entity.LivingEntity e, float w, float h, float speed, float phase, float partial) {
         double sy = h / 1.8, sx = Math.max(0.6, Math.min(w / 0.6, 1.6));
         double legA = Math.cos(phase) * 1.4 * speed;
         double armA = Math.cos(phase + Math.PI) * 1.0 * speed;
         double attack = e.getAttackAnim(partial);
         double hip = Math.min(0.675 * sy, h * 0.4), shoulder = h - 0.45 * sy;
         double lw = 0.1125 * sx, half = Math.max(0.02, (shoulder - hip) * 0.5);
         double midY = (hip + shoulder) * 0.5;
         // legs
         if (!this.limb(-0.1125 * sx, hip, half, legA, lw, lw)) return false;
         if (!this.limb(0.1125 * sx, hip, half, -legA, lw, lw)) return false;
         // torso
         if (!this.box(0.0, midY, 0.0, 0.0, 1.0, 0.0, 0.225 * sx, half, 0.1125 * sx)) return false;
         // arms: the right one swings forward when attacking
         if (!this.limb(-0.3375 * sx, shoulder, half, armA, lw, lw)) return false;
         if (!this.limb(0.3375 * sx, shoulder, half, -armA + attack * 1.8, lw, lw)) return false;
         // head
         double hh = 0.225 * sy;
         return this.box(0.0, h - hh, 0.0, 0.0, 1.0, 0.0, 0.225 * sx, hh, 0.2 * sx);
      }

      private boolean animal(float w, float h, float speed, float phase) {
         double legA = Math.cos(phase) * 1.2 * speed;
         double bodyY = h * 0.62, bodyUp = h * 0.22, bodyFwd = w * 0.55, bodySide = w * 0.42;
         if (!this.box(0.0, bodyY, 0.0, 0.0, 1.0, 0.0, bodySide, bodyUp, bodyFwd)) return false;
         double hipY = bodyY - bodyUp * 0.5, legLen = Math.max(0.06, hipY * 0.5), legR = Math.max(0.06, w * 0.11);
         double fwdOff = w * 0.38, sideOff = w * 0.3;
         if (!this.limbAt(fwdOff, sideOff, hipY, legLen, legA, legR, legR)) return false;
         if (!this.limbAt(fwdOff, -sideOff, hipY, legLen, -legA, legR, legR)) return false;
         if (!this.limbAt(-fwdOff, sideOff, hipY, legLen, -legA, legR, legR)) return false;
         if (!this.limbAt(-fwdOff, -sideOff, hipY, legLen, legA, legR, legR)) return false;
         double head = Math.max(0.14, Math.min(w, h) * 0.3);
         return this.box(bodyFwd + head * 0.8, bodyY + bodyUp * 0.4, 0.0, 0.0, 1.0, 0.0, head, head * 0.9, head);
      }

      /** A limb hanging from (forward 0, sideways side, height pivotY) and swung by 'angle' about the sideways axis. */
      private boolean limb(double side, double pivotY, double len, double angle, double halfRight, double halfFwd) {
         return this.limbAt(0.0, side, pivotY, len, angle, halfRight, halfFwd);
      }

      private boolean limbAt(double fwd, double side, double pivotY, double len, double angle, double halfRight, double halfFwd) {
         double sf = Math.sin(angle), cf = Math.cos(angle);
         return this.box(fwd + sf * len, pivotY - cf * len, side, sf, -cf, 0.0, halfRight, len, halfFwd);
      }

      /**
       * One oriented box in body space: centre at (forward cf, height cy, sideways cs) above the feet, 'up' given in
       * body space (forward, height, sideways), with half extents along right (cross of up and forward), up and
       * forward. Forward is the body's horizontal facing.
       */
      private boolean box(double cf, double cy, double cs, double uf, double uy, double us,
                          double halfRight, double halfUp, double halfFwd) {
         if (this.count >= PARTS) return false;
         double ux = this.fx * uf + this.rx * us, uz = this.fz * uf + this.rz * us;
         double n = Math.sqrt(ux * ux + uy * uy + uz * uz);
         if (n < 1e-5) { uy = 1.0; n = 1.0; }
         int o = PART_BASE + this.count * 12;
         this.p[o] = (float) (this.ox + this.fx * cf + this.rx * cs);
         this.p[o + 1] = (float) (this.oy + cy);
         this.p[o + 2] = (float) (this.oz + this.fz * cf + this.rz * cs);
         this.p[o + 3] = (float) Math.max(halfRight, 0.01);
         this.p[o + 4] = (float) (ux / n);
         this.p[o + 5] = (float) (uy / n);
         this.p[o + 6] = (float) (uz / n);
         this.p[o + 7] = (float) Math.max(halfUp, 0.01);
         this.p[o + 8] = (float) this.fx;
         this.p[o + 9] = 0.0F;
         this.p[o + 10] = (float) this.fz;
         this.p[o + 11] = (float) Math.max(halfFwd, 0.01);
         this.count++;
         return true;
      }
   }

   private static float[][] brightCatalogue() {
      Random r = new Random(0x4D6F6F6EL);
      float[][] out = new float[BRIGHT_STARS][];
      for (int i = 0; i < BRIGHT_STARS; i++) {
         // uniform on the sphere
         float z = r.nextFloat() * 2.0F - 1.0F;
         float a = r.nextFloat() * (float) (Math.PI * 2.0);
         float q = (float) Math.sqrt(1.0F - z * z);
         // a couple of dazzling ones, most just bright; magnitude in [0, 1)
         float mag = Math.min(0.999F, (float) Math.pow(r.nextFloat(), 2.2) * (i < 3 ? 1.0F : 0.75F) + (i < 3 ? 0.55F : 0.1F));
         // spectral class 0 blue .. 4 red; bright stars lean blue-white, a few orange / red giants
         float c = r.nextFloat();
         int cls = c < 0.25F ? 0 : c < 0.6F ? 1 : c < 0.8F ? 2 : c < 0.93F ? 3 : 4;
         out[i] = new float[]{q * (float) Math.cos(a), z, q * (float) Math.sin(a), cls + mag};
      }
      return out;
   }

   private void tickMeteors(float dt) {
      for (int i = 0; i < METEORS; i++) {
         Meteor m = this.meteorSlots[i];
         if (m != null) {
            m.age += dt;
            if (m.age >= m.life) this.meteorSlots[i] = null;
         }
      }
      if (!this.meteors.get()) return;
      this.meteorTimer -= dt;
      if (this.meteorTimer > 0.0F) return;
      // Poisson-ish arrivals: Meteor Rate per minute on average, occasional quick pairs
      float mean = 60.0F / this.meteorRate.getValue();
      this.meteorTimer = (float) (-Math.log(1.0 - this.random.nextDouble() * 0.95) * mean);
      for (int i = 0; i < METEORS; i++) {
         if (this.meteorSlots[i] == null) {
            this.meteorSlots[i] = this.spawnMeteor();
            return;
         }
      }
   }

   private Meteor spawnMeteor() {
      Meteor m = new Meteor();
      double az = this.random.nextDouble() * Math.PI * 2.0;
      // mostly above the horizon; one in five below it, seen only when looking down into the void
      double el = Math.toRadians(this.random.nextFloat() < 0.2F ? -(20.0 + this.random.nextDouble() * 50.0) : 25.0 + this.random.nextDouble() * 50.0);
      m.start.set((float) (Math.cos(el) * Math.sin(az)), (float) Math.sin(el), (float) (Math.cos(el) * Math.cos(az)));
      // travel mostly sideways and a bit downward
      Vector3f side = new Vector3f(m.start).cross(0.0F, 1.0F, 0.0F).normalize();
      if (this.random.nextBoolean()) side.negate();
      Vector3f down = new Vector3f(side).cross(m.start).normalize();
      if (down.y > 0.0F && m.start.y > 0.0F) down.negate();
      float tilt = 0.25F + this.random.nextFloat() * 0.6F;
      m.tangent.set(side).mul(1.0F - tilt).add(new Vector3f(down).mul(tilt));
      // project onto the tangent plane of start, normalize
      m.tangent.sub(new Vector3f(m.start).mul(m.tangent.dot(m.start))).normalize();
      m.life = 0.5F + this.random.nextFloat() * 0.9F;
      m.speed = 0.45F + this.random.nextFloat() * 0.6F;
      m.length = 0.12F + this.random.nextFloat() * 0.18F;
      m.brightness = 0.6F + this.random.nextFloat() * 1.2F;
      return m;
   }

   /** Rotate unit vector {@code a} by {@code angle} radians along the great circle with tangent {@code t}. */
   private static Vector3f rotateToward(Vector3f a, Vector3f t, float angle) {
      float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
      return new Vector3f(a).mul(c).add(new Vector3f(t).mul(s));
   }
}
