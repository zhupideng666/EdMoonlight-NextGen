package wtf.moonlight.module.impl.visual;

import wtf.moonlight.util.render.ColorUtil;
import com.cubk.EventTarget;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.neon.NeonPalette;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.Draw3D;

/** 地面光污染：走过的地方留下一串左右交替的发光脚印，落下时亮一下，然后慢慢熄灭。 */
@ModuleInfo(name = "NeonFootprints", category = Categor.Visual)
public final class NeonFootprints extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Rainbow", this);
   private final ListValue targets = new ListValue("Targets", new String[]{"Self", "All Players"}, "Self", this);
   private final SliderValue lifetime = new SliderValue("Lifetime", 4.0F, 1.0F, 15.0F, 0.5F, this);
   private final SliderValue size = new SliderValue("Size", 1.0F, 0.5F, 2.0F, 0.05F, this);
   private final SliderValue brightness = new SliderValue("Brightness", 0.85F, 0.2F, 1.0F, 0.05F, this);

   private static final int MAX_PRINTS = 800;
   private static final double STRIDE = 0.55;
   private final ArrayDeque<Print> prints = new ArrayDeque<>();
   private final Map<Integer, Walker> walkers = new HashMap<>();

   @Override
   public void onEnable() {
      this.prints.clear();
      this.walkers.clear();
   }

   @Override
   public void onDisable() {
      this.prints.clear();
      this.walkers.clear();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.prints.clear();
      this.walkers.clear();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) return;
      long now = System.currentTimeMillis();
      long life = (long) (this.lifetime.getValue() * 1000.0F);
      while (!this.prints.isEmpty() && now - this.prints.peekFirst().time > life) this.prints.pollFirst();

      java.util.Set<Integer> alive = new java.util.HashSet<>();
      for (Player p : mc.level.players()) {
         if (p.isRemoved() || p.isInvisible()) continue;
         if (p != mc.player && (!this.targets.is("All Players") || p.distanceToSqr(mc.player) > 48 * 48)) continue;
         alive.add(p.getId());
         Walker w = this.walkers.computeIfAbsent(p.getId(), k -> new Walker(p.getX(), p.getZ()));
         double dx = p.getX() - w.lastX, dz = p.getZ() - w.lastZ;
         double d = Math.sqrt(dx * dx + dz * dz);
         if (d > 6.0) { // 传送
            w.lastX = p.getX();
            w.lastZ = p.getZ();
            continue;
         }
         if (!p.onGround() || p.isPassenger()) {
            w.lastX = p.getX();
            w.lastZ = p.getZ();
            continue;
         }
         if (d >= STRIDE) {
            double yaw = Math.atan2(-dx, dz); // 与 MC yaw 同向：forward = (-sin, cos)
            double gy = NeonPalette.groundY(mc.level, p.getX(), p.getY(), p.getZ(), 2);
            if (!Double.isNaN(gy)) {
               w.left = !w.left;
               double side = (w.left ? 1 : -1) * 0.14;
               double sx = Math.cos(yaw) * side, sz = Math.sin(yaw) * side;
               this.prints.addLast(new Print(p.getX() + sx, gy + 0.012, p.getZ() + sz, yaw, w.hue, now));
               w.hue += 0.045F;
               if (this.prints.size() > MAX_PRINTS) this.prints.pollFirst();
            }
            w.lastX = p.getX();
            w.lastZ = p.getZ();
         }
      }
      this.walkers.keySet().retainAll(alive);
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled()) return;
      if (this.prints.isEmpty()) return;
      long now = System.currentTimeMillis();
      float life = this.lifetime.getValue() * 1000.0F;
      float bright = this.brightness.getValue();
      double s = this.size.getValue();
      String pal = this.palette.getValue();

      boolean prevDepth = Draw3D.isDepthTest(), prevAdd = Draw3D.isAdditive();
      Draw3D.depthTest(true);
      Draw3D.additive(true);
      try {
         for (Print p : this.prints) {
            float t = (now - p.time) / life;
            if (t >= 1.0F) continue;
  // 刚踩下：0.15s 内从亮白闪到主色并稍微放大
            float pop = Math.max(0.0F, 1.0F - (now - p.time) / 150.0F);
            float fade = (1.0F - t) * (1.0F - t);
            float a = fade * bright;
            int c = NeonPalette.color(pal, p.hue, 0.15F, a);
            int core = ColorUtil.withAlpha(ColorUtil.mixRgb(c, 0xFFFFFFFF, pop * 0.7F), a);
            double k = s * (1.0 + pop * 0.25);
            double fx = -Math.sin(p.yaw), fz = Math.cos(p.yaw);
  // 外光晕
            NeonPalette.groundBlob(p.x + fx * 0.04 * k, p.y, p.z + fz * 0.04 * k, 0.32 * k, 0.17 * k, p.yaw, ColorUtil.withAlpha(c, a * 0.35F), 16);
  // 脚掌 + 脚跟
            NeonPalette.groundBlob(p.x + fx * 0.07 * k, p.y + 0.001, p.z + fz * 0.07 * k, 0.12 * k, 0.065 * k, p.yaw, core, 14);
            NeonPalette.groundBlob(p.x - fx * 0.09 * k, p.y + 0.001, p.z - fz * 0.09 * k, 0.07 * k, 0.05 * k, p.yaw, core, 12);
         }
      } finally {
         Draw3D.additive(prevAdd);
         Draw3D.depthTest(prevDepth);
      }
   }

   private record Print(double x, double y, double z, double yaw, float hue, long time) {
   }

   private static final class Walker {
      double lastX, lastZ;
      boolean left;
      float hue = (float) Math.random();

      Walker(double x, double z) {
         this.lastX = x;
         this.lastZ = z;
      }
   }
}
