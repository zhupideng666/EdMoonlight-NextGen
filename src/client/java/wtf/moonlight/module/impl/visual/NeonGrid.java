package wtf.moonlight.module.impl.visual;

import wtf.moonlight.util.render.ColorUtil;
import com.cubk.EventTarget;
import net.minecraft.world.phys.Vec3;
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

/**
 * 地面光污染：脚下周围的方块顶面描出一张霓虹网格（贴着地形起伏），离自己越远越淡，
 * 一圈扫描波从脚下一直往外推，扫过的格子会亮一下。
 */
@ModuleInfo(name = "NeonGrid", category = Categor.Visual)
public final class NeonGrid extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Rainbow", this);
   private final SliderValue radius = new SliderValue("Radius", 6.0F, 3.0F, 12.0F, 1.0F, this);
   private final BoolValue scanWave = new BoolValue("Scan Wave", true, this);
   private final SliderValue waveSpeed = new SliderValue("Wave Speed", 1.0F, 0.2F, 3.0F, 0.1F, this, this.scanWave::get);
   private final BoolValue cellFill = new BoolValue("Cell Fill", true, this);
   private final SliderValue brightness = new SliderValue("Brightness", 0.7F, 0.2F, 1.0F, 0.05F, this);

   private static final int MAX_R = 12;
   private static final int SIZE = MAX_R * 2 + 1;
  /** 每格顶面高度，NaN = 没有可贴的面。以 (originX, originZ) 为中心。 */
   private final double[] heights = new double[SIZE * SIZE];
   private int originX, originZ;
   private boolean valid;
   private int refresh;

   @Override
   public void onEnable() {
      this.valid = false;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.valid = false;
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) {
         this.valid = false;
         return;
      }
      int bx = (int) Math.floor(mc.player.getX()), bz = (int) Math.floor(mc.player.getZ());
  // 每 4 tick 或跨格时重扫（最多 25×25 列 × 5 格深，很便宜）
      if (!this.valid || bx != this.originX || bz != this.originZ || ++this.refresh >= 4) {
         this.refresh = 0;
         this.originX = bx;
         this.originZ = bz;
         int r = this.radius.getValue().intValue();
         double feet = mc.player.getY();
         for (int dz = -MAX_R; dz <= MAX_R; dz++) {
            for (int dx = -MAX_R; dx <= MAX_R; dx++) {
               int i = (dz + MAX_R) * SIZE + dx + MAX_R;
               if (dx * dx + dz * dz > (r + 1) * (r + 1)) {
                  this.heights[i] = Double.NaN;
                  continue;
               }
               this.heights[i] = NeonPalette.groundY(mc.level, bx + dx + 0.5, feet + 1.5, bz + dz + 0.5, 5);
            }
         }
         this.valid = true;
      }
   }

   private double h(int dx, int dz) {
      if (dx < -MAX_R || dx > MAX_R || dz < -MAX_R || dz > MAX_R) return Double.NaN;
      return this.heights[(dz + MAX_R) * SIZE + dx + MAX_R];
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled()) return;
      if (!this.valid || mc.player == null) return;
      Vec3 me = mc.player.getPosition(event.partialTicks());
      double r = this.radius.getValue();
      float bright = this.brightness.getValue();
      String pal = this.palette.getValue();
      double time = (System.currentTimeMillis() % 1000000L) / 1000.0;
  // 扫描波：每 (2.2 / speed) 秒从 0 推到 r
      double period = 2.2 / this.waveSpeed.getValue();
      double wave = this.scanWave.get() ? (time % period) / period * (r + 1.5) : -100;

      boolean prevDepth = Draw3D.isDepthTest(), prevAdd = Draw3D.isAdditive();
      Draw3D.depthTest(true);
      Draw3D.additive(true);
      try {
         int ri = (int) Math.ceil(r);
  // colour / alpha of every grid corner once per frame (each corner is shared by up to 4 cells and 4 edges)
         int span = ri * 2 + 2;
         if (this.cornerColor.length < span * span) {
            this.cornerColor = new int[span * span];
            this.cornerAlpha = new float[span * span];
         }
         for (int vz = 0; vz < span; vz++) {
            for (int vx = 0; vx < span; vx++) {
               double d = dist(me, this.originX - ri + vx, this.originZ - ri + vz);
               float f = fade(d, r);
               int k = vz * span + vx;
               if (f <= 0.004F) {
                  this.cornerAlpha[k] = 0.0F;
                  this.cornerColor[k] = 0;
                  continue;
               }
               float a = f * (0.35F + 0.65F * boost(d, wave)) * bright;
               this.cornerAlpha[k] = a;
               this.cornerColor[k] = NeonPalette.color(pal, (float) (d / r) * 0.5F, 0.15F, a);
            }
         }
         this.span = span;
         this.ri = ri;
         for (int dz = -ri; dz <= ri; dz++) {
            for (int dx = -ri; dx <= ri; dx++) {
               double y = h(dx, dz);
               if (Double.isNaN(y)) continue;
               double x0 = this.originX + dx, z0 = this.originZ + dz, x1 = x0 + 1, z1 = z0 + 1;
               y += 0.008;
               if (this.cellFill.get() && this.scanWave.get()) {
                  double cd = dist(me, x0 + 0.5, z0 + 0.5);
                  float boost = boost(cd, wave);
                  float fa = fade(cd, r) * boost * 0.22F * bright;
                  if (fa > 0.004F) {
                     int fc = NeonPalette.color(pal, (float) (cd / r) * 0.5F, 0.15F, fa);
                     Draw3D.vertex(x0, y, z0, fc);
                     Draw3D.vertex(x0, y, z1, fc);
                     Draw3D.vertex(x1, y, z1, fc);
                     Draw3D.vertex(x1, y, z0, fc);
                  }
               }
  // 北边、西边总画；南边、东边只在邻格不同高（或没有）时画，避免同一条边画两次变亮
               edge(dx, dz, dx + 1, dz, y);
               edge(dx, dz, dx, dz + 1, y);
               if (!same(h(dx, dz + 1), y - 0.008)) edge(dx, dz + 1, dx + 1, dz + 1, y);
               if (!same(h(dx + 1, dz), y - 0.008)) edge(dx + 1, dz, dx + 1, dz + 1, y);
            }
         }
      } finally {
         Draw3D.additive(prevAdd);
         Draw3D.depthTest(prevDepth);
      }
   }

   private static boolean same(double a, double b) {
      return !Double.isNaN(a) && Math.abs(a - b) < 1.0E-3;
   }

   private static double dist(Vec3 me, double x, double z) {
      double dx = x - me.x, dz = z - me.z;
      return Math.sqrt(dx * dx + dz * dz);
   }

   private static float fade(double d, double r) {
      double f = 1.0 - d / r;
      return f <= 0 ? 0.0F : (float) (f * Math.sqrt(f));
   }

   private static float boost(double d, double wave) {
      double k = d - wave;
      return (float) Math.exp(-k * k / 0.35);
   }

   private int[] cornerColor = new int[0];
   private float[] cornerAlpha = new float[0];
   private int span, ri;

  /** Edge between grid corners (ax, az) and (bx, bz), offsets from the origin cell. */
   private void edge(int ax, int az, int bx, int bz, double y) {
      int ka = (az + this.ri) * this.span + ax + this.ri, kb = (bz + this.ri) * this.span + bx + this.ri;
      float aa = this.cornerAlpha[ka], ab = this.cornerAlpha[kb];
      if (aa <= 0.0F && ab <= 0.0F) return;
      int ca = this.cornerColor[ka], cb = this.cornerColor[kb];
      double x0 = this.originX + ax, z0 = this.originZ + az, x1 = this.originX + bx, z1 = this.originZ + bz;
      Draw3D.line(x0, y, z0, x1, y, z1, 6.0F, ColorUtil.withAlpha(ca, aa * 0.25F), ColorUtil.withAlpha(cb, ab * 0.25F));
      Draw3D.line(x0, y, z0, x1, y, z1, 1.6F, ca, cb);
   }
}
