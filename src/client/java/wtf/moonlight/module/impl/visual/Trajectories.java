package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.OpenGlHelper;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.impl.visual.classic.ClassicProjectile;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.util.render.GLUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * 弹道预测：
 * - 手持弓 / 珍珠 / 雪球 / 鸡蛋 / 喷溅药水 / 经验瓶时画出自己的弹道（主题色，从手边淡入，带柔光），落点是贴在命中面上的圆形标记；
 * - 空中别人（和自己）扔出的弹射物：预测剩余弹道、可选拖尾，弹射物上方显示发射者（头像 + 名字 + 距离）。
 * 物理参数与原版 ThrowableItemProjectile / AbstractArrow 一致（重力在阻力之后减）。
 */
@ModuleInfo(
   name = "Trajectories",
   category = Categor.Visual
)
public class Trajectories extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Default", "Classic"}, "Default", this);
   private final BoolValue trail = new BoolValue("Trail", false, this, () -> this.mode.is("Default"));
   private final BoolValue predictTrajectory = new BoolValue("Predict Trajectory", true, this, () -> this.mode.is("Default"));
   private final BoolValue showThrower = new BoolValue("Show Thrower", true, this, () -> this.mode.is("Default"));
   private final BoolValue throughWalls = new BoolValue("Through Walls", true, this, () -> this.mode.is("Default"));
  // Classic Projectile：只画自己手里的弹道
   private final ClassicProjectile classic = new ClassicProjectile();

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre()) {
         this.classic.onPreMotion(event.getYaw(), event.getPitch());
      }
   }

   private static final Color PEARL = new Color(186, 104, 255);
   private static final Color ARROW = new Color(235, 235, 240);
   private static final Color OTHER = new Color(150, 210, 255);
   private static final Color HIT = new Color(255, 90, 90);
   private static final int MAX_TRAIL = 120;
  /** 拖尾每个点的寿命：越旧越淡，到时间就消失；弹射物落地 / 消失后剩下的部分照样按时间淡完 */
   private static final long TRAIL_LIFE = 650L;
  /** 未判定出发射者的标记（不再重复判定） */
   private static final Player UNKNOWN = null;

  /** 弹射物 id → 发射者；值为 null 表示判定过但没找到 */
   private final Map<Integer, Player> owners = new HashMap<>();
   private final Map<Integer, Trail> trails = new HashMap<>();
  /**
  * 已经撞上东西的投掷物 → 撞击点。雪球 / 鸡蛋 / 珍珠在服务器上撞到就消失，但客户端那份要等销毁包才删，
  * 这期间还按惯性往前飞一两 tick、钻进地里：撞上之后就不再预测、不再加拖尾，标签也停在撞击点。
  */
   private final Map<Integer, Vec3> landed = new HashMap<>();

   private static final class Trail {
  /** x, y, z, 加入时间（ms） */
      final ArrayDeque<double[]> points = new ArrayDeque<>();
      Color color;
   }
   private final List<Tag> tags = new ArrayList<>();
   private float tagScale = 1.0F;

   private static final class Tag {
      Player owner;
      String name;
      float x;
      float y;
      float distance;
      Color color;
   }

  /** 一次模拟的结果：相机相对坐标的折线 + 命中 */
   private static final class Path {
      final List<double[]> points = new ArrayList<>();
      HitResult hit;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.owners.clear();
      this.trails.clear();
      this.landed.clear();
      this.tags.clear();
   }

   @Override
   public void onDisable() {
      this.landed.clear();
      this.owners.clear();
      this.trails.clear();
      this.tags.clear();
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (this.mode.is("Classic")) {
         this.tags.clear();
         this.classic.onRender3D();
         return;
      }

      float pt = event.partialTicks();
      this.tags.clear();
      this.tagScale = 1.0F;
      this.renderOwnAim(pt);
      this.renderFlying(pt, event.scaledResolution().getScaleFactor());
      this.cleanup();
   }

  // ---- 自己的瞄准弹道 ----

   private void renderOwnAim(float pt) {
  // 静默切槽（AutoProjectile Silent 等）期间手里看到的还是原物品，按原物品判断，不画被 spoof 出来的投掷物弹道
      ItemStack held = SpoofSlotComponent.isSpoofing()
         ? mc.player.getInventory().getItem(SpoofSlotComponent.getSpoofedSlot())
         : mc.player.getMainHandItem();
      if (held == null) {
         return;
      }

      Item item = held.getItem();
      boolean bow = item instanceof BowItem;
      boolean splash = held.is(Items.SPLASH_POTION);
      boolean exp = item instanceof ExperienceBottleItem;
      if (!bow && !splash && !exp && !(item instanceof SnowballItem) && !(item instanceof EnderpearlItem) && !(item instanceof EggItem)) {
         return;
      }

      float velocity;
      float pitchOffset = 0.0F;
      double gravity;
      if (bow) {
  // 拉弓时按蓄力算，没拉时按满弓显示
         float power = 1.0F;
         if (mc.player.isUsingItem()) {
            float t = (held.getUseDuration(mc.player) - mc.player.getUseItemRemainingTicks()) / 20.0F;
            power = Math.min(1.0F, (t * t + t * 2.0F) / 3.0F);
            if (power < 0.1F) {
               return;
            }
         }

         velocity = power * 3.0F;
         gravity = 0.05;
      } else if (splash) {
         velocity = 0.5F;
         pitchOffset = -20.0F;
         gravity = 0.05;
      } else if (exp) {
         velocity = 0.7F;
         pitchOffset = -20.0F;
         gravity = 0.07;
      } else {
         velocity = 1.5F;
         gravity = 0.03;
      }

      float yaw = mc.player.yRotO + (mc.player.getYRot() - mc.player.yRotO) * pt;
      float pitch = mc.player.xRotO + (mc.player.getXRot() - mc.player.xRotO) * pt;
      double ex = mc.player.xOld + (mc.player.getX() - mc.player.xOld) * pt;
      double ey = mc.player.yOld + (mc.player.getY() - mc.player.yOld) * pt + mc.player.getEyeHeight();
      double ez = mc.player.zOld + (mc.player.getZ() - mc.player.zOld) * pt;
      float yr = yaw / 180.0F * (float)Math.PI;
      float pr = pitch / 180.0F * (float)Math.PI;
  // 原版生成位置：眼睛往右手方向偏 0.16、往下 0.1
      double x = ex - Mth.cos(yr) * 0.16F;
      double y = ey - 0.1;
      double z = ez - Mth.sin(yr) * 0.16F;
      double mx = -Mth.sin(yr) * Mth.cos(pr);
      double mz = Mth.cos(yr) * Mth.cos(pr);
      double my = -Mth.sin((pitch + pitchOffset) / 180.0F * (float)Math.PI);
      double len = Math.sqrt(mx * mx + my * my + mz * mz);
      mx = mx / len * velocity;
      my = my / len * velocity;
      mz = mz / len * velocity;
      Path path = this.simulate(x, y, z, mx, my, mz, gravity, 300, mc.player, null);
      Color color = new Color(this.getModule(Interface.class).color(0));
  // 第一人称时弹道起点贴着镜头，前一小段画出来是一大片：从手边淡入
      this.drawPath(path, color, mc.options.getCameraType() == CameraType.FIRST_PERSON ? 2.5 : 0.0);
      this.drawImpact(path, color);
   }

  // ---- 空中的弹射物 ----

   private void renderFlying(float pt, int scaleFactor) {
      boolean predict = this.predictTrajectory.get();
      boolean trailOn = this.trail.get();
      boolean throwerOn = this.showThrower.get();
      if (!predict && !trailOn && !throwerOn) {
         return;
      }

      double vx = Draw3D.cameraPos().x;
      double vy = Draw3D.cameraPos().y;
      double vz = Draw3D.cameraPos().z;
      AABB projectileRange = mc.player.getBoundingBox().inflate(128.0);
      for (Entity e : mc.level.getEntities(mc.player, projectileRange,
            candidate -> candidate instanceof ThrowableItemProjectile || candidate instanceof AbstractArrow)) {

  // 插在地上 / 停住的箭不算
         double speedSq = e.getDeltaMovement().x * e.getDeltaMovement().x + e.getDeltaMovement().y * e.getDeltaMovement().y + e.getDeltaMovement().z * e.getDeltaMovement().z;
         boolean flying = speedSq > 0.01 && !(e instanceof AbstractArrow && e.xo == e.getX() && e.yo == e.getY() && e.zo == e.getZ());
         Color color = e instanceof ThrownEnderpearl ? PEARL : e instanceof AbstractArrow ? ARROW : OTHER;
         double px = e.xOld + (e.getX() - e.xOld) * pt;
         double py = e.yOld + (e.getY() - e.yOld) * pt;
         double pz = e.zOld + (e.getZ() - e.zOld) * pt;
         if (e instanceof ThrowableItemProjectile) {
            Vec3 impact = this.landed.get(e.getId());
            if (impact == null) {
  // 本帧插值位置之前（上一 tick 位置 → 现在）有没有穿过方块
               impact = this.blockBetween(e.xOld, e.yOld, e.zOld, px, py, pz);
               if (impact != null) {
                  this.landed.put(e.getId(), impact);
                  Trail t = this.trails.get(e.getId());
                  if (trailOn && t != null) {
                     t.points.addLast(new double[]{impact.x, impact.y, impact.z, System.currentTimeMillis()});
                  }
               }
            }

            if (impact != null) {
  // 已撞上：只剩拖尾按时间淡掉
               continue;
            }
         }

         if (trailOn && flying) {
  // 只在飞行中加点；停下后不再加，已有的点按寿命自然淡掉
            Trail t = this.trails.computeIfAbsent(e.getId(), k -> new Trail());
            t.color = color;
            double[] last = t.points.peekLast();
            if (last == null || sq(last[0] - px, last[1] - py, last[2] - pz) > 0.0025) {
               t.points.addLast(new double[]{px, py, pz, System.currentTimeMillis()});
               if (t.points.size() > MAX_TRAIL) {
                  t.points.removeFirst();
               }
            }
         }

         if (!flying) {
            continue;
         }

         Player owner = this.ownerOf(e);
         if (predict) {
            double gravity = e instanceof AbstractArrow || e instanceof AbstractThrownPotion ? 0.05 : e instanceof ThrownExperienceBottle ? 0.07 : 0.03;
            Path path = this.simulate(px, py, pz, e.getDeltaMovement().x, e.getDeltaMovement().y, e.getDeltaMovement().z, gravity, 200, e, owner);
            path.points.add(0, new double[]{px - vx, py - vy, pz - vz});
            this.drawPath(path, color, 0.0);
            this.drawImpact(path, path.hit instanceof EntityHitResult entityHit && entityHit.getEntity() == mc.player ? HIT : color);
         }

         if (throwerOn && owner != null && owner != mc.player) {
            float[] p = GLUtil.project2D((float)(px - vx), (float)(py - vy + 0.45), (float)(pz - vz), scaleFactor);
            if (p != null && p[2] >= 0.0F && p[2] < 1.0F) {
               Tag tag = new Tag();
               tag.owner = owner;
               tag.name = ChatFormatting.stripFormatting(owner.getName().getString());
               tag.x = p[0];
               tag.y = p[1];
               tag.distance = (float)Math.sqrt(sq(px - vx, py - vy, pz - vz));
               tag.color = color;
               this.tags.add(tag);
            }
         }
      }

      if (trailOn) {
  // 拖尾与实体解耦：落地、消失之后剩下的那段也画，按寿命淡完再删
         long now = System.currentTimeMillis();
         Iterator<Trail> it = this.trails.values().iterator();
         while (it.hasNext()) {
            Trail t = it.next();
            while (!t.points.isEmpty() && now - (long)t.points.peekFirst()[3] > TRAIL_LIFE) {
               t.points.removeFirst();
            }

            if (t.points.isEmpty()) {
               it.remove();
            } else {
               this.drawTrail(t, now, vx, vy, vz);
            }
         }
      } else {
         this.trails.clear();
      }
   }

  /**
  * 发射者。箭的 shootingEntity 由生成包带着；投掷物（珍珠等）客户端不知道是谁扔的，
  * 第一次看到时按"谁的眼睛离它最近、而且它正好在那人视线前方"推断，结果缓存。
  */
   private Player ownerOf(Entity e) {
      if (e instanceof AbstractArrow arrow && arrow.getOwner() instanceof Player p) {
         return p;
      }

      int id = e.getId();
      if (this.owners.containsKey(id)) {
         return this.owners.get(id);
      }

      Player best = UNKNOWN;
      double bestScore = Double.MAX_VALUE;
      for (Player p : mc.level.players()) {
         if (!p.isAlive()) {
            continue;
         }

  // 自己手里没有能扔的东西就不可能是自己扔的（别人贴脸扔珍珠时不误判成自己）
         if (p == mc.player && !holdingThrowable()) {
            continue;
         }

         double ex = p.getX();
         double ey = p.getY() + p.getEyeHeight();
         double ez = p.getZ();
         double dx = e.getX() - ex;
         double dy = e.getY() - ey;
         double dz = e.getZ() - ez;
         double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
  // 刚生成时离眼睛约 0.2 格，再加上一两 tick 的飞行
         if (dist > 4.5) {
            continue;
         }

         float yaw = (p == mc.player ? p.getYRot() : p.yHeadRot) / 180.0F * (float)Math.PI;
         float pitch = p.getXRot() / 180.0F * (float)Math.PI;
         double lx = -Mth.sin(yaw) * Mth.cos(pitch);
         double ly = -Mth.sin(pitch);
         double lz = Mth.cos(yaw) * Mth.cos(pitch);
         double along = dx * lx + dy * ly + dz * lz;
         if (along < -0.6) {
            continue;
         }

  // 偏离视线的距离为主（药水向上抬 20°，横向偏差仍然小），离得近的优先
         double perp = Math.sqrt(Math.max(0.0, dist * dist - along * along));
         double score = perp + dist * 0.25;
         if (score < bestScore) {
            bestScore = score;
            best = p;
         }
      }

      this.owners.put(id, best);
      return best;
   }

   private Vec3 blockBetween(double x0, double y0, double z0, double x1, double y1, double z1) {
      if (sq(x1 - x0, y1 - y0, z1 - z0) < 1.0E-8) {
         return null;
      }

      HitResult hit = mc.level.clip(new ClipContext(new Vec3(x0, y0, z0), new Vec3(x1, y1, z1), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
      return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
   }

   private void cleanup() {
      this.landed.keySet().removeIf(id -> mc.level.getEntity(id) == null);
      Iterator<Map.Entry<Integer, Player>> it = this.owners.entrySet().iterator();
      while (it.hasNext()) {
         Entity e = mc.level.getEntity(it.next().getKey());
         if (e == null || e.isRemoved()) {
            it.remove();
         }
      }
   }

  // ---- 模拟 ----

  /** 世界坐标起点，返回相机相对坐标的折线（不含起点）。ignore 为发射者 / 弹射物本身，不参与实体碰撞。 */
   private Path simulate(double x, double y, double z, double mx, double my, double mz, double gravity, int maxSteps, Entity ignore, Entity owner) {
      Path path = new Path();
      double vx = Draw3D.cameraPos().x;
      double vy = Draw3D.cameraPos().y;
      double vz = Draw3D.cameraPos().z;
      if (ignore == mc.player) {
         path.points.add(new double[]{x - vx, y - vy, z - vz});
      }

      for (int i = 0; i < maxSteps && y > -64.0; i++) {
         Vec3 from = new Vec3(x, y, z);
         Vec3 to = new Vec3(x + mx, y + my, z + mz);
         HitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ignore));
         if (hit.getType() != HitResult.Type.MISS) {
            to = hit.getLocation();
         } else {
            hit = null;
         }

         HitResult ent = this.entityHit(from, to, ignore, owner);
         if (ent != null) {
            hit = ent;
            to = ent.getLocation();
         }

         if (hit != null) {
            path.points.add(new double[]{to.x - vx, to.y - vy, to.z - vz});
            path.hit = hit;
            return path;
         }

         x += mx;
         y += my;
         z += mz;
  // 原版：先乘阻力（水中 0.8），再减重力
         float drag = mc.level.containsAnyLiquid(new AABB(x - 0.125, y - 0.125, z - 0.125, x + 0.125, y + 0.125, z + 0.125)) ? 0.8F : 0.99F;
         mx *= drag;
         my *= drag;
         mz *= drag;
         my -= gravity;
         path.points.add(new double[]{x - vx, y - vy, z - vz});
      }

      return path;
   }

   private HitResult entityHit(Vec3 from, Vec3 to, Entity ignore, Entity owner) {
  // 客户端的投掷物不知道 thrower，用推断出的发射者代替（刚扔出时不会判成打中他自己）
      Entity shooter = owner != null ? owner : ignore instanceof ThrowableItemProjectile t ? t.getOwner() : ignore instanceof AbstractArrow a ? a.getOwner() : null;
      HitResult best = null;
      double bestDist = Double.MAX_VALUE;
      AABB swept = new AABB(
            Math.min(from.x, to.x), Math.min(from.y, to.y), Math.min(from.z, to.z),
            Math.max(from.x, to.x), Math.max(from.y, to.y), Math.max(from.z, to.z)
      ).inflate(0.3);
      for (Entity e : mc.level.getEntities(ignore, swept,
            candidate -> candidate instanceof LivingEntity living && living.canBeHitByProjectile() && living.isAlive())) {
         if (e == shooter) {
            continue;
         }

  // 自己扔的东西不会打到自己（预测别人的弹射物时自己算目标）
         if (ignore == mc.player && e == mc.player) {
            continue;
         }

         AABB bb = e.getBoundingBox().inflate(0.3, 0.3, 0.3);
         Vec3 m = bb.clip(from, to).orElse(null);
         if (m != null) {
            double d = from.distanceToSqr(m);
            if (d < bestDist) {
               bestDist = d;
               best = new EntityHitResult(e, m);
            }
         }
      }

      return best;
   }

  // ---- 绘制 ----

   private static void begin3D() {
      GlStateManager.pushMatrix();
      GlStateManager.disableTexture2D();
      GlStateManager.disableLighting();
      GlStateManager.disableCull();
      GlStateManager.enableBlend();
      GlStateManager.disableAlpha();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.shadeModel(GL11.GL_SMOOTH);
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GL11.glHint(GL11.GL_LINE_SMOOTH_HINT, GL11.GL_NICEST);
   }

   private static void end3D() {
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
      GL11.glLineWidth(1.0F);
      GlStateManager.shadeModel(GL11.GL_FLAT);
      GlStateManager.depthMask(true);
      GlStateManager.enableDepth();
      Draw3D.depthTest(false);
      GlStateManager.enableAlpha();
      GlStateManager.enableCull();
      GlStateManager.enableTexture2D();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.resetColor();
      GlStateManager.popMatrix();
   }

  /**
  * 弹道线：被挡住的部分淡淡地透出来（Through Walls），可见部分一层宽柔光 + 一条细实线。
  * fadeIn 为起点处淡入的长度（格），尾端也略微收淡。
  */
   private void drawPath(Path path, Color c, double fadeIn) {
      List<double[]> pts = path.points;
      if (pts.size() < 2) {
         return;
      }

  // 累计弧长，用来算淡入淡出
      double[] arc = new double[pts.size()];
      for (int i = 1; i < pts.size(); i++) {
         double[] a = pts.get(i - 1);
         double[] b = pts.get(i);
         arc[i] = arc[i - 1] + Math.sqrt(sq(b[0] - a[0], b[1] - a[1], b[2] - a[2]));
      }

      double total = arc[arc.length - 1];
      begin3D();
      GlStateManager.depthMask(false);
      if (this.throughWalls.get()) {
         GlStateManager.disableDepth();
         Draw3D.depthTest(false);
         this.strip(pts, arc, total, fadeIn, c, 0.22F, 1.5F);
         GlStateManager.enableDepth();
      }

      Draw3D.depthTest(true);
      this.strip(pts, arc, total, fadeIn, c, 0.16F, 6.0F);
      this.strip(pts, arc, total, fadeIn, c, 0.35F, 3.0F);
      this.strip(pts, arc, total, fadeIn, brighten(c), 0.95F, 1.4F);
      end3D();
   }

   private void strip(List<double[]> pts, double[] arc, double total, double fadeIn, Color c, float alpha, float width) {
      float r = c.getRed() / 255.0F;
      float g = c.getGreen() / 255.0F;
      float b = c.getBlue() / 255.0F;
      GL11.glLineWidth(width);
      GL11.glBegin(GL11.GL_LINE_STRIP);
      for (int i = 0; i < pts.size(); i++) {
         double[] p = pts.get(i);
         float k = 1.0F;
         if (fadeIn > 0.0) {
            k = (float)Math.min(1.0, arc[i] / fadeIn);
            k = k * k;
         }

  // 末端 0.6 格内微微收淡，落点由标记接上
         float tail = (float)Math.min(1.0, (total - arc[i]) / 0.6 + 0.55);
         GL11.glColor4f(r, g, b, alpha * k * tail);
         GL11.glVertex3d(p[0], p[1], p[2]);
      }

      GL11.glEnd();
   }

   private void drawTrail(Trail t, long now, double vx, double vy, double vz) {
      if (t.points.size() < 2) {
         return;
      }

      Color c = t.color;
      float r = c.getRed() / 255.0F;
      float g = c.getGreen() / 255.0F;
      float b = c.getBlue() / 255.0F;
      begin3D();
      GlStateManager.depthMask(false);
      Draw3D.depthTest(true);
      for (int pass = 0; pass < 2; pass++) {
         GL11.glLineWidth(pass == 0 ? 4.0F : 1.5F);
         GL11.glBegin(GL11.GL_LINE_STRIP);
         for (double[] p : t.points) {
  // 按点的年龄淡出（新 → 旧 = 亮 → 透明），平方让尾巴收得更柔
            float k = 1.0F - Math.min(1.0F, (now - (long)p[3]) / (float)TRAIL_LIFE);
            GL11.glColor4f(r, g, b, (pass == 0 ? 0.18F : 0.8F) * k * k);
            GL11.glVertex3d(p[0] - vx, p[1] - vy, p[2] - vz);
         }

         GL11.glEnd();
      }

      end3D();
   }

  /** 落点：贴在命中面上的圆（中心实、边缘淡）+ 一圈向外扩散的环；打到实体时再框出实体。 */
   private void drawImpact(Path path, Color c) {
      HitResult hit = path.hit;
      if (hit == null || hit.getLocation() == null) {
         return;
      }

      double vx = Draw3D.cameraPos().x;
      double vy = Draw3D.cameraPos().y;
      double vz = Draw3D.cameraPos().z;
      double hx = hit.getLocation().x - vx;
      double hy = hit.getLocation().y - vy;
      double hz = hit.getLocation().z - vz;
      double nx = 0.0;
      double ny = 1.0;
      double nz = 0.0;
      Entity hitEntity = hit instanceof EntityHitResult entityHit ? entityHit.getEntity() : null;
      boolean entity = hitEntity != null;
      if (entity) {
         c = HIT;
  // 实体：圆画在它脚下
         AABB bb = hitEntity.getBoundingBox();
         hx = (bb.minX + bb.maxX) / 2.0 - vx;
         hy = bb.minY - vy;
         hz = (bb.minZ + bb.maxZ) / 2.0 - vz;
      } else if (hit instanceof BlockHitResult blockHit) {
         nx = blockHit.getDirection().getStepX();
         ny = blockHit.getDirection().getStepY();
         nz = blockHit.getDirection().getStepZ();
      }

  // 面内的两个正交方向
      double ux;
      double uy;
      double uz;
      if (Math.abs(ny) > 0.5) {
         ux = 1.0;
         uy = 0.0;
         uz = 0.0;
      } else {
         ux = 0.0;
         uy = 1.0;
         uz = 0.0;
      }

      double wx = ny * uz - nz * uy;
      double wy = nz * ux - nx * uz;
      double wz = nx * uy - ny * ux;
      ux = wy * nz - wz * ny;
      uy = wz * nx - wx * nz;
      uz = wx * ny - wy * nx;
      double ox = hx + nx * 0.012;
      double oy = hy + ny * 0.012;
      double oz = hz + nz * 0.012;
      double radius = entity ? Math.max(0.45, hitEntity.getBbWidth() * 0.75) : 0.32;
      float pulse = (System.currentTimeMillis() % 1200L) / 1200.0F;
      begin3D();
      GlStateManager.depthMask(false);
      for (int pass = this.throughWalls.get() ? 0 : 1; pass < 2; pass++) {
         float a = pass == 0 ? 0.3F : 1.0F;
         if (pass == 0) {
            GlStateManager.disableDepth();
            Draw3D.depthTest(false);
         } else {
            GlStateManager.enableDepth();
            Draw3D.depthTest(true);
         }

         disc(ox, oy, oz, ux, uy, uz, wx, wy, wz, radius, c, 0.32F * a, 0.0F);
         ring(ox, oy, oz, ux, uy, uz, wx, wy, wz, radius, c, 0.9F * a, 1.8F);
  // 扩散环：从中心长到 1.35 倍，越大越淡
         ring(ox, oy, oz, ux, uy, uz, wx, wy, wz, radius * (0.35 + pulse), c, 0.6F * a * (1.0F - pulse), 1.4F);
         if (entity) {
            AABB bb = hitEntity.getBoundingBox().inflate(0.05, 0.05, 0.05);
            Draw3D.outlineBox(bb, 1.6F, new Color(c.getRed(), c.getGreen(), c.getBlue(), (int)(0.8F * a * 255.0F)).getRGB());
         }
      }

      end3D();
   }

   private static void disc(double ox, double oy, double oz, double ux, double uy, double uz, double wx, double wy, double wz, double r, Color c, float alpha, float edgeAlpha) {
      float cr = c.getRed() / 255.0F;
      float cg = c.getGreen() / 255.0F;
      float cb = c.getBlue() / 255.0F;
      GL11.glBegin(GL11.GL_TRIANGLE_FAN);
      GL11.glColor4f(cr, cg, cb, alpha);
      GL11.glVertex3d(ox, oy, oz);
      GL11.glColor4f(cr, cg, cb, edgeAlpha);
      for (int i = 0; i <= 48; i++) {
         double t = Math.PI * 2.0 * i / 48.0;
         double cos = Math.cos(t) * r;
         double sin = Math.sin(t) * r;
         GL11.glVertex3d(ox + ux * cos + wx * sin, oy + uy * cos + wy * sin, oz + uz * cos + wz * sin);
      }

      GL11.glEnd();
   }

   private static void ring(double ox, double oy, double oz, double ux, double uy, double uz, double wx, double wy, double wz, double r, Color c, float alpha, float width) {
      if (alpha <= 0.01F) {
         return;
      }

      GL11.glLineWidth(width);
      GL11.glColor4f(c.getRed() / 255.0F, c.getGreen() / 255.0F, c.getBlue() / 255.0F, alpha);
      GL11.glBegin(GL11.GL_LINE_LOOP);
      for (int i = 0; i < 48; i++) {
         double t = Math.PI * 2.0 * i / 48.0;
         double cos = Math.cos(t) * r;
         double sin = Math.sin(t) * r;
         GL11.glVertex3d(ox + ux * cos + wx * sin, oy + uy * cos + wy * sin, oz + uz * cos + wz * sin);
      }

      GL11.glEnd();
   }

  // ---- 发射者标签 ----

  /** 弹射物上方的小胶囊：头像 + 名字 + 距离，左侧一个弹射物颜色的小点。 */
   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.tags.isEmpty()) {
         return;
      }

      for (Tag tag : this.tags) {
         this.drawTag(tag);
      }

      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /** ClickGUI 预览用：在 HUD 坐标 (x, y) 处画一个珍珠的发射者标签（与游戏内同一套绘制）。 */
   public void drawPreviewTag(Player owner, float x, float y, float distance) {
      Tag tag = new Tag();
      tag.owner = owner;
      tag.name = ChatFormatting.stripFormatting(owner.getName().getString());
      tag.x = x;
      tag.y = y;
      tag.distance = distance;
      tag.color = PEARL;
      this.drawTag(tag);
      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /** 珍珠的弹道 / 标签颜色（预览用）。 */
   public static Color pearlColor() {
      return PEARL;
   }

   private void drawTag(Tag tag) {
      FontRenderer name = Fonts.interSemiBold.get(14.0F);
      FontRenderer info = Fonts.interMedium.get(12.0F);
  // 远处缩小一点，最小 0.7
      float s = Math.max(0.7F, Math.min(1.0F, 1.15F - tag.distance / 80.0F));
      String dist = Math.round(tag.distance) + "m";
      float head = 11.0F;
      float pad = 3.0F;
      float h = head + pad * 2.0F;
      float w = pad + head + 4.0F + name.getStringWidth(tag.name) + 4.0F + info.getStringWidth(dist) + pad + 3.0F;
      GlStateManager.pushMatrix();
      GlStateManager.translate(tag.x, tag.y, 0.0F);
      GlStateManager.scale(s, s, 1.0F);
      float x = -w / 2.0F;
      float y = -h - 4.0F;
      RoundedUtil.drawRound(x, y, w, h, h / 2.0F, new Color(12, 14, 20, 175));
  // 颜色点：区分珍珠 / 箭 / 其他
      RoundedUtil.drawRound(x + w - pad - 3.0F, y + h / 2.0F - 1.5F, 3.0F, 3.0F, 1.5F, tag.color);
      this.drawHead(tag.owner, x + pad, y + pad, head);
      float tx = x + pad + head + 4.0F;
      float ty = y + h / 2.0F - name.getHeight() / 2.0F + 1.0F;
      name.drawString(tag.name, tx, ty, 0xFFF2F3F7);
      info.drawString(dist, tx + name.getStringWidth(tag.name) + 4.0F, ty + 0.5F, 0x99FFFFFF);
      GlStateManager.popMatrix();
   }

   private void drawHead(Player player, float x, float y, float size) {
      if (!(player instanceof AbstractClientPlayer client)) {
         return;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.disableAlpha();
      OpenGlHelper.glBlendFunc(770, 771, 1, 0);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      RenderUtil.bindHeadTexture(client.getSkin().body().texturePath());
      Gui.drawScaledCustomSizeModalRect(x, y, 8.0F, 8.0F, 8, 8, size, size, 64.0F, 64.0F);
      if (player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.HAT)) {
         Gui.drawScaledCustomSizeModalRect(x, y, 40.0F, 8.0F, 8, 8, size, size, 64.0F, 64.0F);
      }

      GlStateManager.enableAlpha();
   }

  // ---- 工具 ----

   private static boolean holdingThrowable() {
      ItemStack held = mc.player.getMainHandItem();
      if (held == null) {
         return false;
      }

      Item item = held.getItem();
      return item instanceof BowItem || item instanceof EnderpearlItem || item instanceof SnowballItem || item instanceof EggItem
         || InventoryUtil.isPotion(held) || item instanceof ExperienceBottleItem;
   }

   private static double sq(double x, double y, double z) {
      return x * x + y * y + z * z;
   }

   private static Color brighten(Color c) {
      return new Color(Math.min(255, c.getRed() + 60), Math.min(255, c.getGreen() + 60), Math.min(255, c.getBlue() + 60));
   }
}
