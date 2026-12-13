package wtf.moonlight.module.impl.visual;

import wtf.moonlight.util.render.ColorUtil;
import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.player.Player;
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
 * 地面光污染：像踩在水面上——走路每一步荡开一圈细波纹，从高处落地炸开一圈冲击波（多道环 + 地面闪光）。
 */
@ModuleInfo(name = "GroundRipple", category = Categor.Visual)
public final class GroundRipple extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Rainbow", this);
   private final ListValue targets = new ListValue("Targets", new String[]{"Self", "All Players"}, "Self", this);
   private final BoolValue steps = new BoolValue("Step Ripples", true, this);
   private final SliderValue stepSize = new SliderValue("Step Size", 1.2F, 0.5F, 3.0F, 0.1F, this, this.steps::get);
   private final BoolValue landing = new BoolValue("Landing Shockwave", true, this);
   private final SliderValue minFall = new SliderValue("Min Fall", 1.0F, 0.5F, 6.0F, 0.25F, this, this.landing::get);
   private final SliderValue brightness = new SliderValue("Brightness", 0.85F, 0.2F, 1.0F, 0.05F, this);

   private static final int MAX = 300;
   private final List<Ripple> ripples = new ArrayList<>();
   private final Map<Integer, State> states = new HashMap<>();

   @Override
   public void onEnable() {
      this.ripples.clear();
      this.states.clear();
   }

   @Override
   public void onDisable() {
      this.ripples.clear();
      this.states.clear();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.ripples.clear();
      this.states.clear();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) return;
      long now = System.currentTimeMillis();
      this.ripples.removeIf(r -> now - r.time > r.duration);
      java.util.Set<Integer> alive = new java.util.HashSet<>();
      for (Player p : mc.level.players()) {
         if (p.isRemoved() || p.isInvisible()) continue;
         if (p != mc.player && (!this.targets.is("All Players") || p.distanceToSqr(mc.player) > 48 * 48)) continue;
         alive.add(p.getId());
         State s = this.states.computeIfAbsent(p.getId(), k -> new State(p));
         boolean ground = p.onGround();
         if (!ground) {
            s.peakY = Math.max(s.peakY, p.getY());
         }
         if (ground && !s.wasGround) {
            double fall = s.peakY - p.getY();
            if (this.landing.get() && fall >= this.minFall.getValue()) {
               add(p, Math.min(6.0, 2.2 + fall * 0.55), 1100 + (long) Math.min(900, fall * 120), true, s);
            } else if (this.steps.get()) {
               add(p, this.stepSize.getValue() * 1.2, 900, false, s);
            }
            s.strideX = p.getX();
            s.strideZ = p.getZ();
         }
         if (ground) {
            s.peakY = p.getY();
            double dx = p.getX() - s.strideX, dz = p.getZ() - s.strideZ;
            double d2 = dx * dx + dz * dz;
            if (d2 > 36) {
               s.strideX = p.getX();
               s.strideZ = p.getZ();
            } else if (this.steps.get() && d2 >= 1.1 * 1.1 && !p.isShiftKeyDown()) {
               add(p, this.stepSize.getValue(), 900, false, s);
               s.strideX = p.getX();
               s.strideZ = p.getZ();
            }
         }
         s.wasGround = ground;
      }
      this.states.keySet().retainAll(alive);
   }

   private void add(Player p, double radius, long duration, boolean big, State s) {
      double gy = NeonPalette.groundY(mc.level, p.getX(), p.getY(), p.getZ(), 2);
      if (Double.isNaN(gy) || this.ripples.size() >= MAX) return;
      this.ripples.add(new Ripple(p.getX(), gy + 0.015, p.getZ(), radius, s.hue, System.currentTimeMillis(), duration, big));
      s.hue += big ? 0.15F : 0.06F;
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled()) return;
      if (this.ripples.isEmpty()) return;
      long now = System.currentTimeMillis();
      float bright = this.brightness.getValue();
      String pal = this.palette.getValue();

      boolean prevDepth = Draw3D.isDepthTest(), prevAdd = Draw3D.isAdditive();
      Draw3D.depthTest(true);
      Draw3D.additive(true);
      try {
         for (Ripple r : this.ripples) {
            float t = (now - r.time) / (float) r.duration;
            if (t < 0 || t >= 1.0F) continue;
            int rings = r.big ? 3 : 2;
            for (int k = 0; k < rings; k++) {
  // 后面的环晚一点出发
               float tk = (t - k * 0.12F) / (1.0F - k * 0.12F);
               if (tk <= 0) continue;
               float ease = 1.0F - (float) Math.pow(1.0F - tk, 3);
               double rad = r.radius * ease * (1.0 - k * 0.18);
               float a = (1.0F - tk) * bright * (k == 0 ? 1.0F : 0.6F);
               ring(r, rad, a, pal, r.big ? 3.2F : 2.0F, k * 0.08F);
            }
            if (r.big) {
  // 落地瞬间的地面闪光
               float flash = Math.max(0.0F, 1.0F - t * 3.0F);
               if (flash > 0) {
                  int c = NeonPalette.color(pal, r.hue, 0.2F, flash * 0.6F * bright);
                  NeonPalette.groundBlob(r.x, r.y - 0.002, r.z, r.radius * 0.55, r.radius * 0.55, 0, c, 32);
               }
  // 冲击波前沿的柔光带
               float ease = 1.0F - (float) Math.pow(1.0F - t, 3);
               double outer = r.radius * ease;
               int band = NeonPalette.color(pal, r.hue, 0.2F, (1.0F - t) * 0.35F * bright);
               Draw3D.disc(r.x, r.y - 0.001, r.z, Math.max(0, outer - 0.6), outer, band & 0xFFFFFF, band, 48);
            }
         }
      } finally {
         Draw3D.additive(prevAdd);
         Draw3D.depthTest(prevDepth);
      }
   }

   private void ring(Ripple r, double rad, float a, String pal, float width, float hueOff) {
      if (rad < 0.02 || a <= 0.004F) return;
      int seg = Math.max(24, Math.min(72, (int) (rad * 20)));
      double px = r.x + rad, pz = r.z;
      int pc = NeonPalette.color(pal, r.hue + hueOff, 0.2F, a);
      for (int i = 1; i <= seg; i++) {
         double ang = Math.PI * 2 * i / seg;
         double x = r.x + Math.cos(ang) * rad, z = r.z + Math.sin(ang) * rad;
         int c = NeonPalette.color(pal, r.hue + hueOff + (float) i / seg * 0.25F, 0.2F, a);
         Draw3D.line(px, r.y, pz, x, r.y, z, width * 3.0F, ColorUtil.withAlpha(pc, a * 0.2F), ColorUtil.withAlpha(c, a * 0.2F));
         Draw3D.line(px, r.y, pz, x, r.y, z, width, pc, c);
         px = x;
         pz = z;
         pc = c;
      }
   }

   private record Ripple(double x, double y, double z, double radius, float hue, long time, long duration, boolean big) {
   }

   private static final class State {
      boolean wasGround;
      double peakY, strideX, strideZ;
      float hue = (float) Math.random();

      State(Player p) {
         this.wasGround = p.onGround();
         this.peakY = p.getY();
         this.strideX = p.getX();
         this.strideZ = p.getZ();
      }
   }
}
