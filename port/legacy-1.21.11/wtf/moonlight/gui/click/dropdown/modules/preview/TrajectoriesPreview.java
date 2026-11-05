// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemExpBottle
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemPotion
import wtf.moonlight.module.impl.visual.Trajectories;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Trajectories：
 * <ul>
 *    <li>自己的瞄准弹道：从右手边抛出、主题色三层柔光线（宽淡光晕 + 中层 + 提亮细芯，末端微收），落地处贴地的圆（中心实、边缘淡）+
 *    外圈 + 向外扩散的脉冲环；Through Walls = 被身体挡住的那段也淡淡透出来。弹道形状按手持物品（弓 / 药水 / 经验瓶 / 其他投掷物）的
 *    初速与重力模拟，再把落点距离统一压到舞台里。</li>
 *    <li>别人扔来的珍珠（循环演示，珍珠紫）：Predict Trajectory = 剩余弹道 + 落点，Trail = 650ms 渐隐拖尾，
 *    Show Thrower = 珍珠上方的发射者胶囊（调用模块自己的 drawTag，以自己的头像 / 名字代替）。</li>
 * </ul>
 */
final class TrajectoriesPreview extends PlayerPreview {
   private static final Identifier PEARL_TEX = Identifier.parse("textures/items/ender_pearl.png");
   /** 自己的弹道落点（模型空间，玩家右前方）。 */
   private static final float LAND_X = -1.75F;
   private static final float LAND_Z = 0.55F;
   /** 演示珍珠：从舞台右后方飞来，落在玩家左后方。 */
   private static final float[] PEARL_FROM = {2.6F, 2.5F, -1.4F};
   private static final float[] PEARL_TO = {1.25F, 0.0F, -0.35F};
   private static final float PEARL_ARC = 1.1F;
   private static final float FLIGHT = 1.35F;
   private static final float CYCLE = 2.6F;
   private static final float TRAIL_LIFE = 0.65F;
   private final Trajectories traj;
   private final BoolValue trail;
   private final BoolValue predict;
   private final BoolValue thrower;
   private final BoolValue throughWalls;

   TrajectoriesPreview(Trajectories m) {
      super(m, 18.0F);
      this.traj = m;
      this.trail = FxTicker.setting(m, "Trail");
      this.predict = FxTicker.setting(m, "Predict Trajectory");
      this.thrower = FxTicker.setting(m, "Show Thrower");
      this.throughWalls = FxTicker.setting(m, "Through Walls");
   }

   private static Item held() {
      LocalPlayer p = Minecraft.getInstance().player;
      ItemStack s = p == null ? null : p.getMainHandItem();
      return s == null ? null : s.getItem();
   }

   @Override
   public String subtitle() {
      Item item = held();
      if (item instanceof BowItem) {
         return "Bow";
      } else if (item instanceof net.minecraft.world.item.ThrowablePotionItem) {
         return "Splash Potion";
      } else if (item instanceof net.minecraft.world.item.ExperienceBottleItem) {
         return "Exp Bottle";
      } else if (item instanceof SnowballItem) {
         return "Snowball";
      } else if (item instanceof EggItem) {
         return "Egg";
      }

      return "Ender Pearl";
   }

   /**
    * 自己的弹道（模型空间折线）：按手持物品的初速 / 重力（与模块 renderOwnAim 相同）模拟一条抬手 8° 的抛物线，
    * 再把水平距离压到落点、竖直方向把“弦”拉到地面，凸起部分按比例收进舞台。
    */
   private float[][] ownPath() {
      Item item = held();
      float velocity = 1.5F;
      float pitchOffset = 0.0F;
      double gravity = 0.03;
      if (item instanceof BowItem) {
         velocity = 3.0F;
         gravity = 0.05;
      } else if (item instanceof net.minecraft.world.item.ThrowablePotionItem) {
         velocity = 0.5F;
         pitchOffset = -20.0F;
         gravity = 0.05;
      } else if (item instanceof net.minecraft.world.item.ExperienceBottleItem) {
         velocity = 0.7F;
         pitchOffset = -20.0F;
         gravity = 0.07;
      }

      // 与模块相同：水平分量用视线俯仰，竖直分量用 俯仰 + pitchOffset，再归一化到初速
      float aim = -8.0F;
      double vh = Math.cos(Math.toRadians(aim));
      double vy = -Math.sin(Math.toRadians(aim + pitchOffset));
      double len = Math.sqrt(vh * vh + vy * vy);
      vh = vh / len * velocity;
      vy = vy / len * velocity;
      float startY = 1.52F;
      List<double[]> sim = new ArrayList<>();
      double h = 0.0;
      double y = 0.0;
      sim.add(new double[]{0.0, 0.0});
      for (int i = 0; i < 300 && y > -startY; i++) {
         double nh = h + vh;
         double ny = y + vy;
         if (ny <= -startY) {
            // 最后一步截在落地高度
            double f = (y + startY) / (y - ny);
            sim.add(new double[]{h + (nh - h) * f, -startY});
            break;
         }

         h = nh;
         y = ny;
         vh *= 0.99;
         vy *= 0.99;
         vy -= gravity;
         sim.add(new double[]{h, y});
      }

      double[] end = sim.get(sim.size() - 1);
      double range = Math.max(0.01, end[0]);
      // 凸起（相对起点 → 落点连线）的最大值：按 凸起 / 射程 的比例换算到舞台里的射程，保留弓（平）/ 珍珠（高抛）的形状差别
      double bump = 0.0;
      for (double[] p : sim) {
         double chord = end[1] * (p[0] / range);
         bump = Math.max(bump, p[1] - chord);
      }

      double shown = Math.max(0.3, Math.min(1.1, bump / range * 1.85 * 2.5));
      float bumpK = bump <= 1.0E-4 ? 0.0F : (float)(shown / bump);
      float sx = -0.3F;
      float sz = 0.1F;
      float[][] out = new float[sim.size()][];
      for (int i = 0; i < sim.size(); i++) {
         double[] p = sim.get(i);
         float t = (float)Math.min(1.0, p[0] / range);
         double chord = end[1] * t;
         float yy = startY * (1.0F - t) + (float)(p[1] - chord) * bumpK;
         out[i] = new float[]{FxTicker.lerp(sx, LAND_X, t), Math.max(0.0F, yy), FxTicker.lerp(sz, LAND_Z, t)};
      }

      out[out.length - 1][1] = 0.0F;
      return out;
   }

   /** 演示珍珠在 t（0..1 飞行进度）时的位置。 */
   private static float[] pearlAt(float t) {
      float x = FxTicker.lerp(PEARL_FROM[0], PEARL_TO[0], t);
      float z = FxTicker.lerp(PEARL_FROM[2], PEARL_TO[2], t);
      float y = FxTicker.lerp(PEARL_FROM[1], PEARL_TO[1], t) + 4.0F * PEARL_ARC * t * (1.0F - t);
      return new float[]{x, y, z};
   }

   private static float[][] pearlPath(float from, float to, int n) {
      float[][] pts = new float[n + 1][];
      for (int i = 0; i <= n; i++) {
         pts[i] = pearlAt(FxTicker.lerp(from, to, (float)i / n));
      }

      return pts;
   }

   /** 飞行进度（0..1），不在飞行阶段时返回 -1；age = 本轮开始以来的秒数。 */
   private float flight() {
      float local = this.scene.seconds() % CYCLE;
      return local < FLIGHT ? local / FLIGHT : -1.0F;
   }

   private float cycleAge() {
      return this.scene.seconds() % CYCLE;
   }

   @Override
   protected void fx3d(Stage s) {
      int theme = 0xFF000000 | PreviewUtil.theme(0);
      boolean walls = this.throughWalls.get();
      // ---- 自己的弹道 ----
      float[][] own = this.ownPath();
      this.drawPath(own, theme, walls);
      this.drawImpact(own[own.length - 1], theme, walls, 0.32F);
      // ---- 演示珍珠 ----
      int pearl = 0xFF000000 | Trajectories.pearlColor().getRGB();
      float t = this.flight();
      if (t >= 0.0F && this.predict.get()) {
         float[][] rest = pearlPath(t, 1.0F, 28);
         if (rest.length >= 2) {
            this.drawPath(rest, pearl, walls);
         }

         this.drawImpact(PEARL_TO, pearl, walls, 0.32F);
      }

      if (this.trail.get()) {
         this.drawTrail(pearl);
      }

      if (t >= 0.0F) {
         float[] p = pearlAt(t);
         Fx3D.normalBlend();
         Fx3D.sprite(PEARL_TEX, p[0], p[1], p[2], 0.26F, 0xFFFFFFFF);
      }
   }

   /** 与模块 drawPath 同样的层次（Through Walls 透视淡线 + 宽光晕 + 中层 + 提亮细芯），线宽按舞台比例缩小。 */
   private void drawPath(float[][] pts, int c, boolean walls) {
      float[] arc = new float[pts.length];
      for (int i = 1; i < pts.length; i++) {
         float dx = pts[i][0] - pts[i - 1][0];
         float dy = pts[i][1] - pts[i - 1][1];
         float dz = pts[i][2] - pts[i - 1][2];
         arc[i] = arc[i - 1] + (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
      }

      float total = arc[arc.length - 1];
      Fx3D.normalBlend();
      if (walls) {
         Fx3D.depth(false);
         Fx3D.strip(pts, this.fade(c, 0.22F, arc, total), 0.75F);
         Fx3D.depth(true);
      }

      Fx3D.strip(pts, this.fade(c, 0.16F, arc, total), 3.0F);
      Fx3D.strip(pts, this.fade(c, 0.35F, arc, total), 1.5F);
      Fx3D.strip(pts, this.fade(brighten(c), 0.95F, arc, total), 0.7F);
   }

   /** 每个点的颜色：末端 0.25 格内微微收淡（游戏里是 0.6 格，舞台按比例缩短）。 */
   private int[] fade(int c, float alpha, float[] arc, float total) {
      int[] out = new int[arc.length];
      for (int i = 0; i < arc.length; i++) {
         float tail = Math.min(1.0F, (total - arc[i]) / 0.25F + 0.55F);
         out[i] = FxTicker.argb(c, alpha * tail);
      }

      return out;
   }

   /** 落点：贴地圆盘（中心 0.32 → 边缘 0）+ 外圈 + 扩散脉冲环（1.2s 一圈，0.35 → 1.35 倍）。 */
   private void drawImpact(float[] p, int c, boolean walls, float r) {
      float pulse = (System.currentTimeMillis() % 1200L) / 1200.0F;
      float y = p[1] + 0.012F;
      Fx3D.normalBlend();
      for (int pass = walls ? 0 : 1; pass < 2; pass++) {
         float a = pass == 0 ? 0.3F : 1.0F;
         Fx3D.depth(pass == 1);
         Fx3D.disc(p[0], y, p[2], r, FxTicker.argb(c, 0.32F * a), FxTicker.argb(c, 0.0F));
         Fx3D.strip(circle(p[0], y, p[2], r), new int[]{FxTicker.argb(c, 0.9F * a)}, 0.9F);
         float pa = 0.6F * a * (1.0F - pulse);
         if (pa > 0.01F) {
            Fx3D.strip(circle(p[0], y, p[2], r * (0.35F + pulse)), new int[]{FxTicker.argb(c, pa)}, 0.7F);
         }
      }

      Fx3D.depth(true);
   }

   private static float[][] circle(float x, float y, float z, float r) {
      float[][] pts = new float[49][];
      for (int i = 0; i <= 48; i++) {
         double a = Math.PI * 2.0 * i / 48.0;
         pts[i] = new float[]{x + (float)Math.cos(a) * r, y, z + (float)Math.sin(a) * r};
      }

      return pts;
   }

   /** 拖尾：取最近 650ms 内飞过的位置，按年龄平方淡出（宽淡 + 细亮两遍）；落地后剩下的部分照样淡完。 */
   private void drawTrail(int c) {
      float age = this.cycleAge();
      float head = Math.min(age, FLIGHT);
      float tail = Math.max(0.0F, age - TRAIL_LIFE);
      if (head - tail <= 0.01F || tail >= FLIGHT) {
         return;
      }

      int n = 20;
      float[][] pts = new float[n + 1][];
      float[] ages = new float[n + 1];
      for (int i = 0; i <= n; i++) {
         float at = FxTicker.lerp(tail, head, (float)i / n);
         pts[i] = pearlAt(at / FLIGHT);
         ages[i] = age - at;
      }

      Fx3D.normalBlend();
      for (int pass = 0; pass < 2; pass++) {
         int[] cols = new int[n + 1];
         for (int i = 0; i <= n; i++) {
            float k = 1.0F - Math.min(1.0F, ages[i] / TRAIL_LIFE);
            cols[i] = FxTicker.argb(c, (pass == 0 ? 0.18F : 0.8F) * k * k);
         }

         Fx3D.strip(pts, cols, pass == 0 ? 2.0F : 0.75F);
      }
   }

   @Override
   protected void overlay(Stage s) {
      float t = this.flight();
      // 标签是原生字体 / 圆角绘制，不吃卡片透明度：淡入完成后再画
      if (t < 0.0F || !this.thrower.get() || !s.solid()) {
         return;
      }

      LocalPlayer p = Minecraft.getInstance().player;
      float[] pos = pearlAt(t);
      float[] at = this.scene.project(pos[0], pos[1] + 0.3F, pos[2]);
      // 距离：舞台里 1 格按 6m 显示，随珍珠飞近变小
      float dist = (float)Math.sqrt(pos[0] * pos[0] + (pos[1] - 1.6F) * (pos[1] - 1.6F) + pos[2] * pos[2]) * 6.0F;
      s.scissor(s.x, s.y, s.w, s.h);
      try {
         PreviewUtil.inHud(s.gui, at[0], at[1], 0.9F, () -> this.traj.drawPreviewTag(p, 0.0F, 0.0F, dist));
      } finally {
         RenderUtil.stopGlScissor();
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      }
   }

   private static int brighten(int c) {
      Color k = new Color(c, true);
      return new Color(Math.min(255, k.getRed() + 60), Math.min(255, k.getGreen() + 60), Math.min(255, k.getBlue() + 60), k.getAlpha()).getRGB();
   }
}
