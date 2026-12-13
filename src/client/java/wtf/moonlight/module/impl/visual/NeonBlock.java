package wtf.moonlight.module.impl.visual;

import wtf.moonlight.util.render.ColorUtil;
import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.neon.NeonPalette;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.Draw3D;

/** 光污染：准星指着的方块套一层流动彩虹描边 + 呼吸填充（叠加在原版黑框上，不替换）。 */
@ModuleInfo(name = "NeonBlock", category = Categor.Visual)
public final class NeonBlock extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Rainbow", this);
   private final BoolValue fill = new BoolValue("Fill", true, this);
   private final SliderValue fillAlpha = new SliderValue("Fill Alpha", 0.18F, 0.05F, 0.5F, 0.01F, this, this.fill::get);
   private final SliderValue width = new SliderValue("Line Width", 2.5F, 1.0F, 6.0F, 0.1F, this);
   private final SliderValue speed = new SliderValue("Speed", 1.0F, 0.2F, 3.0F, 0.1F, this);

  // 插值：换方块时框体平滑滑过去
   private AABB shown;
   private long lastFrame;

   @Override
   public void onEnable() {
      this.shown = null;
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) return;
      HitResult hit = mc.hitResult;
      if (!(hit instanceof BlockHitResult bhr) || hit.getType() != HitResult.Type.BLOCK) {
         this.shown = null;
         return;
      }
      BlockPos pos = bhr.getBlockPos();
      BlockState state = mc.level.getBlockState(pos);
      if (state.isAir()) {
         this.shown = null;
         return;
      }
      VoxelShape shape = state.getShape(mc.level, pos);
      AABB target = (shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds()).move(pos).inflate(0.004);

      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0 ? 1.0F : Math.min(1.0F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;
      if (this.shown == null || this.shown.getCenter().distanceToSqr(target.getCenter()) > 64) {
         this.shown = target;
      } else {
         float k = 1.0F - (float) Math.exp(-dt * 22.0);
         this.shown = new AABB(
            lerp(this.shown.minX, target.minX, k), lerp(this.shown.minY, target.minY, k), lerp(this.shown.minZ, target.minZ, k),
            lerp(this.shown.maxX, target.maxX, k), lerp(this.shown.maxY, target.maxY, k), lerp(this.shown.maxZ, target.maxZ, k));
      }

      AABB b = this.shown;
      String pal = this.palette.getValue();
      float spd = this.speed.getValue();
      float w = this.width.getValue();
      double pulse = 0.5 + 0.5 * Math.sin(now / 1000.0 * 3.0 * spd);

  // 8 个角各取一个色，边两端渐变 → 沿着框流动
      double[] xs = {b.minX, b.maxX}, ys = {b.minY, b.maxY}, zs = {b.minZ, b.maxZ};
      int[] c = new int[8];
      for (int i = 0; i < 8; i++) {
         int x = i & 1, y = i >> 1 & 1, z = i >> 2 & 1;
         float off = (x + z * 2 + y) / 4.0F;
         c[i] = NeonPalette.color(pal, off, spd * 0.5F, 1.0F);
      }
      int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

      boolean prevDepth = Draw3D.isDepthTest(), prevAdd = Draw3D.isAdditive();
      Draw3D.depthTest(true);
      Draw3D.additive(true);
      try {
         if (this.fill.get()) {
            int fc = NeonPalette.color(pal, 0.0F, spd * 0.5F, (float) (this.fillAlpha.getValue() * (0.6 + 0.4 * pulse)));
            Draw3D.filledBox(b, fc);
         }
         for (int[] e : edges) {
            int a = e[0], d = e[1];
            double ax = xs[a & 1], ay = ys[a >> 1 & 1], az = zs[a >> 2 & 1];
            double dx = xs[d & 1], dy = ys[d >> 1 & 1], dz = zs[d >> 2 & 1];
            Draw3D.line(ax, ay, az, dx, dy, dz, w * 3.5F, ColorUtil.withAlpha(c[a], 0.22F), ColorUtil.withAlpha(c[d], 0.22F));
            Draw3D.line(ax, ay, az, dx, dy, dz, w, c[a], c[d]);
         }
      } finally {
         Draw3D.additive(prevAdd);
         Draw3D.depthTest(prevDepth);
      }
   }

   private static double lerp(double a, double b, float k) {
      return a + (b - a) * k;
   }
}
