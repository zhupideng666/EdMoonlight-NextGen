package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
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
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 雨后积水（写实）：露天的方块顶面上积起一滩滩水洼，远处也有。
 * 延迟渲染：关卡画完后（手之前）一次全屏通道，用深度重建每个像素的位置和法线，朝上、且是这一列露天顶面的地方才能积水。
 * 水深：玩家附近是 GPU 浅水模拟（水往坑里流、脚踩会推开水、带出波纹），更远处是同一个噪声场按地形高度图往低洼处偏的程序化水洼。
 * 着色：水洼周围的地面被打湿变暗；水面是菲涅尔镜面，屏幕空间反射（射出屏幕时用天空色），下雨时有雨滴涟漪，太阳有高光。
 * 只在会下雨的生物群系积水（沙漠、热带草原、恶地、下界、末地、会下雪的地方都不积水）。
 * 只画东西，不碰移动。
 */
@ModuleInfo(name = "NeonPuddles", category = Categor.Visual)
public final class NeonPuddles extends Module {
   private final ListValue weather = new ListValue("Weather", new String[]{"Always", "Rain Only"}, "Always", this);
   private final SliderValue distance = new SliderValue("Distance", 96.0F, 16.0F, 160.0F, 4.0F, this);
   private final SliderValue coverage = new SliderValue("Coverage", 0.5F, 0.1F, 0.95F, 0.05F, this);
   private final SliderValue flow = new SliderValue("Flow Speed", 1.0F, 0.0F, 3.0F, 0.1F, this);
   private final BoolValue reflections = new BoolValue("Reflections", true, this);
   private final SliderValue mirror = new SliderValue("Mirror", 0.6F, 0.0F, 1.0F, 0.05F, this);
   private final BoolValue waterSurfaces = new BoolValue("Water Surfaces", true, this);
   private final BoolValue ripples = new BoolValue("Rain Ripples", true, this);
   private final BoolValue wetGround = new BoolValue("Wet Ground", true, this);
   private final BoolValue splash = new BoolValue("Footstep Splash", true, this);

   private static final double PERIOD = 4096.0;

  // ---------- 近处模拟 ----------
   private static final int MAX_R = 32;
   private static final int SIZE = MAX_R * 2 + 1;
  /** 模拟格子：每格方块 CELLS×CELLS 个。 */
   private static final int CELLS = 4;
   private static final int GRID = SIZE * CELLS;
  /** 固定步长（秒）；Flow Speed 缩放每帧推进的模拟时间。 */
   private static final float STEP = 1.0F / 120.0F;
   private static final int MAX_STEPS = 6;
  /** 扫描结果（NaN = 没有面）。 */
   private final double[] target = new double[SIZE * SIZE];
   private int originX, originZ;
   private boolean valid;
   private int refresh;

   private static final RenderPipeline SHIFT = PostFx.pipeline("puddle_shift", GpuFormat.RGBA16_FLOAT, "InSampler", "TerrainSampler");
   private static final RenderPipeline SURGE = PostFx.pipeline("puddle_surge", GpuFormat.RGBA16_FLOAT, "WaterSampler", "SurgeSampler", "TerrainSampler");
   private static final RenderPipeline WATER = PostFx.pipeline("puddle_water", GpuFormat.RGBA16_FLOAT, "WaterSampler", "SurgeSampler", "TerrainSampler");
   private static final RenderPipeline DEFERRED = PostFx.pipeline("puddle_deferred", "SceneSampler", "SceneLinear", "DepthSampler", "WaterSampler", "HeightSampler");
  /** 水：x 深度（方块），yz 流速（格/秒），w 泡沫。管道：往 -x/+x/-z/+z 四个方向的流出量。 */
   private RenderTarget waterA, waterB, surgeA, surgeB, terrainTex, scene;
   private final ByteBuffer terrainBytes = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder());
   private boolean terrainDirty, simReset = true;
   private int simOriginX, simOriginZ;
   private long lastSim;
   private float simAccum;
   private final float[] simParams = new float[64];
   private final float[] passParams = new float[96];
   private final Matrix4f viewProj = new Matrix4f();
   private final Matrix4f invViewProj = new Matrix4f();

  // ---------- 远处高度图（分几 tick 逐行建，建完一次性上传） ----------
  /** 最大半径：Water Surfaces 开着时湖面镜面要看得远；只有水洼时按 Distance 取，CPU 开销跟着设置走。 */
   private static final int MAX_MAP_R = 160;
   private static final int MAX_MAP = MAX_MAP_R * 2 + 1;
  /** 每 tick 建多少行；第一次（还没有图）快一些，几个 tick 建完，不在一个 tick 里建完整张图卡一下。 */
   private static final int ROWS_PER_TICK = 48, FIRST_ROWS_PER_TICK = 96;
  /** 玩家附近这个半径内的列跟着近处扫描（每 0.5 秒或走动时）一起刷新，放/挖方块很快就反映到积水上。 */
   private static final int PATCH_R = 24;
   private final ByteBuffer mapBuild = ByteBuffer.allocateDirect(MAX_MAP * MAX_MAP * 4).order(ByteOrder.nativeOrder());
   private final ByteBuffer mapReadyBytes = ByteBuffer.allocateDirect(MAX_MAP * MAX_MAP * 4).order(ByteOrder.nativeOrder());
   private RenderTarget heightTex;
   private int buildRow = -1, buildX, buildZ, buildRefY, buildSize, buildWater;
   private int mapX, mapZ, mapRefY, mapSize, mapWater;
   private boolean mapReady, mapDirty;
   private int mapRefresh;

  /** 地面湿润程度（Rain Only：下雨时慢慢积起来，停雨后慢慢干）。 */
   private float wetness;
   private long lastFrame;
  /** 动画时间的起点；着色器里的时间是 float，按 TIME_WRAP 取模（约 5.5 小时归零一次，精度约 2 毫秒）。 */
   private long epoch = System.currentTimeMillis();
   private static final long TIME_WRAP = 20_000_000L;

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.reset();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.reset();
   }

   private void reset() {
      this.valid = false;
      this.simReset = true;
      this.lastSim = 0;
      this.simAccum = 0;
      this.mapReady = false;
      this.buildRow = -1;
      this.lastFrame = 0;
      this.epoch = System.currentTimeMillis();
   }

   private float time() {
      return ((System.currentTimeMillis() - this.epoch) % TIME_WRAP) / 1000.0F;
   }

   private boolean rainOnly() {
      return "Rain Only".equals(this.weather.getValue());
   }

  // ---------- 地面高度（模拟用） ----------

  /** 找这一列的地面：先找脚附近（屋里不会贴到天花板），找不到再往上下大范围找（站在高台/悬崖边、地面在很下面）。 */
   private double column(BlockPos.MutableBlockPos m, int x, int z, double feet) {
      double y = surface(m, x, z, feet + 2.5, 6);
      if (Double.isNaN(y)) y = surface(m, x, z, feet - 3.5, 28);
      if (Double.isNaN(y)) y = surface(m, x, z, feet + 10.0, 7);
      return y;
   }

   private double surface(BlockPos.MutableBlockPos m, int x, int z, double from, int depth) {
      double y = NeonPalette.groundY(mc.level, x + 0.5, from, z + 0.5, depth);
      if (Double.isNaN(y)) return y;
  // 顶上被方块压着（墙里）或泡在水里的不积水
      int top = (int) Math.floor(y + 1.0E-3);
      m.set(x, top, z);
      if (!mc.level.getFluidState(m).isEmpty() || y - Math.floor(y) < 1.0E-3 && !mc.level.getBlockState(m).getCollisionShape(mc.level, m).isEmpty()) {
         return Double.NaN;
      }
      return y;
   }

   private void scan() {
      int bx = (int) Math.floor(mc.player.getX()), bz = (int) Math.floor(mc.player.getZ());
      double feet = mc.player.getY();
      BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
      for (int dz = -MAX_R; dz <= MAX_R; dz++) {
         for (int dx = -MAX_R; dx <= MAX_R; dx++) {
            this.target[(dz + MAX_R) * SIZE + dx + MAX_R] = column(m, bx + dx, bz + dz, feet);
         }
      }
      this.originX = bx;
      this.originZ = bz;
      this.valid = true;
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) {
         this.valid = false;
         return;
      }
      int bx = (int) Math.floor(mc.player.getX()), bz = (int) Math.floor(mc.player.getZ());
      boolean moved = Math.abs(bx - this.originX) > 1 || Math.abs(bz - this.originZ) > 1;
      if (!this.valid || moved || ++this.refresh >= 10) {
         this.refresh = 0;
         this.scan();
         this.writeTerrain();
         this.patchMap(bx, bz);
      }
      this.buildMapStep(bx, bz);
   }

  /**
  * 地形纹理（RGBA8：26.2 的 OpenGL 后端 writeToTexture 固定按 GL_UNSIGNED_BYTE 上传，浮点纹理传不上去）：
  * rg = 方块顶面高度（相对脚下整数高度，16 位定点，1/256 格），b = 255 表示这一列有能积水的面。
  */
   private void writeTerrain() {
      double refY = Math.floor(mc.player.getY());
      ByteBuffer b = this.terrainBytes;
      b.clear();
      for (int i = 0; i < SIZE * SIZE; i++) {
         double y = this.target[i];
         boolean ok = !Double.isNaN(y);
         int q = ok ? fixed(y - refY) : 0;
         b.put((byte) (q >> 8)).put((byte) q).put((byte) (ok ? 255 : 0)).put((byte) 255);
      }
      b.flip();
      this.terrainDirty = true;
   }

  /** 16 位定点（+128 格，1/256 格）。 */
   private static int fixed(double v) {
      return (int) Math.round((Math.max(-127.0, Math.min(127.0, v)) + 128.0) * 256.0);
   }

  /** 高度图半径：湖面镜面要看到 160 格；只画水洼时只建到 Distance 再多一点。 */
   private int wantedMapRadius() {
      if (this.waterSurfaces.get() && this.reflections.get()) return MAX_MAP_R;
      return Math.min(MAX_MAP_R, (int) Math.ceil(this.distance.getValue()) + 8);
   }

  /** 生物群系缓存（按 4×4×4 的生物群系格子），同一格只查一次。 */
   private int biomeKeyX = Integer.MIN_VALUE, biomeKeyY, biomeKeyZ;
   private boolean biomeRain;

  /** 这一列会不会下雨（会下雪的、干旱的生物群系、下界、末地都不会）。 */
   private boolean rainsAt(BlockPos.MutableBlockPos m, int x, int y, int z) {
      int qx = x >> 2, qy = y >> 2, qz = z >> 2;
      if (qx != this.biomeKeyX || qy != this.biomeKeyY || qz != this.biomeKeyZ) {
         this.biomeKeyX = qx;
         this.biomeKeyY = qy;
         this.biomeKeyZ = qz;
         m.set(x, y, z);
         this.biomeRain = mc.level.getNoiseBiome(qx, qy, qz).value().getPrecipitationAt(m, mc.level.getSeaLevel()) == Biome.Precipitation.RAIN;
      }
      return this.biomeRain;
   }

  /**
  * 一列的高度图数据（打包成 RGBA）：rg = 露天顶面（MOTION_BLOCKING）相对 refY 的高度（水面列是真实水面高度：
  * 水源约 0.89，流动的水每格低 1/8，所以斜着流下去的水也连续），
  * b = 255 能积水 / 100 开阔水面（湖、河、池塘、流水，给镜面）/ 0 都不是（顶上是树叶、不下雨的生物群系、没加载）。
  */
   private int mapColumn(BlockPos.MutableBlockPos m, int wx, int wz, int refY, int minY) {
      int top = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz);
      boolean ok = top > minY, water = false;
      double surf = top;
      if (ok) {
         m.set(wx, top - 1, wz);
         BlockState st = mc.level.getBlockState(m);
         water = st.getFluidState().is(net.minecraft.tags.FluidTags.WATER);
         if (water) surf = top - 1 + st.getFluidState().getHeight(mc.level, m);
         ok = st.getFluidState().isEmpty() && !st.is(BlockTags.LEAVES) && this.rainsAt(m, wx, top, wz);
      }
      int q = fixed(water ? surf - refY : ok ? top - refY : -127.0);
      return (q >> 8 & 0xFF) << 24 | (q & 0xFF) << 16 | (ok ? 255 : water ? 100 : 0) << 8 | 0xFF;
   }

  /**
  * 远处高度图：每列露天顶面的高度 + 能不能积水，分多个 tick 逐行建（第一次也是），建完一次性换上。
  * 玩家走远、要的半径变了（Distance / Water Surfaces）、或每 3 秒重建一次；玩家附近的列另外由 patchMap 及时刷新。
  */
   private void buildMapStep(int px, int pz) {
      int radius = this.wantedMapRadius();
      if (this.buildRow < 0) {
         int r = (this.mapSize - 1) / 2;
         boolean far = Math.abs(px - this.mapX - r) > 16 || Math.abs(pz - this.mapZ - r) > 16;
         if (this.mapReady && !far && this.mapSize == radius * 2 + 1 && ++this.mapRefresh < 60) return;
         this.mapRefresh = 0;
         this.buildSize = radius * 2 + 1;
         this.buildX = px - radius;
         this.buildZ = pz - radius;
         this.buildRefY = (int) Math.floor(mc.player.getY());
         this.buildRow = 0;
         this.buildWater = 0;
         this.mapBuild.clear();
      }
      int size = this.buildSize;
      int minY = mc.level.getMinY();
      BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
      ByteBuffer b = this.mapBuild;
      int end = Math.min(size, this.buildRow + (this.mapReady ? ROWS_PER_TICK : FIRST_ROWS_PER_TICK));
      this.biomeKeyX = Integer.MIN_VALUE;
      for (int z = this.buildRow; z < end; z++) {
         for (int x = 0; x < size; x++) {
            int v = this.mapColumn(m, this.buildX + x, this.buildZ + z, this.buildRefY, minY);
            if ((v >> 8 & 0xFF) == 100) this.buildWater++;
            b.put((byte) (v >>> 24)).put((byte) (v >> 16)).put((byte) (v >> 8)).put((byte) v);
         }
      }
      this.buildRow = end;
      if (end >= size) {
         b.flip();
         this.mapReadyBytes.clear();
         this.mapReadyBytes.put(b);
         this.mapReadyBytes.flip();
         this.mapX = this.buildX;
         this.mapZ = this.buildZ;
         this.mapRefY = this.buildRefY;
         this.mapSize = size;
         this.mapWater = this.buildWater;
         this.mapReady = true;
         this.mapDirty = true;
         this.buildRow = -1;
      }
   }

  /** 玩家附近的列马上按当前方块刷新到已建好的高度图里（不用等 3 秒一次的重建）。 */
   private void patchMap(int px, int pz) {
      if (!this.mapReady) return;
      int minY = mc.level.getMinY();
      BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
      ByteBuffer b = this.mapReadyBytes;
      this.biomeKeyX = Integer.MIN_VALUE;
      for (int z = pz - PATCH_R; z <= pz + PATCH_R; z++) {
         int mz = z - this.mapZ;
         if (mz < 0 || mz >= this.mapSize) continue;
         for (int x = px - PATCH_R; x <= px + PATCH_R; x++) {
            int mx = x - this.mapX;
            if (mx < 0 || mx >= this.mapSize) continue;
            int i = (mz * this.mapSize + mx) * 4;
            int v = this.mapColumn(m, x, z, this.mapRefY, minY);
            int oldB = b.get(i + 2) & 0xFF, newB = v >> 8 & 0xFF;
            if (oldB == 100 && newB != 100) this.mapWater--;
            else if (oldB != 100 && newB == 100) this.mapWater++;
            b.put(i, (byte) (v >>> 24)).put(i + 1, (byte) (v >> 16)).put(i + 2, (byte) newB).put(i + 3, (byte) v);
         }
      }
      this.mapDirty = true;
   }

  /** Coverage 0.1 → 零星几小滩，0.95 → 成片积水（0.5 时约一成多的露天地面，一两格大小的小水洼）。 */
   private static float threshold(float cov) {
      return 0.72F - cov * 0.24F;
   }

   private static int wrap(int v) {
      return Math.floorMod(v, (int) PERIOD);
   }

   private void ensureSimTargets() {
      this.terrainTex = PostFx.ensure(this.terrainTex, "puddles terrain", SIZE, SIZE, GpuFormat.RGBA8_UNORM);
      this.waterA = PostFx.ensure(this.waterA, "puddles water a", GRID, GRID, GpuFormat.RGBA16_FLOAT);
      this.waterB = PostFx.ensure(this.waterB, "puddles water b", GRID, GRID, GpuFormat.RGBA16_FLOAT);
      this.surgeA = PostFx.ensure(this.surgeA, "puddles surge a", GRID, GRID, GpuFormat.RGBA16_FLOAT);
      this.surgeB = PostFx.ensure(this.surgeB, "puddles surge b", GRID, GRID, GpuFormat.RGBA16_FLOAT);
   }

  /**
  * 每帧把模拟推进 dt×Flow Speed（固定步长 1/120 秒，一帧最多 6 步）。
  * 参数布局要和 puddle_common.glsl 的 #define 一致。
  */
   private void simulate(float partial, float rain) {
      this.ensureSimTargets();
      if (this.terrainDirty) {
         this.terrainBytes.rewind();
         RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.terrainTex.getColorTexture(), this.terrainBytes, 0, 0, 0, 0, SIZE, SIZE);
         this.terrainDirty = false;
      }
      int gx = this.originX - MAX_R, gz = this.originZ - MAX_R;
      float[] p = this.simParams;
      java.util.Arrays.fill(p, 0.0F);
      p[0] = GRID;
      p[1] = CELLS;
      p[2] = STEP;
      p[3] = this.time();
  // 噪声坐标按 4096 取模（和延迟通道一致；格子原点本身是整数，取模不影响模拟）
      p[4] = wrap(gx);
      p[5] = wrap(gz);
      float cov = this.coverage.getValue();
      p[8] = 60.0F;                          // gravity (pipe acceleration)
      p[9] = 0.992F;                         // surge damping per step
  // 每格有个"稳定水深"（和远处程序化水洼同一个噪声场、同一个阈值、乘湿润度）：
  // 低于它就慢慢补回去（脚踩开的水会回来、开始下雨时水洼慢慢出现），高于它的多余部分不下雨时排掉
      p[10] = 0.004F;                        // Evaporation: films (blocks / s); excess water drains at twice this
      p[11] = 0.0F;                          // SpringRate: springs off (rain puddles)
      p[12] = threshold(cov) + (1.0F - this.wetness) * 0.25F; // PuddleThreshold (same as the deferred pass)
      p[13] = this.wetness;                  // Wetness
      p[14] = this.splash.get() ? 1.0F : 0.0F; // Splash
      p[15] = 0.0F;                          // SpringChance
      int count = 0;
      if (this.splash.get()) {
         for (Player pl : mc.level.players()) {
            if (count >= 8) break;
            if (pl.isRemoved() || pl.isInvisible() || !pl.onGround() || pl.distanceToSqr(mc.player) > MAX_R * MAX_R) continue;
            Vec3 pos = pl.getPosition(partial);
            int o = 16 + count * 4;
            p[o] = (float) ((pos.x - gx) * CELLS);
            p[o + 1] = (float) ((pos.z - gz) * CELLS);
            p[o + 2] = (float) ((pl.getX() - pl.xo) * 20.0 * CELLS);
            p[o + 3] = (float) ((pl.getZ() - pl.zo) * 20.0 * CELLS);
            count++;
         }
      }
      p[48] = count;                         // PlayerCount
  // 下雨往模拟里加水（水自己流进低洼处）；比薄膜蒸发慢，所以干地面不会被雨铺成一层，水只在水洼和坑里涨
      p[49] = 0.0025F * rain * (0.5F + cov); // RainRate
      p[50] = 0.03F;                         // Refill: a pushed-away puddle is back in 2-3 seconds
      p[51] = rain;                          // Rain
      p[53] = 0.02F + 0.04F * rain;          // RainHeadroom

  // 原点移动 / 首帧：平移状态，进入网格的新格子按噪声铺上初始水洼
      int sx, sz;
      if (this.simReset) {
         sx = sz = GRID * 4;
      } else {
         sx = (gx - this.simOriginX) * CELLS;
         sz = (gz - this.simOriginZ) * CELLS;
      }
      this.simOriginX = gx;
      this.simOriginZ = gz;
      if (sx != 0 || sz != 0) {
         p[6] = sx;
         p[7] = sz;
         p[52] = 1.0F;                       // ShiftIsWater
         PostFx.run(SHIFT, this.waterB, p, false, "InSampler", this.waterA.getColorTextureView(), "TerrainSampler", this.terrainTex.getColorTextureView());
         p[52] = 0.0F;
         PostFx.run(SHIFT, this.surgeB, p, false, "InSampler", this.surgeA.getColorTextureView(), "TerrainSampler", this.terrainTex.getColorTextureView());
         this.swapWater();
         this.swapSurge();
         p[6] = p[7] = 0.0F;
      }
      this.simReset = false;

      long now = System.currentTimeMillis();
      float dt = this.lastSim == 0 ? STEP : Math.min(0.1F, (now - this.lastSim) / 1000.0F);
      this.lastSim = now;
      this.simAccum = Math.min(this.simAccum + dt * this.flow.getValue(), STEP * MAX_STEPS);
      while (this.simAccum >= STEP) {
         this.simAccum -= STEP;
         PostFx.run(SURGE, this.surgeB, p, false, "WaterSampler", this.waterA.getColorTextureView(),
            "SurgeSampler", this.surgeA.getColorTextureView(), "TerrainSampler", this.terrainTex.getColorTextureView());
         this.swapSurge();
         PostFx.run(WATER, this.waterB, p, false, "WaterSampler", this.waterA.getColorTextureView(),
            "SurgeSampler", this.surgeA.getColorTextureView(), "TerrainSampler", this.terrainTex.getColorTextureView());
         this.swapWater();
      }
   }

   private void swapWater() {
      RenderTarget t = this.waterA;
      this.waterA = this.waterB;
      this.waterB = t;
   }

   private void swapSurge() {
      RenderTarget t = this.surgeA;
      this.surgeA = this.surgeB;
      this.surgeB = t;
   }

  /** Hook: level drawn, depth intact, hand not drawn yet (before DreamMist / Dreamcore fog). */
   public void puddlePass(Matrix4f projection, Matrix4fc viewRotation) {
      if (!this.isEnabled() || !this.valid || !this.mapReady || mc.level == null || mc.player == null) return;
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!main.useDepth || main.getDepthTextureView() == null) return;
      int w = main.width, h = main.height;
      if (w <= 2 || h <= 2) return;
      float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      float rain = mc.level.getRainLevel(partial);

      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0 ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;
      if (!this.rainOnly()) {
         this.wetness = 1.0F;
      } else if (rain > this.wetness) {
         this.wetness = Math.min(rain, this.wetness + dt / 30.0F);  // 积水约 30 秒
      } else {
         this.wetness = Math.max(rain, this.wetness - dt / 150.0F); // 晾干约 2.5 分钟
      }
      boolean surfaces = this.waterSurfaces.get() && this.reflections.get() && !mc.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER);
      boolean dry = this.wetness <= 0.001F;
  // 地面全干（Rain Only 没下雨）时只剩湖面镜面要画；附近没有开阔水面就整个跳过
      if (dry && (!surfaces || this.mapWater <= 0)) return;

      if (dry) {
  // 不推进模拟；开始下雨时整格按稳定水深重新铺
         this.ensureSimTargets();
         this.simReset = true;
         this.lastSim = 0;
         this.simAccum = 0;
      } else {
         this.simulate(partial, rain);
      }
      int size = this.mapSize;
      this.heightTex = PostFx.ensure(this.heightTex, "puddles heightmap", size, size, GpuFormat.RGBA8_UNORM);
      if (this.mapDirty) {
         this.mapReadyBytes.rewind();
         RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.heightTex.getColorTexture(), this.mapReadyBytes, 0, 0, 0, 0, size, size);
         this.mapDirty = false;
      }
      this.scene = PostFx.ensure(this.scene, "puddles scene", w, h);

      Camera camera = mc.gameRenderer.mainCamera();
      Vec3 cam = camera.position();
      int gx = this.originX - MAX_R, gz = this.originZ - MAX_R;
      Matrix4f viewProj = this.viewProj.set(projection).mul(viewRotation);
      float[] p = this.passParams;
      java.util.Arrays.fill(p, 0.0F);
      this.invViewProj.set(viewProj).invert().get(p, 0);
      viewProj.get(p, 16);
      p[32] = (float) (cam.x - gx);
      p[34] = (float) (cam.z - gz);
      p[35] = GRID;
      p[36] = (float) (this.mapRefY - cam.y);
      p[37] = (float) (this.mapX - cam.x);
      p[38] = (float) (this.mapZ - cam.z);
      p[39] = size;
      p[40] = wrap(gx);
      p[41] = wrap(gz);
      p[42] = CELLS;
      p[43] = MAX_R;
      p[44] = threshold(this.coverage.getValue());
      p[45] = this.wetness;
      p[46] = rain;
      p[47] = this.time();
      int sky = camera.attributeProbe().getValue(EnvironmentAttributes.SKY_COLOR, partial);
      int fog = camera.attributeProbe().getValue(EnvironmentAttributes.FOG_COLOR, partial);
      rgb(p, 48, sky);
      boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
      p[51] = zeroToOne ? 1.0F : 0.0F;
      rgb(p, 52, fog);
      p[55] = 0.0F; // this pass renders into the main target: texCoord already matches the NDC y (no Vulkan flip)
      float sunA = camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partial) * (float) (Math.PI / 180.0);
  // SkyRenderer: Y(-90°) * X(sunAngle) applied to +Y
      float sx = -(float) Math.sin(sunA), sy = (float) Math.cos(sunA);
      p[56] = sx;
      p[57] = sy;
      p[58] = 0.0F;
      p[59] = Math.max(0.0F, Math.min(1.0F, sy * 3.0F)) * (1.0F - rain * 0.85F);
      p[60] = this.distance.getValue();
      p[61] = this.reflections.get() ? 1.0F : 0.0F;
      p[62] = this.ripples.get() ? 1.0F : 0.0F;
      p[63] = this.wetGround.get() ? 1.0F : 0.0F;
      float fogEnd = camera.attributeProbe().getValue(EnvironmentAttributes.FOG_END_DISTANCE, partial);
      float fogStart = camera.attributeProbe().getValue(EnvironmentAttributes.FOG_START_DISTANCE, partial);
      float view = mc.options.getEffectiveRenderDistance() * 16.0F;
      p[64] = Math.min(fogStart, view * 0.9F);
      p[65] = Math.min(fogEnd, view);
      p[66] = Integer.getInteger("edmoonlight.puddleDebug", 0);
      p[67] = surfaces ? 1.0F : 0.0F;
      p[68] = this.mirror.getValue();

      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, w, h);
      PostFx.run(DEFERRED, main.getColorTextureView(), p, false,
         "SceneSampler", this.scene.getColorTextureView(), "SceneLinear", new PostFx.Linear(this.scene.getColorTextureView()),
         "DepthSampler", main.getDepthTextureView(),
         "WaterSampler", this.waterA.getColorTextureView(), "HeightSampler", this.heightTex.getColorTextureView());
   }

   private static void rgb(float[] p, int at, int c) {
      p[at] = (c >> 16 & 0xFF) / 255.0F;
      p[at + 1] = (c >> 8 & 0xFF) / 255.0F;
      p[at + 2] = (c & 0xFF) / 255.0F;
   }
}
