package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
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
 * 光污染：身后拖一条渐变霓虹光带（竖直帘幕 + 底边亮线 + 外发光），随时间淡出。
 * 只画东西，不发包、不改移动。
 */
@ModuleInfo(name = "NeonTrail", category = Categor.Visual)
public final class NeonTrail extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Rainbow", this);
   private final ListValue style = new ListValue("Style", new String[]{"Curtain", "Line"}, "Curtain", this);
   private final ListValue targets = new ListValue("Targets", new String[]{"Self", "All Players"}, "Self", this);
   private final SliderValue length = new SliderValue("Length", 30.0F, 5.0F, 100.0F, 1.0F, this);
   private final SliderValue height = new SliderValue("Height", 0.9F, 0.2F, 2.0F, 0.05F, this, () -> this.style.is("Curtain"));
   private final SliderValue speed = new SliderValue("Speed", 1.0F, 0.2F, 3.0F, 0.1F, this);
   private final SliderValue brightness = new SliderValue("Brightness", 0.8F, 0.2F, 1.0F, 0.05F, this);
   private final BoolValue throughWalls = new BoolValue("Through Walls", false, this);

   private final Map<Integer, ArrayDeque<Vec3>> trails = new HashMap<>();

   @Override
   public void onEnable() {
      this.trails.clear();
   }

   @Override
   public void onDisable() {
      this.trails.clear();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.trails.clear();
   }

   private boolean tracked(Player p) {
      if (p.isRemoved() || p.isInvisible()) return false;
      return p == mc.player || this.targets.is("All Players") && p.distanceToSqr(mc.player) < 64 * 64;
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null) {
         this.trails.clear();
         return;
      }
      int max = this.length.getValue().intValue();
      java.util.Set<Integer> alive = new java.util.HashSet<>();
      for (Player p : mc.level.players()) {
         if (!tracked(p)) continue;
         alive.add(p.getId());
         ArrayDeque<Vec3> q = this.trails.computeIfAbsent(p.getId(), k -> new ArrayDeque<>());
         Vec3 now = p.position();
         Vec3 last = q.peekLast();
         // 站着不动时尾巴慢慢收回
         if (last == null || last.distanceToSqr(now) > 1.0E-4) {
            q.addLast(now);
         } else if (!q.isEmpty()) {
            q.pollFirst();
         }
         // 传送 / 重生：断开
         if (last != null && last.distanceToSqr(now) > 25.0) {
            q.clear();
            q.addLast(now);
         }
         while (q.size() > max) q.pollFirst();
      }
      this.trails.keySet().retainAll(alive);
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled()) return;
      if (mc.player == null || mc.level == null || this.trails.isEmpty()) return;
      float pt = event.partialTicks();
      float bright = this.brightness.getValue();
      float spd = this.speed.getValue();
      String pal = this.palette.getValue();
      boolean curtain = this.style.is("Curtain");
      double h = this.height.getValue();
      Vec3 cam = Draw3D.cameraPos();
      boolean firstPerson = !mc.gameRenderer.mainCamera().isDetached();

      boolean prevDepth = Draw3D.isDepthTest(), prevAdd = Draw3D.isAdditive();
      Draw3D.depthTest(!this.throughWalls.get());
      Draw3D.additive(true);
      try {
         for (Player p : mc.level.players()) {
            ArrayDeque<Vec3> q = this.trails.get(p.getId());
            if (q == null || q.size() < 2) continue;
            int n = q.size();
            Vec3[] pts = q.toArray(new Vec3[n + 1]);
            // 头接到当前插值位置，避免一跳一跳
            pts[n] = p.getPosition(pt);
            int total = n + 1;
            for (int i = 1; i < total; i++) {
               Vec3 a = pts[i - 1], b = pts[i];
               // 第一人称下脚边那几段会挡视线
               if (firstPerson && p == mc.player && b.distanceToSqr(cam) < 2.2) continue;
               float fa = (float) (i - 1) / (total - 1), fb = (float) i / (total - 1);
               float alA = fa * fa * bright, alB = fb * fb * bright;
               int ca = NeonPalette.color(pal, fa * 0.8F, spd * 0.35F, alA);
               int cb = NeonPalette.color(pal, fb * 0.8F, spd * 0.35F, alB);
               double y0 = a.y + 0.03, y1 = b.y + 0.03;
               if (curtain) {
                  // 帘幕：底部亮，顶部透明
                  Draw3D.vertex(a.x, y0, a.z, NeonPalette.withAlpha(ca, alA * 0.55F));
                  Draw3D.vertex(a.x, y0 + h, a.z, ca & 0xFFFFFF);
                  Draw3D.vertex(b.x, y1 + h, b.z, cb & 0xFFFFFF);
                  Draw3D.vertex(b.x, y1, b.z, NeonPalette.withAlpha(cb, alB * 0.55F));
               }
               Draw3D.line(a.x, y0, a.z, b.x, y1, b.z, 9.0F, NeonPalette.withAlpha(ca, alA * 0.25F), NeonPalette.withAlpha(cb, alB * 0.25F));
               Draw3D.line(a.x, y0, a.z, b.x, y1, b.z, 2.5F, ca, cb);
               if (curtain) {
                  Draw3D.line(a.x, y0 + h, a.z, b.x, y1 + h, b.z, 1.2F, NeonPalette.withAlpha(ca, alA * 0.35F), NeonPalette.withAlpha(cb, alB * 0.35F));
               }
            }
         }
      } finally {
         Draw3D.additive(prevAdd);
         Draw3D.depthTest(prevDepth);
      }
   }
}
