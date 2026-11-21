package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.entity.player.Player;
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
 * 光污染：玩家身上两道交叉旋转的霓虹环 + 脚下发光圆盘 + 螺旋上升的光点。
 * 只画东西，不发包、不改移动。
 */
@ModuleInfo(name = "NeonAura", category = Categor.Visual)
public final class NeonAura extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Rainbow", this);
   private final ListValue targets = new ListValue("Targets", new String[]{"Self", "All Players"}, "Self", this);
   private final BoolValue rings = new BoolValue("Rings", true, this);
   private final SliderValue ringCount = new SliderValue("Ring Count", 2.0F, 1.0F, 3.0F, 1.0F, this, this.rings::get);
   private final BoolValue floor = new BoolValue("Floor Glow", true, this);
   private final BoolValue sparks = new BoolValue("Sparks", true, this);
   private final SliderValue sparkRate = new SliderValue("Spark Rate", 3.0F, 1.0F, 8.0F, 1.0F, this, this.sparks::get);
   private final SliderValue speed = new SliderValue("Speed", 1.0F, 0.2F, 3.0F, 0.1F, this);
   private final SliderValue brightness = new SliderValue("Brightness", 0.8F, 0.2F, 1.0F, 0.05F, this);
   private final BoolValue firstPerson = new BoolValue("First Person", false, this);
   private final BoolValue throughWalls = new BoolValue("Through Walls", false, this);

   private static final int MAX_SPARKS = 600;
   private final List<Spark> sparkList = new ArrayList<>();

   @Override
   public void onEnable() {
      this.sparkList.clear();
   }

   @Override
   public void onDisable() {
      this.sparkList.clear();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.sparkList.clear();
   }

   private boolean hidden(Player p) {
      if (p.isInvisible() || p.isRemoved()) return true;
      if (p == mc.player) {
         return !this.firstPerson.get() && !mc.gameRenderer.mainCamera().isDetached();
      }
      return !this.targets.is("All Players") || p.distanceToSqr(mc.player) > 64 * 64;
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) return;
      this.sparkList.removeIf(Spark::tick);
      if (!this.sparks.get()) return;
      ThreadLocalRandom r = ThreadLocalRandom.current();
      int rate = this.sparkRate.getValue().intValue();
      for (Player p : mc.level.players()) {
         // 第一人称下自己身上的光点也不生成（会糊脸）
         if (hidden(p) || this.sparkList.size() >= MAX_SPARKS) continue;
         for (int i = 0; i < rate; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double rad = p.getBbWidth() * (0.6 + r.nextDouble() * 0.5);
            this.sparkList.add(new Spark(p.getX(), p.getY() + 0.05, p.getZ(), a, rad, r.nextFloat(), 20 + r.nextInt(14)));
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) return;
      float pt = event.partialTicks();
      float bright = this.brightness.getValue();
      float spd = this.speed.getValue();
      String pal = this.palette.getValue();
      double time = (System.currentTimeMillis() % 1000000L) / 1000.0 * spd;
      NeonPalette.beginBillboards(event.camera().rotation());

      boolean prevDepth = Draw3D.isDepthTest(), prevAdd = Draw3D.isAdditive();
      Draw3D.depthTest(!this.throughWalls.get());
      Draw3D.additive(true);
      try {
         for (Player p : mc.level.players()) {
            if (hidden(p)) continue;
            Vec3 pos = p.getPosition(pt);
            double w = p.getBbWidth(), h = p.getBbHeight();
            if (this.floor.get()) drawFloor(pos, w, time, pal, spd, bright);
            if (this.rings.get()) drawRings(pos, w, h, time, pal, spd, bright);
         }
         if (this.sparks.get()) {
            for (Spark s : this.sparkList) s.render(pt, pal, spd, bright);
         }
      } finally {
         Draw3D.additive(prevAdd);
         Draw3D.depthTest(prevDepth);
      }
   }

   private void drawFloor(Vec3 pos, double w, double time, String pal, float spd, float bright) {
      double y = pos.y + 0.02;
      double pulse = 0.5 + 0.5 * Math.sin(time * 3.0);
      double outer = w * (1.5 + pulse * 0.25);
      int seg = 48;
      for (int i = 0; i < seg; i++) {
         double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg;
         float o0 = (float) i / seg, o1 = (float) (i + 1) / seg;
         int c0 = NeonPalette.color(pal, o0, spd * 0.3F, 0.55F * bright), c1 = NeonPalette.color(pal, o1, spd * 0.3F, 0.55F * bright);
         int e0 = c0 & 0xFFFFFF, e1 = c1 & 0xFFFFFF;
         double cos0 = Math.cos(a0), sin0 = Math.sin(a0), cos1 = Math.cos(a1), sin1 = Math.sin(a1);
         // 内圈半透明 → 外圈透明的柔光盘
         Draw3D.vertex(pos.x + cos0 * outer * 0.15, y, pos.z + sin0 * outer * 0.15, NeonPalette.withAlpha(c0, 0.25F * bright));
         Draw3D.vertex(pos.x + cos0 * outer, y, pos.z + sin0 * outer, e0);
         Draw3D.vertex(pos.x + cos1 * outer, y, pos.z + sin1 * outer, e1);
         Draw3D.vertex(pos.x + cos1 * outer * 0.15, y, pos.z + sin1 * outer * 0.15, NeonPalette.withAlpha(c1, 0.25F * bright));
         // 亮边
         double r = w * 0.95;
         Draw3D.line(pos.x + cos0 * r, y + 0.005, pos.z + sin0 * r, pos.x + cos1 * r, y + 0.005, pos.z + sin1 * r, 2.5F, c0, c1);
      }
   }

   private void drawRings(Vec3 pos, double w, double h, double time, String pal, float spd, float bright) {
      int count = this.ringCount.getValue().intValue();
      int seg = 56;
      for (int k = 0; k < count; k++) {
         double tilt = Math.toRadians(22.0 + 14.0 * k) * (k % 2 == 0 ? 1 : -1);
         double spin = time * (1.6 + 0.4 * k) * (k % 2 == 0 ? 1 : -1) + k * 2.1;
         double cy = pos.y + h * (0.45 + 0.12 * Math.sin(time * 1.3 + k * 1.7));
         double r = w * (1.05 + 0.18 * k);
         double prevX = 0, prevY = 0, prevZ = 0;
         int prevC = 0;
         for (int i = 0; i <= seg; i++) {
            double a = Math.PI * 2 * i / seg;
            double lx = Math.cos(a) * r, lz = Math.sin(a) * r;
            // 绕 X 轴倾斜，再绕 Y 轴自转
            double ly = lz * Math.sin(tilt);
            lz = lz * Math.cos(tilt);
            double sx = lx * Math.cos(spin) - lz * Math.sin(spin);
            double sz = lx * Math.sin(spin) + lz * Math.cos(spin);
            double x = pos.x + sx, y = cy + ly, z = pos.z + sz;
            // 一道"彗星头"：环上一段更亮
            float head = (float) Math.pow(0.5 + 0.5 * Math.cos(a - time * 4.0 * (k % 2 == 0 ? 1 : -1)), 6);
            int c = NeonPalette.color(pal, (float) i / seg + k * 0.33F, spd * 0.4F, (0.45F + 0.55F * head) * bright);
            if (i > 0) {
               Draw3D.line(prevX, prevY, prevZ, x, y, z, 7.0F, NeonPalette.withAlpha(prevC, ((prevC >>> 24) / 255.0F) * 0.22F), NeonPalette.withAlpha(c, ((c >>> 24) / 255.0F) * 0.22F));
               Draw3D.line(prevX, prevY, prevZ, x, y, z, 2.2F, prevC, c);
            }
            prevX = x;
            prevY = y;
            prevZ = z;
            prevC = c;
         }
      }
   }

   private static final class Spark {
      final double ox, oy, oz;
      final double angle, radius;
      final float hue;
      final int life;
      int age;

      Spark(double ox, double oy, double oz, double angle, double radius, float hue, int life) {
         this.ox = ox;
         this.oy = oy;
         this.oz = oz;
         this.angle = angle;
         this.radius = radius;
         this.hue = hue;
         this.life = life;
      }

      boolean tick() {
         return ++this.age >= this.life;
      }

      void render(float pt, String pal, float spd, float bright) {
         float t = (this.age + pt) / this.life;
         if (t >= 1.0F) return;
         double a = this.angle + t * 3.2;
         double r = this.radius * (1.0 - t * 0.55);
         double x = this.ox + Math.cos(a) * r, y = this.oy + t * 2.1, z = this.oz + Math.sin(a) * r;
         float alpha = (t < 0.15F ? t / 0.15F : 1.0F - (t - 0.15F) / 0.85F) * bright;
         int c = NeonPalette.color(pal, this.hue, spd * 0.5F, alpha);
         NeonPalette.glowDot(x, y, z, 0.11 * (1.0 - t * 0.5), c);
         NeonPalette.glowDot(x, y, z, 0.035, NeonPalette.withAlpha(0xFFFFFF, alpha * 0.9F));
      }
   }
}
