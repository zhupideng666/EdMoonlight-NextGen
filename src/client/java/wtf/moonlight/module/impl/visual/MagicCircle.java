package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.neon.NeonPalette;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.Draw3D;

/**
 * 地面光污染：脚下一个旋转的法阵——双层外环 + 刻度、正反转的六芒星、一圈小符文环、中心光斑。
 * 跳起来时投在下方地面上，越高越淡。
 */
@ModuleInfo(name = "MagicCircle", category = Categor.Visual)
public final class MagicCircle extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Vaporwave", this);
   private final ListValue targets = new ListValue("Targets", new String[]{"Self", "All Players"}, "Self", this);
   private final ListValue shape = new ListValue("Star", new String[]{"Hexagram", "Pentagram", "Octagram"}, "Hexagram", this);
   private final SliderValue radius = new SliderValue("Radius", 1.5F, 0.8F, 3.0F, 0.05F, this);
   private final SliderValue spin = new SliderValue("Spin Speed", 1.0F, 0.1F, 3.0F, 0.1F, this);
   private final SliderValue brightness = new SliderValue("Brightness", 0.8F, 0.2F, 1.0F, 0.05F, this);

   private float appear;
   private long lastFrame;

   @Override
   public void onEnable() {
      this.appear = 0.0F;
      this.lastFrame = 0;
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) return;
      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0 ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;
      this.appear = Math.min(1.0F, this.appear + dt * 1.6F);

      float pt = event.partialTicks();
      String pal = this.palette.getValue();
      double time = (now % 1000000L) / 1000.0 * this.spin.getValue();

      boolean prevDepth = Draw3D.isDepthTest(), prevAdd = Draw3D.isAdditive();
      Draw3D.depthTest(true);
      Draw3D.additive(true);
      try {
         for (Player p : mc.level.players()) {
            if (p.isRemoved() || p.isInvisible()) continue;
            if (p != mc.player && (!this.targets.is("All Players") || p.distanceToSqr(mc.player) > 48 * 48)) continue;
            Vec3 pos = p.getPosition(pt);
            double gy = NeonPalette.groundY(mc.level, pos.x, pos.y, pos.z, 6);
            if (Double.isNaN(gy)) continue;
            float heightFade = (float) Math.max(0.0, 1.0 - (pos.y - gy) / 5.0);
            float a = heightFade * this.brightness.getValue() * easeOut(this.appear);
            if (a <= 0.01F) continue;
            // 出现时从小放大
            double r = this.radius.getValue() * (0.6 + 0.4 * easeOut(this.appear)) * (1.0 + 0.03 * Math.sin(time * 2.4));
            draw(pos.x, gy + 0.02, pos.z, r, time, a, pal, (p.getId() % 7) * 0.13F);
         }
      } finally {
         Draw3D.additive(prevAdd);
         Draw3D.depthTest(prevDepth);
      }
   }

   private static float easeOut(float t) {
      return 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
   }

   private void draw(double cx, double y, double cz, double r, double time, float a, String pal, float hue) {
      // 底光
      NeonPalette.groundBlob(cx, y - 0.004, cz, r * 1.15, r * 1.15, 0, NeonPalette.color(pal, hue, 0.1F, a * 0.18F), 40);
      NeonPalette.groundBlob(cx, y - 0.003, cz, r * 0.35, r * 0.35, 0, NeonPalette.color(pal, hue + 0.5F, 0.1F, a * 0.45F), 24);

      // 双外环 + 刻度（慢转）
      ring(cx, y, cz, r, 2.4F, a, pal, hue, 72);
      ring(cx, y, cz, r * 0.88, 1.6F, a * 0.8F, pal, hue + 0.1F, 64);
      double rot0 = time * 0.25;
      for (int i = 0; i < 48; i++) {
         double ang = rot0 + Math.PI * 2 * i / 48;
         double inner = i % 4 == 0 ? r * 0.89 : r * 0.935;
         int c = NeonPalette.color(pal, hue + (float) i / 48, 0.1F, a * (i % 4 == 0 ? 0.95F : 0.55F));
         Draw3D.line(cx + Math.cos(ang) * inner, y, cz + Math.sin(ang) * inner,
            cx + Math.cos(ang) * r * 0.985, y, cz + Math.sin(ang) * r * 0.985, 1.4F, c);
      }

      // 星（正转）
      int pts = this.shape.is("Pentagram") ? 5 : this.shape.is("Octagram") ? 8 : 6;
      int step = pts == 5 ? 2 : pts == 8 ? 3 : 0;
      double rs = r * 0.84;
      double rot1 = time * 0.6;
      if (pts == 6) {
         polygon(cx, y, cz, rs, 3, rot1, 2.0F, a, pal, hue + 0.2F);
         polygon(cx, y, cz, rs, 3, rot1 + Math.PI / 3, 2.0F, a, pal, hue + 0.45F);
      } else {
         star(cx, y, cz, rs, pts, step, rot1, 2.0F, a, pal, hue + 0.2F);
      }
      // 星内圈（反转）
      double rIn = rs * (pts == 5 ? 0.38 : 0.5);
      ring(cx, y, cz, rIn, 1.5F, a * 0.85F, pal, hue + 0.6F, 40);
      polygon(cx, y, cz, rIn * 0.86, pts, -time * 0.9, 1.2F, a * 0.7F, pal, hue + 0.7F);

      // 符文环：小圆圈 + 内部一道刻线，绕着反转
      double rr = r * 0.62;
      int runes = 8;
      for (int i = 0; i < runes; i++) {
         double ang = -time * 0.4 + Math.PI * 2 * i / runes + Math.PI / runes;
         double x = cx + Math.cos(ang) * rr, z = cz + Math.sin(ang) * rr;
         double small = r * 0.07;
         float ra = a * (0.6F + 0.4F * (float) Math.sin(time * 3.0 + i));
         ring(x, y, z, small, 1.3F, ra, pal, hue + (float) i / runes, 14);
         int c = NeonPalette.color(pal, hue + (float) i / runes, 0.1F, ra);
         double ta = ang + i * 0.7;
         Draw3D.line(x - Math.cos(ta) * small * 0.6, y, z - Math.sin(ta) * small * 0.6,
            x + Math.cos(ta) * small * 0.6, y, z + Math.sin(ta) * small * 0.6, 1.2F, c);
      }
   }

   /** 带柔光的环，颜色沿圆周流动。 */
   private static void ring(double cx, double y, double cz, double r, float w, float a, String pal, float hue, int seg) {
      double px = cx + r, pz = cz;
      int pc = NeonPalette.color(pal, hue, 0.1F, a);
      for (int i = 1; i <= seg; i++) {
         double ang = Math.PI * 2 * i / seg;
         double x = cx + Math.cos(ang) * r, z = cz + Math.sin(ang) * r;
         int c = NeonPalette.color(pal, hue + (float) i / seg, 0.1F, a);
         Draw3D.line(px, y, pz, x, y, z, w * 3.5F, NeonPalette.withAlpha(pc, a * 0.18F), NeonPalette.withAlpha(c, a * 0.18F));
         Draw3D.line(px, y, pz, x, y, z, w, pc, c);
         px = x;
         pz = z;
         pc = c;
      }
   }

   private static void polygon(double cx, double y, double cz, double r, int n, double rot, float w, float a, String pal, float hue) {
      star(cx, y, cz, r, n, 1, rot, w, a, pal, hue);
   }

   /** 每隔 step 个顶点连线（step=1 是正多边形，5/2 五角星，8/3 八角星）。 */
   private static void star(double cx, double y, double cz, double r, int n, int step, double rot, float w, float a, String pal, float hue) {
      for (int i = 0; i < n; i++) {
         double a0 = rot + Math.PI * 2 * i / n, a1 = rot + Math.PI * 2 * ((i + step) % n) / n;
         int c0 = NeonPalette.color(pal, hue + (float) i / n * 0.5F, 0.1F, a);
         int c1 = NeonPalette.color(pal, hue + (float) ((i + step) % n) / n * 0.5F, 0.1F, a);
         double x0 = cx + Math.cos(a0) * r, z0 = cz + Math.sin(a0) * r, x1 = cx + Math.cos(a1) * r, z1 = cz + Math.sin(a1) * r;
         Draw3D.line(x0, y, z0, x1, y, z1, w * 3.5F, NeonPalette.withAlpha(c0, a * 0.18F), NeonPalette.withAlpha(c1, a * 0.18F));
         Draw3D.line(x0, y, z0, x1, y, z1, w, c0, c1);
      }
   }
}
