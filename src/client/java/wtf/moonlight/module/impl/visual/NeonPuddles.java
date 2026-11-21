package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.neon.NeonPalette;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.ImmediateDraw;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 地面光污染（全局）：周围所有方块顶面上铺满一滩一滩会流动、会变形的发光液体。
 * 形状 = 随时间漂移的二维噪声取阈值；滩边一圈亮边，滩里有焦散闪光，随机冒泡，走过去荡开水花。
 * 只画东西，不碰移动。
 */
@ModuleInfo(name = "NeonPuddles", category = Categor.Visual)
public final class NeonPuddles extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Rainbow", this);
   private final SliderValue radius = new SliderValue("Radius", 18.0F, 6.0F, 32.0F, 1.0F, this);
   private final SliderValue coverage = new SliderValue("Coverage", 0.5F, 0.1F, 0.95F, 0.05F, this);
   private final SliderValue flow = new SliderValue("Flow Speed", 1.0F, 0.0F, 3.0F, 0.1F, this);
   private final SliderValue brightness = new SliderValue("Brightness", 0.85F, 0.2F, 1.0F, 0.05F, this);
   private final BoolValue caustics = new BoolValue("Caustics", true, this);
   private final BoolValue haze = new BoolValue("Haze", true, this);
   private final BoolValue bubbles = new BoolValue("Bubbles", true, this);
   private final BoolValue splash = new BoolValue("Footstep Splash", true, this);

   private static final int MAX_R = 32;
   private static final int SIZE = MAX_R * 2 + 1;
   /** 扫描结果（NaN = 没有面）。 */
   private double[] target = new double[SIZE * SIZE];
   /** 当前画的高度和淡入程度：地面变了/没了不再“啪”地消失，而是淡出再淡入。 */
   private double[] shownY = new double[SIZE * SIZE];
   private float[] presence = new float[SIZE * SIZE];
   private double[] swapD = new double[SIZE * SIZE];
   private float[] swapF = new float[SIZE * SIZE];
   private long lastSmooth;
   private int originX, originZ, scannedR;
   private boolean valid;
   private int refresh;


   private static final int MAX_BUBBLES = 260;
   private final List<Bubble> bubbleList = new ArrayList<>();
   private final Map<Integer, double[]> lastSplash = new HashMap<>();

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
      this.bubbleList.clear();
      this.lastSplash.clear();
   }

   // ---------- 噪声 ----------

   private static float hash(int x, int z) {
      int h = x * 374761393 + z * 668265263;
      h = (h ^ (h >>> 13)) * 1274126177;
      h ^= h >>> 16;
      return (h & 0xFFFFFF) / 16777215.0F;
   }

   private static float vnoise(double x, double z) {
      int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
      float fx = (float) (x - x0), fz = (float) (z - z0);
      float ux = fx * fx * (3 - 2 * fx), uz = fz * fz * (3 - 2 * fz);
      float a = hash(x0, z0), b = hash(x0 + 1, z0), c = hash(x0, z0 + 1), d = hash(x0 + 1, z0 + 1);
      return a + (b - a) * ux + (c - a) * uz + (a - b - c + d) * ux * uz;
   }

   private double time() {
      return (System.currentTimeMillis() % 10000000L) / 1000.0 * this.flow.getValue();
   }

   /** 液体覆盖场 0..1（两层反向漂移的噪声叠加 → 滩的形状会慢慢蠕动）。 */
   private static float field(double x, double z, double t) {
      float n1 = vnoise(x * 0.16 + t * 0.07, z * 0.16 - t * 0.05);
      float n2 = vnoise(x * 0.41 - t * 0.12 + 31.7, z * 0.41 + t * 0.09 - 17.3);
      return n1 * 0.68F + n2 * 0.32F;
   }

   private float threshold() {
      // Coverage 0.1 → 只有零星小滩，0.95 → 几乎整片地都泡在里面
      return 0.70F - this.coverage.getValue() * 0.42F;
   }

   private static float smooth(float e0, float e1, float x) {
      float t = Math.max(0.0F, Math.min(1.0F, (x - e0) / (e1 - e0)));
      return t * t * (3 - 2 * t);
   }

   // ---------- 地面高度 ----------

   /** 当前画的高度（淡出中的列仍返回旧高度）；presence 为 0 时返回 NaN。 */
   private double h(int dx, int dz) {
      if (dx < -MAX_R || dx > MAX_R || dz < -MAX_R || dz > MAX_R) return Double.NaN;
      int i = (dz + MAX_R) * SIZE + dx + MAX_R;
      return this.presence[i] <= 0.0F ? Double.NaN : this.shownY[i];
   }

   private float presenceAt(int dx, int dz) {
      if (dx < -MAX_R || dx > MAX_R || dz < -MAX_R || dz > MAX_R) return 0.0F;
      return this.presence[(dz + MAX_R) * SIZE + dx + MAX_R];
   }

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
      // 顶上被方块压着（墙里）或泡在水里的不铺
      int top = (int) Math.floor(y + 1.0E-3);
      m.set(x, top, z);
      if (!mc.level.getFluidState(m).isEmpty() || y - Math.floor(y) < 1.0E-3 && !mc.level.getBlockState(m).getCollisionShape(mc.level, m).isEmpty()) {
         return Double.NaN;
      }
      return y;
   }

   private void scan() {
      int r = this.radius.getValue().intValue();
      int bx = (int) Math.floor(mc.player.getX()), bz = (int) Math.floor(mc.player.getZ());
      double feet = mc.player.getY();
      // 原点移动：把已有的淡入状态挪到新坐标，避免整片重来
      if (this.valid && (bx != this.originX || bz != this.originZ)) {
         int sx = bx - this.originX, sz = bz - this.originZ;
         for (int dz = -MAX_R; dz <= MAX_R; dz++) {
            for (int dx = -MAX_R; dx <= MAX_R; dx++) {
               int i = (dz + MAX_R) * SIZE + dx + MAX_R;
               int ox = dx + sx, oz = dz + sz;
               if (ox < -MAX_R || ox > MAX_R || oz < -MAX_R || oz > MAX_R) {
                  this.swapF[i] = 0.0F;
                  this.swapD[i] = Double.NaN;
               } else {
                  int o = (oz + MAX_R) * SIZE + ox + MAX_R;
                  this.swapF[i] = this.presence[o];
                  this.swapD[i] = this.shownY[o];
               }
            }
         }
         float[] f = this.presence; this.presence = this.swapF; this.swapF = f;
         double[] d = this.shownY; this.shownY = this.swapD; this.swapD = d;
      } else if (!this.valid) {
         java.util.Arrays.fill(this.presence, 0.0F);
         java.util.Arrays.fill(this.shownY, Double.NaN);
      }
      BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
      for (int dz = -MAX_R; dz <= MAX_R; dz++) {
         for (int dx = -MAX_R; dx <= MAX_R; dx++) {
            int i = (dz + MAX_R) * SIZE + dx + MAX_R;
            // 比半径多扫 2 格，边上的列在进入视野前就已经有高度
            this.target[i] = dx * dx + dz * dz > (r + 2) * (r + 2) ? Double.NaN : column(m, bx + dx, bz + dz, feet);
         }
      }
      this.originX = bx;
      this.originZ = bz;
      this.scannedR = r;
      this.valid = true;
   }

   /** 每帧：presence 朝目标缓动；高度变化小就平滑滑过去，变化大（换了一层地面）先淡出再在新高度淡入。 */
   private void smoothColumns() {
      long now = System.currentTimeMillis();
      float dt = this.lastSmooth == 0 ? 0.05F : Math.min(0.1F, (now - this.lastSmooth) / 1000.0F);
      this.lastSmooth = now;
      float fadeIn = dt * 2.2F, fadeOut = dt * 3.0F;
      float k = 1.0F - (float) Math.exp(-dt * 10.0);
      for (int i = 0; i < this.target.length; i++) {
         double tg = this.target[i];
         float p = this.presence[i];
         if (Double.isNaN(tg)) {
            this.presence[i] = Math.max(0.0F, p - fadeOut);
            continue;
         }
         double cur = this.shownY[i];
         if (Double.isNaN(cur) || p <= 0.0F) {
            this.shownY[i] = tg;
            this.presence[i] = Math.min(1.0F, p + fadeIn);
         } else if (Math.abs(cur - tg) > 0.6) {
            p -= fadeOut;
            if (p <= 0.0F) {
               this.shownY[i] = tg;
               p = 0.0F;
            }
            this.presence[i] = p;
         } else {
            this.shownY[i] = cur + (tg - cur) * k;
            this.presence[i] = Math.min(1.0F, p + fadeIn);
         }
      }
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
      if (!this.valid || moved || this.scannedR != this.radius.getValue().intValue() || ++this.refresh >= 10) {
         this.refresh = 0;
         this.scan();
      }

      long now = System.currentTimeMillis();
      this.bubbleList.removeIf(b -> now - b.time > b.life);
      double t = this.time();
      float th = this.threshold();
      ThreadLocalRandom rnd = ThreadLocalRandom.current();

      // 滩里随机冒泡
      if (this.bubbles.get()) {
         int r = this.scannedR;
         for (int i = 0; i < 10 && this.bubbleList.size() < MAX_BUBBLES; i++) {
            int dx = rnd.nextInt(-r, r + 1), dz = rnd.nextInt(-r, r + 1);
            double y = h(dx, dz);
            if (Double.isNaN(y)) continue;
            double x = this.originX + dx + rnd.nextDouble(), z = this.originZ + dz + rnd.nextDouble();
            if (field(x, z, t) < th + 0.06F) continue;
            this.bubbleList.add(new Bubble(x, y, z, now, 650 + rnd.nextInt(600), 0.18 + rnd.nextDouble() * 0.3, rnd.nextFloat(), false));
         }
      }

      // 走过液体：水花
      if (this.splash.get()) {
         java.util.Set<Integer> alive = new java.util.HashSet<>();
         for (Player p : mc.level.players()) {
            if (p.isRemoved() || p.isInvisible() || p.distanceToSqr(mc.player) > this.scannedR * this.scannedR) continue;
            alive.add(p.getId());
            double[] last = this.lastSplash.computeIfAbsent(p.getId(), k -> new double[]{p.getX(), p.getZ()});
            double dx = p.getX() - last[0], dz = p.getZ() - last[1];
            if (dx * dx + dz * dz < 0.7 * 0.7 && p.onGround()) continue;
            last[0] = p.getX();
            last[1] = p.getZ();
            if (!p.onGround() || field(p.getX(), p.getZ(), t) < th) continue;
            double gy = NeonPalette.groundY(mc.level, p.getX(), p.getY(), p.getZ(), 2);
            if (Double.isNaN(gy)) continue;
            this.bubbleList.add(new Bubble(p.getX(), gy, p.getZ(), now, 900, 1.1, rnd.nextFloat(), true));
            if (this.bubbleList.size() > MAX_BUBBLES) this.bubbleList.remove(0);
         }
         this.lastSplash.keySet().retainAll(alive);
      }
   }

   // 液面：每个方块顶面一个四边形，液体形状/亮边/焦散/配色在片元着色器里逐像素算（neon_puddle.fsh）。
   // 原来 CPU 每个方块铺 sub×sub 小格、每个格点算噪声，High+32 半径每帧约 33 万顶点。
   private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
      .withLocation(Client.id("pipeline/neon_puddle"))
      .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
      .withBindGroupLayout(BindGroupLayout.builder().withUniform("PuddleParams", UniformType.UNIFORM_BUFFER).build())
      .withVertexShader(Client.id("core/neon_puddle"))
      .withFragmentShader(Client.id("core/neon_puddle"))
      .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
      .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
      .withCull(false)
      .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
      .withPrimitiveTopology(PrimitiveTopology.QUADS)
      .build());
   private static final int PARAM_FLOATS = 16 + 64 * 4;
   private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 16);
   private final float[] params = new float[PARAM_FLOATS];
   /** 每个方块角的液面透明度（只用来决定哪些方块要画薄雾，和原来按四角判断一致）。 */
   private float[] cornerA = new float[0];

   /** 和着色器相同的逐点透明度（不含 presence）。 */
   private static float alphaAt(double x, double z, double t, float th, boolean caus, double mx, double mz, double r, double fadeStart, float bright) {
      double ddx = x - mx, ddz = z - mz;
      double d = Math.sqrt(ddx * ddx + ddz * ddz);
      if (d > r) return 0.0F;
      float f = field(x, z, t);
      float body = smooth(th - 0.03F, th + 0.07F, f);
      if (body <= 0.0F) return 0.0F;
      float rim = (float) Math.exp(-(f - th - 0.02F) * (f - th - 0.02F) / 0.0012F);
      float a = body * 0.42F + rim * 0.5F;
      if (caus) {
         float c = vnoise(x * 1.15 + t * 0.55, z * 1.15 - t * 0.4);
         a += smooth(0.72F, 0.9F, c) * body * 0.35F;
      }
      if (d < 2.5) a += (float) (1.0 - d / 2.5) * 0.25F * body;
      float distFade = d > fadeStart ? (float) Math.max(0.0, 1.0 - (d - fadeStart) / (r - fadeStart)) : 1.0F;
      return Math.min(1.0F, a) * distFade * bright;
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled() || !this.valid || mc.player == null) return;
      this.smoothColumns();
      int r = this.scannedR;
      double t = this.time();
      float th = this.threshold();
      float bright = this.brightness.getValue();
      boolean caus = this.caustics.get();
      boolean hz = this.haze.get();
      String pal = this.palette.getValue();
      Vec3 me = mc.player.getPosition(event.partialTicks());
      Vec3 cam = Draw3D.cameraPos();
      int ox = this.originX - r, oz = this.originZ - r;
      double fadeStart = r * 0.65;

      // 方块角透明度（薄雾判定）
      int n = 2 * r + 2;
      if (hz) {
         if (this.cornerA.length < n * n) this.cornerA = new float[n * n];
         for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
               this.cornerA[j * n + i] = alphaAt(ox + i, oz + j, t, th, caus, me.x, me.z, r, fadeStart, bright);
            }
         }
      }

      BufferBuilder buf = new BufferBuilder(BYTES, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_COLOR);
      int quads = 0;
      for (int bz = 0; bz <= 2 * r; bz++) {
         for (int bx = 0; bx <= 2 * r; bx++) {
            double y = h(bx - r, bz - r);
            if (Double.isNaN(y)) continue;
            // 方块完全在半径外（离玩家最近的点也超出）就不画
            double cx = Math.max(ox + bx, Math.min(ox + bx + 1, me.x)) - me.x, cz = Math.max(oz + bz, Math.min(oz + bz + 1, me.z)) - me.z;
            if (cx * cx + cz * cz > r * r) continue;
            // 淡入淡出 × 高低差淡化（离脚太高/太低的地面慢慢变淡，不会一下子没了）
            float dy = (float) Math.abs(y - me.y);
            float pf = presenceAt(bx - r, bz - r) * (dy < 6.0F ? 1.0F : Math.max(0.0F, 1.0F - (dy - 6.0F) / 14.0F));
            if (pf <= 0.003F) continue;
            pf = pf * pf * (3 - 2 * pf);
            y += 0.012;
            int pr = Math.round(pf * 255.0F);
            float x0 = (float) (ox + bx - cam.x), x1 = x0 + 1.0F, z0 = (float) (oz + bz - cam.z), z1 = z0 + 1.0F;
            float yy = (float) (y - cam.y);
            buf.addVertex(x0, yy, z0).setColor(pr, 0, 0, 255);
            buf.addVertex(x0, yy, z1).setColor(pr, 0, 0, 255);
            buf.addVertex(x1, yy, z1).setColor(pr, 0, 0, 255);
            buf.addVertex(x1, yy, z0).setColor(pr, 0, 0, 255);
            quads++;
            // 液面上飘一层薄雾光（两层，越高越淡）
            if (hz) {
               int k = bz * n + bx;
               float corners = this.cornerA[k] + this.cornerA[k + 1] + this.cornerA[k + n] + this.cornerA[k + n + 1];
               if (corners * pf > 0.05F) {
                  for (int layer = 1; layer <= 2; layer++) {
                     float ly = yy + 0.09F * layer;
                     int g = layer * 127 + (layer - 1);
                     buf.addVertex(x0, ly, z0).setColor(pr, g, 0, 255);
                     buf.addVertex(x0, ly, z1).setColor(pr, g, 0, 255);
                     buf.addVertex(x1, ly, z1).setColor(pr, g, 0, 255);
                     buf.addVertex(x1, ly, z0).setColor(pr, g, 0, 255);
                  }
               }
            }
         }
      }
      MeshData mesh = buf.build();
      if (mesh != null && quads > 0) {
         // 先把别的模块已经攒的几何画掉，保持原来的绘制顺序
         Draw3D.flush();
         float[] p = this.params;
         p[0] = ox;
         p[1] = oz;
         p[2] = (float) t;
         p[3] = th;
         p[4] = (float) (me.x - ox);
         p[5] = (float) (me.z - oz);
         p[6] = r;
         p[7] = bright;
         p[8] = caus ? 1.0F : 0.0F;
         p[12] = (float) (cam.x - ox);
         p[13] = (float) (cam.z - oz);
         for (int i = 0; i < 64; i++) {
            int c = NeonPalette.color(pal, i / 64.0F, 0.08F, 1.0F);
            p[16 + i * 4] = (c >> 16 & 0xFF) / 255.0F;
            p[17 + i * 4] = (c >> 8 & 0xFF) / 255.0F;
            p[18 + i * 4] = (c & 0xFF) / 255.0F;
         }
         GpuBufferSlice ubo = PostFx.upload(p, PARAM_FLOATS);
         RenderTarget target = mc.gameRenderer.mainRenderTarget();
         GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
            .writeTransform(Draw3D.modelView(), new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
         ImmediateDraw.draw("EdMoonlight neon puddles", PIPELINE, mesh, target.getColorTextureView(),
            target.useDepth ? target.getDepthTextureView() : null, transforms, null, pass -> pass.setUniform("PuddleParams", ubo));
      } else if (mesh != null) {
         mesh.close();
      }

      boolean prevDepth = Draw3D.isDepthTest(), prevAdd = Draw3D.isAdditive();
      Draw3D.depthTest(true);
      Draw3D.additive(true);
      try {
         // 4) 气泡 / 水花
         long now = System.currentTimeMillis();
         for (Bubble b : this.bubbleList) {
            float p = (now - b.time) / (float) b.life;
            if (p < 0 || p >= 1) continue;
            float e = 1.0F - (1.0F - p) * (1.0F - p);
            float a = (1.0F - p) * bright * (b.wake ? 0.9F : 0.75F);
            int c = NeonPalette.mix(NeonPalette.color(pal, b.hue, 0.1F, 1.0F), 0xFFFFFFFF, 0.35F);
            double y = b.y + 0.02;
            ring(b.x, y, b.z, b.size * e, b.wake ? 2.4F : 1.6F, NeonPalette.withAlpha(c, a), 20);
            if (b.wake) ring(b.x, y, b.z, b.size * e * 0.6, 1.4F, NeonPalette.withAlpha(c, a * 0.6F), 18);
            if (p < 0.25F) {
               NeonPalette.groundBlob(b.x, y, b.z, b.size * 0.4, b.size * 0.4, 0, NeonPalette.withAlpha(c, (0.25F - p) * 3.0F * bright), 12);
            }
         }
      } finally {
         Draw3D.additive(prevAdd);
         Draw3D.depthTest(prevDepth);
      }
   }

   private static void ring(double cx, double y, double cz, double r, float w, int color, int seg) {
      if (r < 0.01) return;
      double px = cx + r, pz = cz;
      int glow = NeonPalette.withAlpha(color, (color >>> 24) / 255.0F * 0.25F);
      for (int i = 1; i <= seg; i++) {
         double a = Math.PI * 2 * i / seg;
         double x = cx + Math.cos(a) * r, z = cz + Math.sin(a) * r;
         Draw3D.line(px, y, pz, x, y, z, w * 3.0F, glow);
         Draw3D.line(px, y, pz, x, y, z, w, color);
         px = x;
         pz = z;
      }
   }

   private record Bubble(double x, double y, double z, long time, long life, double size, float hue, boolean wake) {
   }
}
