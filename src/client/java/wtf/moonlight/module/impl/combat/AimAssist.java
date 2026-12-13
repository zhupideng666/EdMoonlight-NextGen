package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.component.FreeLookComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.projectile.MinecraftMovementEnvironment;
import wtf.moonlight.module.impl.combat.projectile.MotionTracker;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementPredictor;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePhysics;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePredictor;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.WorldUtil;
import wtf.moonlight.util.player.RotationUtil;

/**
 * 瞄准辅助：准星真的会动（改玩家视角，不是 KillAura 那种静默转头），只转头不攻击。
 * 转头是连续平滑的锁定：拉向落点 + 跟随目标角速度，经一阶平滑后逐帧输出；拉力快慢、轨迹弯曲、跟随量、
 * 落点位置都带低频随机起伏，转动时带一点手抖；换目标先有短反应时间。
 * 输出走 Entity.setAngles（和原版鼠标同一条路径、同一个灵敏度步长）。准星只要还在碰撞箱里就只跟随、不回正；出箱立刻全力拉回；
 * 出箱后拉回到 Aim Zone 里才停（滞回，不在箱边反复进出抖）；玩家往外拉时按速度平滑让出（最多到 20%），
 * 自己往目标拉时只补差额；快速往外甩或别的模块持有静默转头时完全让出。
 */
@ModuleInfo(
   name = "AimAssist",
   category = Categor.Combat
)
public class AimAssist extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   private final BoolValue onlyClick = new BoolValue("Only Click", true, this);
   private final BoolValue onlyWeapon = new BoolValue("Only Weapon", false, this);
   private final SliderValue switchDelay = new SliderValue("Switch Delay", 300.0F, 0.0F, 1000.0F, 25.0F, this);

  // ---- Targeting ----
   private final LabelValue groupTargeting = this.group("Targeting");
   private final MultiBoolValue targetOption = new MultiBoolValue(
      "Targets",
      Arrays.asList(new BoolValue("Players", true), new BoolValue("Mobs", false), new BoolValue("Animals", false), new BoolValue("Invisible", false)),
      this
   );
   private final MultiBoolValue filter = new MultiBoolValue("Filter", Arrays.asList(new BoolValue("Teams", true), new BoolValue("Friends", true)), this);
   private final BoolValue throughWalls = new BoolValue("Through Walls", false, this);
   private final BoolValue lowestHealth = new BoolValue("Prefer Low Health", false, this);
   private final SliderValue range = new SliderValue("Range", 4.5F, 2.0F, 8.0F, 0.1F, this);
   private final SliderValue fov = new SliderValue("FOV", 60.0F, 5.0F, 180.0F, 1.0F, this);

  // ---- Rotations ----
   private final LabelValue groupRotations = this.group("Rotations");
   private final BoolValue vertical = new BoolValue("Vertical", true, this);
   private final SliderValue verticalStrength = new SliderValue("Vertical Strength", 0.5F, 0.0F, 1.0F, 0.05F, this, this.vertical::get);
  /** 拉向落点的力度：误差每秒被消掉的比例（4~30 /s）。 */
   private final SliderValue pull = new SliderValue("Pull", 0.55F, 0.0F, 1.0F, 0.05F, this);
  /** 跟随目标角速度的比例：1 = 目标横移时准星同速跟住。 */
   private final SliderValue lock = new SliderValue("Lock", 0.85F, 0.0F, 1.0F, 0.05F, this);
  /** 速度变化的平滑程度：越大起停越柔。 */
   private final SliderValue smoothness = new SliderValue("Smoothness", 0.5F, 0.0F, 1.0F, 0.05F, this);
  /** 转动速度上限（度/秒）。 */
   private final SliderValue maxSpeed = new SliderValue("Max Speed", 360.0F, 30.0F, 1080.0F, 10.0F, this);
  /** 落点只在碰撞箱中间这一部分里挑（比例）；判定"准星在不在人身上"一律用完整碰撞箱。 */
   private final SliderValue freeZone = new SliderValue("Aim Zone", 0.6F, 0.2F, 1.0F, 0.05F, this);
  /** 往远离目标方向甩鼠标超过这个速度（度/tick）才放手，正常跟枪、微调都不影响吸附。 */
   private final SliderValue flickRelease = new SliderValue("Flick Release", 12.0F, 3.0F, 40.0F, 0.5F, this);

  // ---- Prediction ----
   private final LabelValue groupPrediction = this.group("Prediction");
  /** 0 = 不预测；1 tick ≈ 50ms，超过 2 基本就领先过头了。 */
   private final SliderValue predictTicks = new SliderValue("Predict Ticks", 1.0F, 0.0F, 3.0F, 0.25F, this);
   private final BoolValue projectileAim = new BoolValue("Projectile Aim", true, this);
   private final SliderValue minPredictConfidence = new SliderValue(
      "Min Predict Confidence", 0.6F, 0.1F, 0.95F, 0.05F, this, this.projectileAim::get
   );
   private final BoolValue enemyPearls = new BoolValue("Enemy Pearls", false, this);
   private final SliderValue pearlRange = new SliderValue("Pearl Range", 16.0F, 4.0F, 32.0F, 1.0F, this, this.enemyPearls::get);

  // ---- Advanced ----
   private final LabelValue groupAdvanced = this.group("Advanced");
  /** 换目标后多久才开始动（毫秒，±30% 随机）。 */
   private final SliderValue reaction = new SliderValue("Reaction Time", 70.0F, 0.0F, 300.0F, 10.0F, this);
  /** 拉力快慢 / 轨迹弯曲 / 跟随量 / 落点漂移的起伏程度（都是低频、连续的）。 */
   private final SliderValue randomness = new SliderValue("Randomness", 0.6F, 0.0F, 1.0F, 0.05F, this);
  /** 手抖幅度（度），只在模块自己在转时出现。 */
   private final SliderValue jitter = new SliderValue("Jitter", 0.06F, 0.0F, 0.4F, 0.01F, this);

   private final TimerUtil switchTimer = new TimerUtil();
   private final Random random = new Random();
  /** 珍珠 id → {落点 x, y, z}；不是敌人扔的记为 null。 */
   private final Map<Integer, double[]> pearls = new HashMap<>();
   private LivingEntity target;
   private boolean active;
   private long lastClickMs;
  /** 上次拿着方块按右键（放方块）的时间。 */
   private long lastPlaceMs;
   private long lastFrameNs;
  // 目标水平速度（格/tick，EMA）
   private Entity velEntity;
   private double velX;
   private double velZ;
  // 近战玩家提前量每 tick 模拟一次，渲染帧只复用水平位移。
   private Player movementLeadEntity;
   private Vec3 tickMovementLead = Vec3.ZERO;
  // 本 tick 缓存的弹射物 / 珍珠引导视角（每 tick 算一次，太贵不逐帧算）
   private float[] tickAim;
   private double tickAimConfidence;
   private double tickAimTolerance;
   private double[] pearlLanding;
  // 玩家输入检测与亚步长余量
   private float lastYaw = Float.NaN;
   private float lastPitch = Float.NaN;
   private double awaySpeed;
  /** 玩家鼠标朝目标方向的速度（度/秒，EMA）：已经在自己拉了，模块只补差额。 */
   private double towardSpeed;
  /** 回拉滞回：出了完整碰撞箱开始拉，拉进 Aim Zone 才停，不在箱子边上反复进出抖。 */
   private boolean pulling;
   private double releaseTimer;
   private double restYaw;
   private double restPitch;
  // 锁定状态：当前目标、实际角速度（度/秒）、目标角速度估计、反应计时、噪声时钟
   private Object lockKey;
   private double vYaw;
   private double vPitch;
   private double ffYaw;
   private double ffPitch;
   private float lastCenterYaw = Float.NaN;
   private float lastCenterPitch;
   private double reactTimer;
   private double clock;
   private final double[] noiseFreq = new double[7];
   private final double[] noisePhase = new double[7];
  // 有效区里的落点（0~1，横向 / 竖向），随时间慢慢漂
   private double aimU = 0.5;
   private double aimV = 0.55;

  /** Current lock target (HitFlick draws its arrow on it). */
   public LivingEntity getTarget() {
      return this.target;
   }

   @Override
   public void onEnable() {
      this.reset();
  // 每次开启换一组起伏频率/相位：同一组正弦一直用下去，长时间的转头序列会出现固定周期
      this.seedNoise();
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
      this.target = null;
      this.active = false;
      this.velEntity = null;
      this.velX = this.velZ = 0.0;
      this.clearMovementLead();
      this.tickAim = null;
      this.pearlLanding = null;
      this.lastYaw = this.lastPitch = Float.NaN;
      this.awaySpeed = 0.0;
      this.towardSpeed = 0.0;
      this.pulling = false;
      this.releaseTimer = 0.0;
      this.restYaw = this.restPitch = 0.0;
      this.lockKey = null;
      this.vYaw = this.vPitch = 0.0;
      this.reactTimer = 0.0;
      this.lastFrameNs = 0L;
      this.pearls.clear();
   }

  // ---- 每 tick：门控 / 选目标 / 速度 / 预测 ----

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.clearMovementLead();
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (mc.options.keyAttack.isDown()) {
         this.lastClickMs = System.currentTimeMillis();
      }

      if (mc.options.keyUse.isDown() && this.holdingBlock()) {
         this.lastPlaceMs = System.currentTimeMillis();
      }

      this.trackPearls();
      this.active = this.canAssist();
      this.tickAim = null;
      this.pearlLanding = null;
      if (!this.active) {
         this.target = null;
         return;
      }

      this.pearlLanding = this.pickPearl();
      if (this.pearlLanding != null) {
         return;
      }

      this.selectTarget();
      if (this.target == null) {
         return;
      }

      this.updateVelocity(this.target);
      this.updateMovementLead(this.target);
      this.updateProjectileAim(this.target);
   }

  /** 用渲染位置的 tick 差估速度，EMA 平滑；只取水平分量（跳跃落地抖动会让竖直预测更糟）。 */
   private void updateVelocity(Entity t) {
      double vx = t.getX() - t.xOld;
      double vz = t.getZ() - t.zOld;
      if (t != this.velEntity) {
         this.velEntity = t;
         this.velX = vx;
         this.velZ = vz;
      } else {
         this.velX += (vx - this.velX) * 0.5;
         this.velZ += (vz - this.velZ) * 0.5;
      }
   }

   private void clearMovementLead() {
      this.movementLeadEntity = null;
      this.tickMovementLead = Vec3.ZERO;
   }

   private void updateMovementLead(LivingEntity target) {
      if (!(target instanceof Player player)) {
         return;
      }
      this.movementLeadEntity = player;
      MotionTracker.INSTANCE.tick();
      MotionTracker.Track track = MotionTracker.INSTANCE.get(player);
      double horizon = this.predictTicks.getValue();
      if (track == null || track.size() < 2 || horizon <= 0.0) {
         return;
      }

      MinecraftMovementEnvironment environment = new MinecraftMovementEnvironment(player);
      PlayerMovementSimulation simulation = PlayerMovementPredictor.forPlayer(player, track, 3, environment);
      double age = track.positionAgeTicks > 0 && track.positionAgeTicks <= 3 ? track.positionAgeTicks : 0.0;
      PlayerMovementSimulation.Vector from = simulation.stateAt(age).position();
      PlayerMovementSimulation.Vector to = simulation.stateAt(age + horizon).position();
      double sampleWeight = Math.min(1.0, track.quality(3) * 2.0) * environment.quality();
  // Use only the movement during the requested horizon, excluding sample age. Melee
  // clicks still target the local rendered box, so RTT and vertical lead are not added.
      this.tickMovementLead = new Vec3((to.x() - from.x()) * sampleWeight, 0.0, (to.z() - from.z()) * sampleWeight);
   }

   private void updateProjectileAim(LivingEntity t) {
      if (!this.projectileAim.get() || !(t instanceof Player p)) {
         return;
      }

      ItemStack held = mc.player.getMainHandItem();
      Item item = held == null ? null : held.getItem();
      double spd;
      double gravity;
      if (item instanceof SnowballItem || item instanceof EggItem) {
         spd = ProjectilePhysics.SPEED_THROWABLE;
         gravity = ProjectilePhysics.GRAVITY_THROWABLE;
      } else if (item instanceof BowItem && mc.player.isUsingItem()) {
         float ts = mc.player.getTicksUsingItem() / 20.0F;
         float power = Math.min(1.0F, (ts * ts + ts * 2.0F) / 3.0F);
         if (power < 0.2F) {
            return;
         }

         spd = power * ProjectilePhysics.SPEED_ARROW_FULL;
         gravity = ProjectilePhysics.GRAVITY_ARROW;
      } else {
         return;
      }

      ProjectilePredictor.Prediction pr = this.getModule(AutoProjectile.class).predictFor(p, spd, gravity);
      if (pr != null && pr.converged && pr.confidence >= this.minPredictConfidence.getValue()) {
         this.tickAim = new float[]{pr.yaw, Mth.clamp(pr.pitch, -90.0F, 90.0F)};
         this.tickAimConfidence = pr.confidence;
         double dist = Math.max(1.0, mc.player.distanceTo(p));
         this.tickAimTolerance = Math.max(0.5, Math.toDegrees(Math.atan(p.getBbWidth() * this.freeZone.getValue() * 0.5 / dist)));
      }
   }

  // ---- 每帧：算误差、限速、按鼠标步长叠加 ----

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      long now = System.nanoTime();
      double dt = this.lastFrameNs == 0L ? 0.0 : Math.min(0.1, (now - this.lastFrameNs) / 1.0E9);
      this.lastFrameNs = now;
      if (mc.player == null || mc.level == null) {
         return;
      }

  // 上一帧末到现在的视角变化 = 玩家鼠标（模块自己的增量在帧末记入基准，不算在内）
      float inYaw = Float.isNaN(this.lastYaw) ? 0.0F : Mth.wrapDegrees(mc.player.getYRot() - this.lastYaw);
      float inPitch = Float.isNaN(this.lastPitch) ? 0.0F : mc.player.getXRot() - this.lastPitch;
      this.releaseTimer = Math.max(0.0, this.releaseTimer - dt);
      if (this.active && dt > 0.0 && !this.isCanceledNow()) {
         this.applyFrame(event.partialTicks(), dt, inYaw, inPitch);
      } else {
  // 松开 / 让出后再次介入同一个目标也要重新反应
         this.restYaw = this.restPitch = 0.0;
         this.lockKey = null;
         this.vYaw = this.vPitch = 0.0;
         this.awaySpeed = this.towardSpeed = 0.0;
      }

      this.lastYaw = mc.player.getYRot();
      this.lastPitch = mc.player.getXRot();
   }

  /** tick 间也可能出现的让出条件（打开界面、别的模块接管）。 */
   private boolean isCanceledNow() {
      return mc.gui.screen() != null || RotationUtil.currentRotation != null;
   }

   private void applyFrame(float pt, double dt, float inYaw, float inPitch) {
      Object key = this.pearlLanding != null ? (Object)"pearl" : this.target;
      if (key == null) {
         return;
      }

  // 换目标（或珍珠）：速度清零、角速度重新估、先有一点反应时间
      if (key != this.lockKey) {
         this.lockKey = key;
         this.vYaw = this.vPitch = 0.0;
         this.ffYaw = this.ffPitch = 0.0;
         this.lastCenterYaw = Float.NaN;
         this.pulling = false;
         this.reactTimer = this.reaction.getValue() / 1000.0 * (0.7 + 0.6 * this.random.nextDouble());
      }

  // 落点在有效区里慢慢漂（0.15~0.4Hz），不是死盯一个点
      double rnd = this.randomness.getValue();
      this.aimU = 0.5 + 0.2 * rnd * this.noise(3, this.clock);
      this.aimV = 0.55 + 0.18 * rnd * this.noise(4, this.clock);
      AABB tb;
  // 跟随用的角速度只看插值位置（不含提前量）：提前量按 tick 更新、一 tick 跳一次，算进角速度会出 20Hz 的抖
      AABB cb;
      if (this.pearlLanding != null) {
         double[] l = this.pearlLanding;
         tb = new AABB(l[0] - 0.3, l[1], l[2] - 0.3, l[0] + 0.3, l[1] + 1.8, l[2] + 0.3);
         cb = tb;
      } else {
         float border = this.target.getPickRadius();
         tb = this.leadBox(this.target, pt).inflate(border);
         cb = this.interpBox(this.target, pt);
      }

      float[] aim;
      double fade;
      double conf;
      if (this.pearlLanding == null && this.tickAim != null) {
         aim = this.tickAim;
         conf = this.tickAimConfidence;
         double err = Math.hypot(Mth.wrapDegrees(aim[0] - mc.player.getYRot()), aim[1] - mc.player.getXRot());
         fade = err > this.tickAimTolerance ? 1.0 : 0.0;
      } else {
         double[] g = this.boxGuide(tb, pt);
         aim = new float[]{(float)g[0], (float)g[1]};
  // 滞回：出完整碰撞箱开始拉，进到 Aim Zone 才算拉完
         if (g[2] > 0.0) {
            this.pulling = true;
         } else if (g[3] > 0.0) {
            this.pulling = false;
         }

         fade = this.pulling ? 1.0 : 0.0;
         conf = this.pearlLanding != null ? 0.8 : 1.0;
      }

  // 目标相对自己眼睛的角速度（含自己走位），用来跟住移动的人
      Vec3 eye = mc.player.getEyePosition(pt);
      float[] c = RotationUtil.getRotations((cb.minX + cb.maxX) * 0.5, (cb.minY + cb.maxY) * 0.5, (cb.minZ + cb.maxZ) * 0.5, eye.x, eye.y, eye.z);
      if (!Float.isNaN(this.lastCenterYaw)) {
         double wy = Mth.wrapDegrees(c[0] - this.lastCenterYaw) / dt;
         double wp = (c[1] - this.lastCenterPitch) / dt;
         double a = 1.0 - Math.exp(-dt * 12.0);
         this.ffYaw += (Mth.clamp(wy, -720.0, 720.0) - this.ffYaw) * a;
         this.ffPitch += (Mth.clamp(wp, -360.0, 360.0) - this.ffPitch) * a;
      }

      this.lastCenterYaw = c[0];
      this.lastCenterPitch = c[1];
      double vs = this.vertical.get() ? this.verticalStrength.getValue() : 0.0;
      double eYaw = Mth.wrapDegrees(aim[0] - mc.player.getYRot());
      double ePitch = (aim[1] - mc.player.getXRot()) * vs;
      double err = Math.hypot(eYaw, ePitch);
  // 鼠标输入只看"远离目标"的那个分量：朝目标拉、横向跟枪、来回微调都照常吸附。
  // 只有持续快速往外甩（EMA 平滑掉单帧抖动）超过 Flick Release 才放手 0.25 秒，方便主动换目标。
      double dot = err > 1.0E-3 ? (inYaw * eYaw + inPitch * ePitch) / err : 0.0;
      double away = Math.max(0.0, -dot) / (dt * 20.0);
      double inA = 1.0 - Math.exp(-dt * 15.0);
      this.awaySpeed += (Math.min(away, 60.0) - this.awaySpeed) * inA;
      this.towardSpeed += (Math.min(Math.max(0.0, dot) / dt, 1080.0) - this.towardSpeed) * inA;
      double release = this.flickRelease.getValue();
      if (this.awaySpeed > release) {
         this.releaseTimer = 0.25;
      }

      if (this.releaseTimer > 0.0) {
         this.vYaw = this.vPitch = 0.0;
         this.restYaw = this.restPitch = 0.0;
         return;
      }

      if (this.reactTimer > 0.0) {
         this.reactTimer -= dt;
         return;
      }

  // 往外拉但没到甩的程度：按往外的速度平滑让出，最多让到 20%（以前最多一半，微调时像在跟模块抢鼠标）
      double x = Math.min(1.0, this.awaySpeed / release);
      double yield = 1.0 - 0.8 * x * x * (3.0 - 2.0 * x);
      double[] out = this.control(dt, eYaw, ePitch, this.ffYaw, this.ffPitch * vs, fade, conf * yield, this.towardSpeed);
  // 与 MouseHandler.turnPlayer 完全相同的 double 运算（含 0.6F/0.2F 的 float 常量、望远镜不乘 8），
  // 这样合在一起的转头增量和真鼠标落在同一个步长网格上，服务端算 GCD / 灵敏度对得上
      double ss = mc.options.sensitivity().get() * 0.6F + 0.2F;
      double sensMod = ss * ss * ss;
      double f1 = mc.options.getCameraType().isFirstPerson() && mc.player.isScoping() ? sensMod : sensMod * 8.0;
      double unit = (float)f1 * 0.15F;
  // 不足一个步长的部分留到下一帧，输出始终是整数个鼠标计数
      this.restYaw += out[0] / unit;
      this.restPitch += out[1] / unit;
      int cy = (int)Math.round(this.restYaw);
      int cp = (int)Math.round(this.restPitch);
      this.restYaw -= cy;
      this.restPitch -= cp;
      if (cy == 0 && cp == 0) {
         return;
      }

  // 与原版鼠标同一条路径：MouseHandler.turnPlayer -> Entity.turn(计数 × f1, 计数 × f1)，prevRotation 跟着平移，画面不跳。
  // 26.2 的 turn 是 xRot += dy × 0.15（1.8 setAngles 是减），所以 pitch 不能再取反，否则误差越修越大、一路低头到 90°
      mc.player.turn(cy * f1, cp * f1);
   }

  /**
  * 一帧的转动量（度）。目标速度 = 朝落点的拉力（Pull，准星在碰撞箱里为 0，出箱全力）+ 跟随目标角速度（Lock），
  * 再经一阶平滑（Smoothness）得到实际角速度，所以整体是连续平滑的；随机性全部是低频起伏
  * （拉力快慢、轨迹弯曲、跟随量），手抖只在自己在转时出现。
  */
   private double[] control(double dt, double eYaw, double ePitch, double ffY, double ffP, double fade, double k, double toward) {
      double t0 = this.clock;
      this.clock += dt;
      double t1 = this.clock;
      double rnd = this.randomness.getValue();
      boolean outside = fade > 0.0;
      double tYaw = 0.0;
      double tPitch = 0.0;
      double err = Math.hypot(eYaw, ePitch);
      if (outside && err > 1.0E-4) {
  // 出了碰撞箱：全力拉回，不随距离变软；误差小时也至少有一个干脆的回正速度
         double rate = (6.0 + 30.0 * this.pull.getValue()) * (1.0 + 0.25 * rnd * this.noise(0, t1)) * k;
         double spd = Math.max(err * rate, (25.0 + 60.0 * this.pull.getValue()) * k);
  // 玩家自己已经在往目标拉：只补差额（至少留 30%），不叠加成猛拽、冲过头
         spd = Math.max(spd * 0.3, spd - toward);
         tYaw = eYaw / err * spd;
         tPitch = ePitch / err * spd;
  // 轨迹弯曲：垂直于误差方向，最多拉回速度的 20%
         double bend = 0.2 * rnd * this.noise(1, t1);
  // 竖向弯曲按 Vertical Strength 缩放：Vertical 关掉时没有竖向回正，弯曲会让 pitch 一路漂
         double vs = this.vertical.get() ? this.verticalStrength.getValue() : 0.0;
         double by = -tPitch * bend;
         double bp = tYaw * bend * vs;
         tYaw += by;
         tPitch += bp;
      }
      double lock = this.lock.getValue() * k * (1.0 + 0.12 * rnd * this.noise(2, t1));
      tYaw += ffY * lock;
      tPitch += ffP * lock;
      double cap = this.maxSpeed.getValue() * k;
      double m = Math.hypot(tYaw, tPitch);
      if (m > cap) {
         tYaw *= cap / m;
         tPitch *= cap / m;
      }

      double tau;
      if (!outside) {
  // 在碰撞箱里：只跟随目标，多余的速度很快刹掉，惯性滑出箱子的距离很短
         tau = 0.02 + 0.03 * this.smoothness.getValue();
      } else if (this.vYaw * tYaw + this.vPitch * tPitch < 0.0) {
  // 转过头出了箱子、要反向：立刻掉头，不慢慢减速
         tau = 0.012;
      } else {
         tau = 0.015 + 0.05 * this.smoothness.getValue();
      }

      double a = 1.0 - Math.exp(-dt / tau);
      this.vYaw += (tYaw - this.vYaw) * a;
      this.vPitch += (tPitch - this.vPitch) * a;
      double oy = this.vYaw * dt;
      double op = this.vPitch * dt;
      double amp = this.jitter.getValue() * Math.min(1.0, Math.hypot(this.vYaw, this.vPitch) / 40.0);
      if (amp > 0.0) {
         oy += amp * (this.noise(5, t1) - this.noise(5, t0));
         op += 0.7 * amp * (this.noise(6, t1) - this.noise(6, t0));
      }

      return new double[]{oy, op};
   }

  /** 各通道的频率范围（Hz）：0 拉力快慢 / 1 弯曲 / 2 跟随量 / 3、4 落点漂移 / 5、6 手抖。 */
   private static final double[][] NOISE_BANDS = {{0.4, 1.0}, {0.3, 0.8}, {0.5, 1.2}, {0.15, 0.4}, {0.15, 0.4}, {8.0, 12.0}, {8.0, 12.0}};

   private void seedNoise() {
      for (int i = 0; i < NOISE_BANDS.length; i++) {
         this.noiseFreq[i] = NOISE_BANDS[i][0] + (NOISE_BANDS[i][1] - NOISE_BANDS[i][0]) * this.random.nextDouble();
         this.noisePhase[i] = this.random.nextDouble() * Math.PI * 2.0;
      }
   }

  /** 平滑的伪随机起伏，约 [-1, 1]：两个不成整数比的正弦叠加。 */
   private double noise(int ch, double t) {
      if (this.noiseFreq[0] == 0.0) {
         this.seedNoise();
      }

      double w = this.noiseFreq[ch] * Math.PI * 2.0;
      double p = this.noisePhase[ch];
      return (Math.sin(t * w + p) + 0.5 * Math.sin(t * w * 1.618 + p * 2.3)) / 1.5;
   }

  /** gametest 窗口不抢焦点、不抓鼠标。 */
   public static boolean testBypassActivation;

   private boolean holdingBlock() {
      return mc.player.getItemInHand(InteractionHand.MAIN_HAND).getItem() instanceof BlockItem
         || mc.player.getItemInHand(InteractionHand.OFF_HAND).getItem() instanceof BlockItem;
   }

   private boolean canAssist() {
      if (mc.gui.screen() != null || !testBypassActivation && (!mc.isWindowActive() || !mc.mouseHandler.isMouseGrabbed())) {
         return false;
      }

  // 死亡 / 旁观 / 骑乘时不转：这时候没有真人会拿鼠标跟人
      if (!mc.player.isAlive() || mc.player.isSpectator() || mc.player.isPassenger()) {
         return false;
      }

  // 平滑镜头或镜头不跟随玩家视角时让出
      if (mc.options.smoothCamera || FreeLookComponent.freelooking || wtf.moonlight.component.CameraAnimationComponent.INSTANCE.isFreeLookMouse()) {
         return false;
      }

      if (RotationUtil.currentRotation != null || this.isEnabled(Scaffold.class)) {
         return false;
      }

  // 放方块：主手拿方块就不转（搭路/垫脚时准星要对着方块面）；副手方块只在按右键时、以及松开后 0.5 秒内让出
      if (mc.player.getMainHandItem().getItem() instanceof BlockItem
         || this.holdingBlock() && mc.options.keyUse.isDown()
         || System.currentTimeMillis() - this.lastPlaceMs < 500L) {
         return false;
      }

      ItemStack held = mc.player.getMainHandItem();
      Item item = held == null ? null : held.getItem();
      boolean projectile = this.projectileAim.get() && (item instanceof SnowballItem || item instanceof EggItem || item instanceof BowItem);
      if (this.onlyWeapon.get() && !InventoryUtil.isSword(held) && !InventoryUtil.isAxe(held) && !projectile) {
         return false;
      }

      if (this.onlyClick.get()) {
         boolean clicking = mc.options.keyAttack.isDown() || System.currentTimeMillis() - this.lastClickMs < 400L;
         return clicking || projectile && mc.options.keyUse.isDown();
      }

      return true;
   }

  // ---- 目标选择 ----

   private void selectTarget() {
      LivingEntity best = null;
      double bestScore = Double.MAX_VALUE;
      boolean bestCovered = false;
      for (Entity e : mc.level.entitiesForRendering()) {
         if (!(e instanceof LivingEntity l) || !this.isCandidate(l)) {
            continue;
         }

         boolean covered = this.crosshairCovers(l);
         double angle = RotationUtil.getRotationDifference(l);
  // 字典序：准星已覆盖 > （可选）血量 > 角度 > 距离
         double score = (covered ? 0.0 : 1.0E6) + (this.lowestHealth.get() ? l.getHealth() * 1000.0 : 0.0) + angle * 10.0 + PlayerUtil.getDistanceToEntityBox(l);
         if (score < bestScore) {
            bestScore = score;
            best = l;
            bestCovered = covered;
         }
      }

      boolean keep = this.target != null && this.isCandidate(this.target);
      if (!keep) {
         this.target = best;
         this.switchTimer.reset();
         return;
      }

      if (best == null || best == this.target || this.crosshairCovers(this.target)) {
         return;
      }

  // 准星已经在别人身上 → 跟着玩家走；否则要过保持时间且明显更好才换，防止两个目标间来回抖
      if (bestCovered
         || this.switchTimer.hasTimeElapsed(this.switchDelay.getValue().longValue())
            && RotationUtil.getRotationDifference(best) < RotationUtil.getRotationDifference(this.target) - 5.0F) {
         this.target = best;
         this.switchTimer.reset();
      }
   }

   private boolean isCandidate(LivingEntity e) {
      if (wtf.moonlight.util.ClientVisualEntities.isVisual(e)
         || e == mc.player || !e.isAlive() || e.isInvisible() && !this.targetOption.isEnabled("Invisible")) {
         return false;
      }

      if (e instanceof Player p) {
         if (!this.targetOption.isEnabled("Players") || !this.isEnemy(p)) {
            return false;
         }
      } else if (!(this.targetOption.isEnabled("Mobs") && PlayerUtil.isMob(e)) && !(this.targetOption.isEnabled("Animals") && PlayerUtil.isAnimal(e))) {
         return false;
      }

      if (PlayerUtil.getDistanceToEntityBox(e) > this.range.getValue()) {
         return false;
      }

      if (this.fov.getValue() < 180.0F && RotationUtil.getRotationDifference(e) > this.fov.getValue()) {
         return false;
      }

      return this.throughWalls.get() || mc.player.hasLineOfSight(e);
   }

   private boolean isEnemy(Player p) {
      return !(this.filter.isEnabled("Teams") && PlayerUtil.isInTeam(p))
         && !wtf.moonlight.module.impl.misc.IRC.isIrcFriend(p)
         && !(this.filter.isEnabled("Friends") && Client.INSTANCE.getFriendManager().isFriend(p))
         && !(this.isEnabled(AntiBot.class) && this.getModule(AntiBot.class).isBot(p));
   }

   private boolean crosshairCovers(LivingEntity e) {
      Vec3 eye = mc.player.getEyePosition(1.0F);
      Vec3 look = mc.player.getViewVector(1.0F);
      double r = this.range.getValue() + 2.0;
      float b = e.getPickRadius();
      AABB box = e.getBoundingBox().inflate(b);
      return box.contains(eye) || box.clip(eye, eye.add(look.x * r, look.y * r, look.z * r)).isPresent();
   }

  // ---- 引导点 ----

  /**
  * 渲染插值位置的碰撞箱 + 短提前量。玩家使用移动模拟，其他实体使用平滑速度，水平最多偏半个身宽：
  * 客户端点击判定用的是渲染出来的箱子，偏太多准星就落在箱子外，点了也不出刀。
  */
   private AABB interpBox(Entity t, float pt) {
      double ix = t.xOld + (t.getX() - t.xOld) * pt;
      double iy = t.yOld + (t.getY() - t.yOld) * pt;
      double iz = t.zOld + (t.getZ() - t.zOld) * pt;
      return t.getBoundingBox().move(ix - t.getX(), iy - t.getY(), iz - t.getZ());
   }

   private AABB leadBox(Entity t, float pt) {
      double lead = this.predictTicks.getValue();
      double ox = 0.0;
      double oz = 0.0;
      if (lead > 0.0) {
         if (t instanceof Player) {
            if (t == this.movementLeadEntity) {
               ox = this.tickMovementLead.x;
               oz = this.tickMovementLead.z;
            }
         } else if (t == this.velEntity) {
            ox = this.velX * lead;
            oz = this.velZ * lead;
         }
         double m = Math.hypot(ox, oz);
         double lim = t.getBbWidth() * 0.5;
         if (m > lim) {
            ox *= lim / m;
            oz *= lim / m;
         }
      }

      return this.interpBox(t, pt).move(ox, 0.0, oz);
   }

  /**
  * 返回 {yaw, pitch, outside, inZone}。准星射线只要还穿过完整碰撞箱（含原版 0.1 判定边）就是 0，不拉、不回正；
  * 出了箱子是 1，没有越靠近越软的过渡。拉向的落点在箱子中间 Aim Zone 比例的区域里慢慢漂。
  */
   private double[] boxGuide(AABB box, float pt) {
      Vec3 eye = mc.player.getEyePosition(pt);
      Vec3 look = mc.player.getViewVector(pt);
      double r = this.range.getValue() + 4.0;
      boolean inside = box.contains(eye) || box.clip(eye, eye.add(look.x * r, look.y * r, look.z * r)).isPresent();
      double shrink = (1.0 - this.freeZone.getValue()) * 0.5;
      double sx = (box.maxX - box.minX) * shrink;
      double sy = (box.maxY - box.minY) * shrink;
      double sz = (box.maxZ - box.minZ) * shrink;
      double cx = (box.minX + box.maxX) * 0.5;
      double cz = (box.minZ + box.maxZ) * 0.5;
      double dx = cx - eye.x;
      double dz = cz - eye.z;
      double dl = Math.max(1.0E-4, Math.hypot(dx, dz));
      double half = Math.max(box.maxX - box.minX - 2.0 * sx, box.maxZ - box.minZ - 2.0 * sz) * 0.5;
      double side = (this.aimU - 0.5) * 2.0 * half;
      double ax = cx - dz / dl * side;
      double az = cz + dx / dl * side;
      double ay = box.minY + sy + (box.maxY - box.minY - 2.0 * sy) * this.aimV;
      float[] rot = RotationUtil.getRotations(ax, ay, az, eye.x, eye.y, eye.z);
      AABB zone = new AABB(box.minX + sx, box.minY + sy, box.minZ + sz, box.maxX - sx, box.maxY - sy, box.maxZ - sz);
      boolean inZone = zone.contains(eye) || zone.clip(eye, eye.add(look.x * r, look.y * r, look.z * r)).isPresent();
      return new double[]{rot[0], rot[1], inside ? 0.0 : 1.0, inZone ? 1.0 : 0.0};
   }

  // ---- 敌方珍珠落点 ----

   private void trackPearls() {
      if (!this.enemyPearls.get()) {
         this.pearls.clear();
         return;
      }

      for (Entity e : mc.level.entitiesForRendering()) {
         if (e instanceof ThrownEnderpearl && !this.pearls.containsKey(e.getId())) {
            Player owner = this.pearlOwner(e);
            this.pearls.put(e.getId(), owner == null || owner == mc.player || !this.isEnemy(owner) ? null : this.simulateLanding(e));
         }
      }

      this.pearls.keySet().removeIf(id -> {
         Entity e = mc.level.getEntity(id);
         return e == null || e.isRemoved();
      });
   }

   private double[] pickPearl() {
      if (!this.enemyPearls.get() || this.pearls.isEmpty()) {
         return null;
      }

      double[] best = null;
      double bestAngle = Double.MAX_VALUE;
      double r2 = this.pearlRange.getValue() * this.pearlRange.getValue();
      for (double[] land : this.pearls.values()) {
         if (land == null || mc.player.distanceToSqr(land[0], land[1], land[2]) > r2) {
            continue;
         }

         double angle = RotationUtil.getRotationDifference(new Vec3(land[0], land[1] + 0.9, land[2]));
         if ((this.fov.getValue() >= 180.0F || angle <= this.fov.getValue()) && angle < bestAngle) {
            bestAngle = angle;
            best = land;
         }
      }

      return best;
   }

  /** 客户端的珍珠没有 thrower：第一次看到时眼睛离它最近的玩家（3 格内）。 */
   private Player pearlOwner(Entity pearl) {
      Player best = null;
      double bestD = 9.0;
      for (AbstractClientPlayer p : mc.level.players()) {
         double d = p.distanceToSqr(pearl.getX(), pearl.getY() - p.getEyeHeight(), pearl.getZ());
         if (d < bestD) {
            bestD = d;
            best = p;
         }
      }

      return best;
   }

   private double[] simulateLanding(Entity e) {
      double x = e.getX();
      double y = e.getY();
      double z = e.getZ();
      Vec3 motion = e.getDeltaMovement();
      double mx = motion.x;
      double my = motion.y;
      double mz = motion.z;
  // 1.8 "y > 0" = above the world bottom; 26.2 worlds go down to the level's min Y
      for (int i = 0; i < 120 && y > mc.level.getMinY(); i++) {
         BlockHitResult hit = WorldUtil.rayTraceBlocks(mc.level, new Vec3(x, y, z), new Vec3(x + mx, y + my, z + mz), false, true, false);
         if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
            return new double[]{hit.getLocation().x, hit.getLocation().y, hit.getLocation().z};
         }

         x += mx;
         y += my;
         z += mz;
         mx *= ProjectilePhysics.DRAG_AIR;
         my *= ProjectilePhysics.DRAG_AIR;
         mz *= ProjectilePhysics.DRAG_AIR;
         my -= ProjectilePhysics.GRAVITY_THROWABLE;
      }

      return null;
   }
}
