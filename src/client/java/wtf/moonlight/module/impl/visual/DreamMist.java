package wtf.moonlight.module.impl.visual;

import wtf.moonlight.util.render.ColorUtil;
import com.cubk.EventTarget;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.Camera;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.neon.NeonPalette;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 梦核雾：充满整个空间的体积雾，上下左右都有，远处的地形融进雾里，雾蒙蒙的。大尺度 3D 噪声分出浓雾团和薄纱（薄处也不会散开），
 * 随风翻卷；Ground Bias 让更多的雾沉到地面（高度图）上。光线步进到范围为止，范围外用同样平均浓度的解析雾接上。
 * 阳光被雾自身和方块（高度图）遮挡；火把等方块光照亮雾；玩家走过会搅动雾。
 * 半分辨率步进（每帧抖动）→ 时间累积（重投影 + 邻域钳制）→ 合成到世界画面（手持物品之前）。
 */
@ModuleInfo(name = "DreamMist", category = Categor.Visual)
public final class DreamMist extends Module {
   private static final RenderPipeline MARCH = PostFx.pipeline("mist_march", GpuFormat.RGBA16_FLOAT, "DepthSampler", "HeightSampler", "LightSampler");
   private static final RenderPipeline TEMPORAL = PostFx.pipeline("mist_temporal", GpuFormat.RGBA16_FLOAT, "CurSampler", "HistSampler", "DepthSampler");
   private static final RenderPipeline COMPOSITE = PostFx.pipeline("mist_composite", "InSampler", "MistSampler");
   private static final double PERIOD = 4096.0;
  /** 高度图半径（方块）。 */
   private static final int MAP_R = 64;
   private static final int MAP = MAP_R * 2 + 1;

  /** NeonPalette 的配色 + Overcast（阴天灰蓝雾）。 */
   private static final String[] PALETTES = java.util.stream.Stream.concat(java.util.Arrays.stream(NeonPalette.MODES), java.util.stream.Stream.of("Overcast")).toArray(String[]::new);
   private final ListValue palette = new ListValue("Palette", PALETTES, "Dreamcore", this);
   private final ListValue quality = new ListValue("Quality", new String[]{"Low", "Medium", "High"}, "Medium", this);
   private final SliderValue distance = new SliderValue("Distance", 64.0F, 16.0F, 160.0F, 4.0F, this);
   private final SliderValue density = new SliderValue("Density", 0.5F, 0.05F, 1.5F, 0.05F, this);
   private final SliderValue height = new SliderValue("Height", 2.0F, 0.5F, 12.0F, 0.25F, this);
  /** 0 = 雾均匀充满空间（上下都有），1 = 只是一层贴地雾。 */
   private final SliderValue groundBias = new SliderValue("Ground Bias", 0.3F, 0.0F, 1.0F, 0.05F, this);
   private final SliderValue coverage = new SliderValue("Coverage", 0.55F, 0.1F, 1.0F, 0.05F, this);
   private final SliderValue detail = new SliderValue("Detail", 1.0F, 0.0F, 1.5F, 0.05F, this);
   private final SliderValue opacity = new SliderValue("Opacity", 0.9F, 0.1F, 1.0F, 0.05F, this);
   private final SliderValue wind = new SliderValue("Wind Speed", 1.0F, 0.0F, 4.0F, 0.1F, this);
   private final SliderValue sunGlow = new SliderValue("Sun Glow", 1.0F, 0.0F, 2.5F, 0.05F, this);
   private final SliderValue lampGlow = new SliderValue("Lamp Glow", 1.0F, 0.0F, 2.5F, 0.05F, this);
  /** 浓雾带 / 薄雾区的尺度。 */
   private final SliderValue patchSize = new SliderValue("Patch Size", 1.0F, 0.5F, 4.0F, 0.25F, this);

  /** 着色器参数块 EdParams 的大小（vec4 P[160]）。 */
   private static final int PARAMS = 160 * 4;

  // 方块光体积（火把、灯笼、萤石等照亮雾）：64x32x64 格，按 y 切片铺成 8x4 的图集（RGBA8，r = 方块光 / 15）
   private static final int LX = 64, LY = 32, LZ = 64, TILES_X = 8;
   private static final int SLICES_PER_TICK = 4;
   private static final int LIGHT_W = LX * TILES_X, LIGHT_H = LZ * (LY / TILES_X);
   private final ByteBuffer lightBuild = ByteBuffer.allocateDirect(LIGHT_W * LIGHT_H * 4).order(ByteOrder.nativeOrder());
   private final ByteBuffer lightBytes = ByteBuffer.allocateDirect(LIGHT_W * LIGHT_H * 4).order(ByteOrder.nativeOrder());
   private RenderTarget lightTex;
   private int lightSlice = -1, buildLX, buildLY, buildLZ, lightX, lightY, lightZ;
   private boolean lightReady, lightDirty;

   private RenderTarget march, histA, histB, scene, heightTex;
   private double baseY = Double.NaN;
   private double driftX, driftZ;
   private long lastFrame;
   private int frame;

  // 高度图（RGBA8）：rg = MOTION_BLOCKING（挡光，含树叶/屋顶），ba = MOTION_BLOCKING_NO_LEAVES（地面）；相对 mapRefY 的 16 位定点
   private final ByteBuffer mapBytes = ByteBuffer.allocateDirect(MAP * MAP * 4).order(ByteOrder.nativeOrder());
   private boolean mapReady, mapDirty;
   private int mapX, mapZ, mapRefY, mapRefresh;
   private float mapMin, mapMax;

  // 上一帧（重投影用）
   private final Matrix4f prevViewProj = new Matrix4f();
   private Vec3 prevCam;
   private boolean historyValid;

   @Override
   public void onEnable() {
      this.lightReady = false;
      this.lightSlice = -1;
      this.baseY = Double.NaN;
      this.lastFrame = 0;
      this.mapReady = false;
      this.historyValid = false;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.baseY = Double.NaN;
      this.mapReady = false;
      this.historyValid = false;
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (!this.isEnabled() || mc.level == null || mc.player == null) return;
      int px = (int) Math.floor(mc.player.getX()), pz = (int) Math.floor(mc.player.getZ());
      boolean far = Math.abs(px - this.mapX - MAP_R) > 6 || Math.abs(pz - this.mapZ - MAP_R) > 6;
      if (!this.mapReady || far || ++this.mapRefresh >= 20) {
         this.mapRefresh = 0;
         this.buildMap(px, pz);
      }
      this.buildLightStep();
   }

  /** 方块光体积：每 tick 建 4 个 y 切片，8 tick 建完一整份再上传，然后马上开始下一份。 */
   private void buildLightStep() {
      if (this.lightSlice < 0) {
         this.buildLX = (int) Math.floor(mc.player.getX()) - LX / 2;
         this.buildLY = (int) Math.floor(mc.player.getEyeY()) - LY / 2 + 4;
         this.buildLZ = (int) Math.floor(mc.player.getZ()) - LZ / 2;
         this.lightSlice = 0;
      }
      net.minecraft.core.BlockPos.MutableBlockPos m = new net.minecraft.core.BlockPos.MutableBlockPos();
      ByteBuffer b = this.lightBuild;
      int end = Math.min(LY, this.lightSlice + SLICES_PER_TICK);
      for (int y = this.lightSlice; y < end; y++) {
         int tx = (y % TILES_X) * LX, tz = (y / TILES_X) * LZ;
         for (int z = 0; z < LZ; z++) {
            for (int x = 0; x < LX; x++) {
               m.set(this.buildLX + x, this.buildLY + y, this.buildLZ + z);
               int l = mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, m);
               b.put(((tz + z) * LIGHT_W + tx + x) * 4, (byte) (l * 17));
            }
         }
      }
      this.lightSlice = end;
      if (end >= LY) {
         for (int i = 0; i < b.capacity(); i += 4) {
            this.lightBytes.put(i, b.get(i));
            this.lightBytes.put(i + 3, (byte) 255);
         }
         this.lightX = this.buildLX;
         this.lightY = this.buildLY;
         this.lightZ = this.buildLZ;
         this.lightReady = true;
         this.lightDirty = true;
         this.lightSlice = -1;
      }
   }

   private void buildMap(int px, int pz) {
      this.mapX = px - MAP_R;
      this.mapZ = pz - MAP_R;
      this.mapRefY = (int) Math.floor(mc.player.getY());
      int minY = mc.level.getMinY();
      float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
      ByteBuffer b = this.mapBytes;
      b.clear();
      for (int z = 0; z < MAP; z++) {
         for (int x = 0; x < MAP; x++) {
            int wx = this.mapX + x, wz = this.mapZ + z;
            int roof = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz);
            int ground = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
            if (ground <= minY) {
  // 虚空 / 没加载的区块：当作没有地面（雾一直延伸到下面）、不挡光
               ground = this.mapRefY - 127;
               roof = this.mapRefY - 127;
            }
            float g = ground - this.mapRefY, r = roof - this.mapRefY;
            int qr = fixed(r), qg = fixed(g);
            b.put((byte) (qr >> 8)).put((byte) qr).put((byte) (qg >> 8)).put((byte) qg);
            int dx = x - MAP_R, dz = z - MAP_R;
            if (dx * dx + dz * dz <= 48 * 48 && Math.abs(g) < 40) {
               lo = Math.min(lo, g);
               hi = Math.max(hi, g);
            }
         }
      }
      b.flip();
      if (lo > hi) lo = hi = 0;
      this.mapMin = lo;
      this.mapMax = hi;
      this.mapReady = true;
      this.mapDirty = true;
   }

  /** 16 位定点（+128 格，1/256 格）：高度图用 RGBA8 存，26.2 的 OpenGL 后端只能按字节上传纹理。 */
   private static int fixed(float v) {
      return (int) Math.round((Math.max(-127.0F, Math.min(127.0F, v)) + 128.0) * 256.0);
   }

  /** Hook: level drawn, depth intact, hand not drawn yet (before Dreamcore's aerial fog). */
   public void fogPass(Matrix4f projection, Matrix4fc viewRotation) {
      if (!this.isEnabled() || mc.level == null || mc.player == null || !this.mapReady) return;
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!main.useDepth || main.getDepthTextureView() == null) return;
      int w = main.width, h = main.height;
      if (w <= 2 || h <= 2) return;
      int hw = Math.max(1, w / 2), hh = Math.max(1, h / 2);
      if (this.march != null && (this.march.width != hw || this.march.height != hh)) this.historyValid = false;
      this.march = PostFx.ensure(this.march, "dreammist march", hw, hh, GpuFormat.RGBA16_FLOAT);
      this.histA = PostFx.ensure(this.histA, "dreammist history a", hw, hh, GpuFormat.RGBA16_FLOAT);
      this.histB = PostFx.ensure(this.histB, "dreammist history b", hw, hh, GpuFormat.RGBA16_FLOAT);
      this.scene = PostFx.ensure(this.scene, "dreammist scene", w, h);
      this.heightTex = PostFx.ensure(this.heightTex, "dreammist heightmap", MAP, MAP, GpuFormat.RGBA8_UNORM);
      this.lightTex = PostFx.ensure(this.lightTex, "dreammist block light", LIGHT_W, LIGHT_H);
      if (this.lightDirty) {
         this.lightBytes.rewind();
         RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.lightTex.getColorTexture(), this.lightBytes, 0, 0, 0, 0, LIGHT_W, LIGHT_H);
         this.lightDirty = false;
      }
      if (this.mapDirty) {
         this.mapBytes.rewind();
         RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.heightTex.getColorTexture(), this.mapBytes, 0, 0, 0, 0, MAP, MAP);
         this.mapDirty = false;
      }

      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0 ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;
      Camera camera = mc.gameRenderer.mainCamera();
      Vec3 cam = camera.position();
      float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

  // 雾池水位 = 周围地面的中位高度（平滑跟随；站上高台雾留在下面）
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

      float sunA = camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partial) * (float) (Math.PI / 180.0);
  // SkyRenderer: Y(-90°) * X(sunAngle) applied to +Y
      float sx = -(float) Math.sin(sunA), sy = (float) Math.cos(sunA);
      float daylight = Math.max(0.15F, Math.min(1.0F, (sy + 0.15F) * 2.5F)) * (1.0F - mc.level.getRainLevel(partial) * 0.6F);
  // 太阳在地平线以下时用月亮方向（反向）照明，强度由 daylight 压低
      float lx = sy < -0.05F ? -sx : sx, ly = Math.max(0.08F, Math.abs(sy));
      float ll = (float) Math.sqrt(lx * lx + ly * ly);

      Matrix4f viewProj = new Matrix4f(projection).mul(viewRotation);
      float[] p = new float[PARAMS];
      new Matrix4f(viewProj).invert().get(p, 0);
      p[16] = (float) ox;
      p[17] = (float) oy;
      p[18] = (float) oz;
      p[19] = time;
      p[20] = lx / ll;
      p[21] = ly / ll;
      p[22] = 0.0F;
      p[23] = this.density.getValue();
      String pal = this.palette.getValue();
      boolean overcast = "Overcast".equals(pal);
      int c0 = overcast ? 0xFF587482 : NeonPalette.color(pal, 0.0F, 0.01F, 1.0F);
      int c1 = overcast ? 0xFF7593A0 : NeonPalette.color(pal, 0.45F, 0.01F, 1.0F);
  // 暗处偏粉彩、亮处接近奶白（Overcast：灰蓝，少掺白）
      int amb = ColorUtil.mixRgb(c0, 0xFFFFFFFF, overcast ? 0.05F : 0.35F), amb2 = ColorUtil.mixRgb(c1, 0xFFFFFFFF, overcast ? 0.05F : 0.35F);
      float night = 1.0F - daylight;
      amb = ColorUtil.mixRgb(amb, 0xFF6A6F9A, night * 0.6F);
      amb2 = ColorUtil.mixRgb(amb2, 0xFF5A5F8A, night * 0.6F);
      rgb(p, 24, amb);
      p[27] = (float) (this.baseY - cam.y);
      rgb(p, 28, overcast ? 0xFF8CA2AE : ColorUtil.mixRgb(c0, 0xFFFFFFFF, 0.8F));
      p[31] = this.height.getValue();
      rgb(p, 32, amb2);
      p[35] = (float) this.range();
  // Overcast: the sun is behind cloud, only a dim grey glow
      rgb(p, 36, overcast ? 0xFF6F7F88 : 0xFFFFE2C2);
      p[39] = this.coverage.getValue();
      p[40] = switch (this.quality.getValue()) {
  // 每条光线的步数（每帧抖动 + 时间累积：有效采样约为步数 × 7）
         case "Low" -> 12.0F;
         case "High" -> 28.0F;
         default -> 18.0F;
      };
      p[41] = this.sunGlow.getValue();
      boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
      p[42] = zeroToOne ? 1.0F : 0.0F;
      p[43] = daylight;
      p[44] = (float) (this.mapX - cam.x);
      p[45] = (float) (this.mapZ - cam.z);
      p[46] = (float) (this.mapRefY - cam.y);
      p[47] = MAP;
  // 浓淡分区的格子：16 格 × Patch Size，取最近的 2 的幂（噪声周期 4096 要能整除）
      p[48] = (float) Math.pow(2.0, Math.round(Math.log(16.0 * this.patchSize.getValue()) / Math.log(2.0)));
  // 步进范围外的解析雾（密度跟着 Density）
      p[49] = this.density.getValue();
      p[50] = this.frame++ % 64;
      p[51] = this.detail.getValue();
      int sky = ColorUtil.mixRgb(overcast ? 0xFF6A8290 : 0xFFB8CCFF, 0xFF20243A, night);
      rgb(p, 52, sky);
      int count = 0;
      for (Player pl : mc.level.players()) {
         if (count >= 8) break;
         if (pl.isRemoved() || pl.isSpectator() || pl.distanceToSqr(cam) > 48 * 48) continue;
         Vec3 pos = pl.getPosition(partial);
         int o = 56 + count * 4, v = 88 + count * 4;
         p[o] = (float) (pos.x - cam.x);
         p[o + 1] = (float) (pos.y - cam.y);
         p[o + 2] = (float) (pos.z - cam.z);
         p[o + 3] = pl.getBbWidth() * 1.1F;
         p[v] = (float) ((pl.getX() - pl.xo) * 20.0);
         p[v + 1] = (float) ((pl.getY() - pl.yo) * 20.0);
         p[v + 2] = (float) ((pl.getZ() - pl.zo) * 20.0);
         count++;
      }
      p[55] = count;

      int debug = Integer.getInteger("edmoonlight.mistDebug", 0);
      p[120] = (float) (this.lightX - cam.x);
      p[121] = (float) (this.lightY - cam.y);
      p[122] = (float) (this.lightZ - cam.z);
      p[123] = this.lightReady ? this.lampGlow.getValue() : 0.0F;
      p[124] = debug;
      p[125] = 0.0F;   // no y flip: texCoord and NDC agree on every backend (checked with mistDebug=7/8)
  // 周围地面的最低/最高点（相对相机）：雾层的步进高度范围
      p[126] = (float) (this.mapRefY + this.mapMin - cam.y);
      p[127] = (float) (this.mapRefY + this.mapMax - cam.y);
      p[128] = this.groundBias.getValue();
      PostFx.run(MARCH, this.march, p, false, "DepthSampler", main.getDepthTextureView(), "HeightSampler", this.heightTex.getColorTextureView(),
         "LightSampler", this.lightTex.getColorTextureView());

  // 时间累积：重投影到上一帧，邻域钳制后混合
      float[] tp = new float[64];
      System.arraycopy(p, 0, tp, 0, 16);
      this.prevViewProj.get(tp, 16);
      boolean jump = this.prevCam == null || this.prevCam.distanceToSqr(cam) > 16.0;
      if (!jump) {
         tp[32] = (float) (cam.x - this.prevCam.x);
         tp[33] = (float) (cam.y - this.prevCam.y);
         tp[34] = (float) (cam.z - this.prevCam.z);
      }
      tp[35] = (debug > 0 && debug < 5) || Boolean.getBoolean("edmoonlight.mistNoTaa") ? 0.0F : this.historyValid && !jump ? 0.86F : 0.0F;
      tp[36] = zeroToOne ? 1.0F : 0.0F;
      tp[37] = (float) this.range();
      tp[38] = p[125];
      PostFx.run(TEMPORAL, this.histB, tp, false, "CurSampler", this.march.getColorTextureView(),
         "HistSampler", this.histA.getColorTextureView(), "DepthSampler", main.getDepthTextureView());
      RenderTarget t = this.histA;
      this.histA = this.histB;
      this.histB = t;
      this.prevViewProj.set(viewProj);
      this.prevCam = cam;
      this.historyValid = true;

      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, w, h);
      PostFx.run(COMPOSITE, main.getColorTextureView(), new float[]{this.opacity.getValue(), (float) debug}, true,
         "InSampler", this.scene.getColorTextureView(), "MistSampler", this.histA.getColorTextureView());
   }

  /** 步进范围：至少 32 格。 */
   private double range() {
      return Math.max(32.0, this.distance.getValue());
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
