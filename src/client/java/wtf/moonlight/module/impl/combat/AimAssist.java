package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityEnderPearl;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemEgg;
import net.minecraft.item.ItemSnowball;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.component.FreeLookComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePhysics;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePredictor;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

/**
 * 瞄准辅助：准星真的会动（改玩家视角，不是 KillAura 那种静默转头），只转头不攻击。
 * 转头是连续平滑的锁定：拉向落点 + 跟随目标角速度，经一阶平滑后逐帧输出；拉力快慢、轨迹弯曲、跟随量、
 * 落点位置都带低频随机起伏，转动时带一点手抖；换目标先有短反应时间。
 * 输出走 Entity.setAngles（和原版鼠标同一条路径、同一个灵敏度步长）。准星只要还在碰撞箱里就只跟随、不回正；出箱立刻全力拉回；
 * 鼠标在动也照常吸附，只有快速往外甩或别的模块持有静默转头时让出。
 */
@ModuleInfo(
   name = "AimAssist",
   category = Categor.Combat
)
public class AimAssist extends Module {
   private final SliderValue range = new SliderValue("Range", 4.5F, 2.0F, 8.0F, 0.1F, this);
   private final SliderValue fov = new SliderValue("FOV", 60.0F, 5.0F, 180.0F, 1.0F, this);
   private final MultiBoolValue targetOption = new MultiBoolValue(
      "Targets",
      Arrays.asList(new BoolValue("Players", true), new BoolValue("Mobs", false), new BoolValue("Animals", false), new BoolValue("Invisible", false)),
      this
   );
   private final MultiBoolValue filter = new MultiBoolValue("Filter", Arrays.asList(new BoolValue("Teams", true), new BoolValue("Friends", true)), this);
   private final BoolValue throughWalls = new BoolValue("Through Walls", false, this);
   private final BoolValue lowestHealth = new BoolValue("Prefer Low Health", false, this);
   private final SliderValue switchDelay = new SliderValue("Switch Delay", 300.0F, 0.0F, 1000.0F, 25.0F, this);
   private final BoolValue onlyClick = new BoolValue("Only Click", true, this);
   private final BoolValue onlyWeapon = new BoolValue("Only Weapon", false, this);
   /** 拉向落点的力度：误差每秒被消掉的比例（4~30 /s）。 */
   private final SliderValue pull = new SliderValue("Pull", 0.55F, 0.0F, 1.0F, 0.05F, this);
   /** 跟随目标角速度的比例：1 = 目标横移时准星同速跟住。 */
   private final SliderValue lock = new SliderValue("Lock", 0.85F, 0.0F, 1.0F, 0.05F, this);
   /** 速度变化的平滑程度：越大起停越柔。 */
   private final SliderValue smoothness = new SliderValue("Smoothness", 0.5F, 0.0F, 1.0F, 0.05F, this);
   /** 转动速度上限（度/秒）。 */
   private final SliderValue maxSpeed = new SliderValue("Max Speed", 360.0F, 30.0F, 1080.0F, 10.0F, this);
   private final BoolValue vertical = new BoolValue("Vertical", true, this);
   private final SliderValue verticalStrength = new SliderValue("Vertical Strength", 0.5F, 0.0F, 1.0F, 0.05F, this, this.vertical::get);
   /** 落点只在碰撞箱中间这一部分里挑（比例）；判定"准星在不在人身上"一律用完整碰撞箱。 */
   private final SliderValue freeZone = new SliderValue("Aim Zone", 0.6F, 0.2F, 1.0F, 0.05F, this);
   /** 往远离目标方向甩鼠标超过这个速度（度/tick）才放手，正常跟枪、微调都不影响吸附。 */
   private final SliderValue flickRelease = new SliderValue("Flick Release", 12.0F, 3.0F, 40.0F, 0.5F, this);
   /** 拉力快慢 / 轨迹弯曲 / 跟随量 / 落点漂移的起伏程度（都是低频、连续的）。 */
   private final SliderValue randomness = new SliderValue("Randomness", 0.6F, 0.0F, 1.0F, 0.05F, this);
   /** 手抖幅度（度），只在模块自己在转时出现。 */
   private final SliderValue jitter = new SliderValue("Jitter", 0.06F, 0.0F, 0.4F, 0.01F, this);
   /** 换目标后多久才开始动（毫秒，±30% 随机）。 */
   private final SliderValue reaction = new SliderValue("Reaction Time", 70.0F, 0.0F, 300.0F, 10.0F, this);
   /** 0 = 不预测；1 tick ≈ 50ms，超过 2 基本就领先过头了。 */
   private final SliderValue predictTicks = new SliderValue("Predict Ticks", 1.0F, 0.0F, 3.0F, 0.25F, this);
   private final BoolValue projectileAim = new BoolValue("Projectile Aim", true, this);
   private final SliderValue minPredictConfidence = new SliderValue(
      "Min Predict Confidence", 0.6F, 0.1F, 0.95F, 0.05F, this, this.projectileAim::get
   );
   private final BoolValue enemyPearls = new BoolValue("Enemy Pearls", false, this);
   private final SliderValue pearlRange = new SliderValue("Pearl Range", 16.0F, 4.0F, 32.0F, 1.0F, this, this.enemyPearls::get);
   private final TimerUtil switchTimer = new TimerUtil();
   private final Random random = new Random();
   /** 珍珠 id → {落点 x, y, z}；不是敌人扔的记为 null。 */
   private final Map<Integer, double[]> pearls = new HashMap<>();
   private EntityLivingBase target;
   private boolean active;
   private long lastClickMs;
   private long lastFrameNs;
   // 目标水平速度（格/tick，EMA）
   private Entity velEntity;
   private double velX;
   private double velZ;
   // 本 tick 缓存的弹射物 / 珍珠引导视角（每 tick 算一次，太贵不逐帧算）
   private float[] tickAim;
   private double tickAimConfidence;
   private double tickAimTolerance;
   private double[] pearlLanding;
   // 玩家输入检测与亚步长余量
   private float lastYaw = Float.NaN;
   private float lastPitch = Float.NaN;
   private double awaySpeed;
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

   @Override
   public void onEnable() {
      this.reset();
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
      this.tickAim = null;
      this.pearlLanding = null;
      this.lastYaw = this.lastPitch = Float.NaN;
      this.awaySpeed = 0.0;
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
      if (mc.thePlayer == null || mc.theWorld == null) {
         return;
      }

      if (mc.gameSettings.keyBindAttack.isKeyDown()) {
         this.lastClickMs = System.currentTimeMillis();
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
      this.updateProjectileAim(this.target);
   }

   /** 用渲染位置的 tick 差估速度，EMA 平滑；只取水平分量（跳跃落地抖动会让竖直预测更糟）。 */
   private void updateVelocity(Entity t) {
      double vx = t.posX - t.lastTickPosX;
      double vz = t.posZ - t.lastTickPosZ;
      if (t != this.velEntity) {
         this.velEntity = t;
         this.velX = vx;
         this.velZ = vz;
      } else {
         this.velX += (vx - this.velX) * 0.5;
         this.velZ += (vz - this.velZ) * 0.5;
      }
   }

   private void updateProjectileAim(EntityLivingBase t) {
      if (!this.projectileAim.get() || !(t instanceof EntityPlayer p)) {
         return;
      }

      ItemStack held = mc.thePlayer.getHeldItem();
      Item item = held == null ? null : held.getItem();
      double spd;
      double gravity;
      if (item instanceof ItemSnowball || item instanceof ItemEgg) {
         spd = ProjectilePhysics.SPEED_THROWABLE;
         gravity = ProjectilePhysics.GRAVITY_THROWABLE;
      } else if (item instanceof ItemBow && mc.thePlayer.isUsingItem()) {
         float ts = (held.getMaxItemUseDuration() - mc.thePlayer.getItemInUseCount()) / 20.0F;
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
         this.tickAim = new float[]{pr.yaw, MathHelper.clamp_float(pr.pitch, -90.0F, 90.0F)};
         this.tickAimConfidence = pr.confidence;
         double dist = Math.max(1.0, mc.thePlayer.getDistanceToEntity(p));
         this.tickAimTolerance = Math.max(0.5, Math.toDegrees(Math.atan(p.width * this.freeZone.getValue() * 0.5 / dist)));
      }
   }

   // ---- 每帧：算误差、限速、按鼠标步长叠加 ----

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      long now = System.nanoTime();
      double dt = this.lastFrameNs == 0L ? 0.0 : Math.min(0.1, (now - this.lastFrameNs) / 1.0E9);
      this.lastFrameNs = now;
      if (mc.thePlayer == null || mc.theWorld == null) {
         return;
      }

      // 上一帧末到现在的视角变化 = 玩家鼠标（模块自己的增量在帧末记入基准，不算在内）
      float inYaw = Float.isNaN(this.lastYaw) ? 0.0F : MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw - this.lastYaw);
      float inPitch = Float.isNaN(this.lastPitch) ? 0.0F : mc.thePlayer.rotationPitch - this.lastPitch;
      this.releaseTimer = Math.max(0.0, this.releaseTimer - dt);
      if (this.active && dt > 0.0 && !this.isCanceledNow()) {
         this.applyFrame(event.partialTicks(), dt, inYaw, inPitch);
      } else {
         // 松开 / 让出后再次介入同一个目标也要重新反应
         this.restYaw = this.restPitch = 0.0;
         this.lockKey = null;
         this.vYaw = this.vPitch = 0.0;
      }

      this.lastYaw = mc.thePlayer.rotationYaw;
      this.lastPitch = mc.thePlayer.rotationPitch;
   }

   /** tick 间也可能出现的让出条件（打开界面、别的模块接管）。 */
   private boolean isCanceledNow() {
      return mc.currentScreen != null || RotationUtil.currentRotation != null;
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
         this.reactTimer = this.reaction.getValue() / 1000.0 * (0.7 + 0.6 * this.random.nextDouble());
      }

      // 落点在有效区里慢慢漂（0.15~0.4Hz），不是死盯一个点
      double rnd = this.randomness.getValue();
      this.aimU = 0.5 + 0.2 * rnd * this.noise(3, this.clock);
      this.aimV = 0.55 + 0.18 * rnd * this.noise(4, this.clock);
      AxisAlignedBB tb;
      if (this.pearlLanding != null) {
         double[] l = this.pearlLanding;
         tb = new AxisAlignedBB(l[0] - 0.3, l[1], l[2] - 0.3, l[0] + 0.3, l[1] + 1.8, l[2] + 0.3);
      } else {
         float border = this.target.getCollisionBorderSize();
         tb = this.leadBox(this.target, pt).expand(border, border, border);
      }

      float[] aim;
      double fade;
      double conf;
      if (this.pearlLanding == null && this.tickAim != null) {
         aim = this.tickAim;
         conf = this.tickAimConfidence;
         double err = Math.hypot(MathHelper.wrapAngleTo180_float(aim[0] - mc.thePlayer.rotationYaw), aim[1] - mc.thePlayer.rotationPitch);
         fade = err > this.tickAimTolerance ? 1.0 : 0.0;
      } else {
         double[] g = this.boxGuide(tb, pt);
         aim = new float[]{(float)g[0], (float)g[1]};
         fade = g[2];
         conf = this.pearlLanding != null ? 0.8 : 1.0;
      }

      // 目标相对自己眼睛的角速度（含自己走位），用来跟住移动的人
      Vec3 eye = mc.thePlayer.getPositionEyes(pt);
      float[] c = RotationUtil.getRotations((tb.minX + tb.maxX) * 0.5, (tb.minY + tb.maxY) * 0.5, (tb.minZ + tb.maxZ) * 0.5, eye.xCoord, eye.yCoord, eye.zCoord);
      if (!Float.isNaN(this.lastCenterYaw)) {
         double wy = MathHelper.wrapAngleTo180_float(c[0] - this.lastCenterYaw) / dt;
         double wp = (c[1] - this.lastCenterPitch) / dt;
         double a = 1.0 - Math.exp(-dt * 12.0);
         this.ffYaw += (MathHelper.clamp_double(wy, -720.0, 720.0) - this.ffYaw) * a;
         this.ffPitch += (MathHelper.clamp_double(wp, -360.0, 360.0) - this.ffPitch) * a;
      }

      this.lastCenterYaw = c[0];
      this.lastCenterPitch = c[1];
      double vs = this.vertical.get() ? this.verticalStrength.getValue() : 0.0;
      double eYaw = MathHelper.wrapAngleTo180_float(aim[0] - mc.thePlayer.rotationYaw);
      double ePitch = (aim[1] - mc.thePlayer.rotationPitch) * vs;
      double err = Math.hypot(eYaw, ePitch);
      // 鼠标输入只看"远离目标"的那个分量：朝目标拉、横向跟枪、来回微调都照常吸附。
      // 只有持续快速往外甩（EMA 平滑掉单帧抖动）超过 Flick Release 才放手 0.25 秒，方便主动换目标。
      double away = err > 1.0E-3 ? Math.max(0.0, -(inYaw * eYaw + inPitch * ePitch) / err) / (dt * 20.0) : 0.0;
      this.awaySpeed += (Math.min(away, 60.0) - this.awaySpeed) * (1.0 - Math.exp(-dt * 15.0));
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

      // 往外拉但没到甩的程度：吸附最多减到一半，不断开
      double yield = 1.0 - 0.5 * Math.min(1.0, this.awaySpeed / release);
      double[] out = this.control(dt, eYaw, ePitch, this.ffYaw, this.ffPitch * vs, fade, conf * yield);
      float sens = mc.gameSettings.mouseSensitivity * 0.6F + 0.2F;
      float f1 = sens * sens * sens * 8.0F;
      double unit = f1 * 0.15;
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

      // 与 EntityRenderer 的鼠标处理同一条路径：setAngles(计数 × f1, 计数 × f1)，prevRotation 跟着平移，画面不跳
      mc.thePlayer.setAngles(cy * f1, -cp * f1);
   }

   /**
    * 一帧的转动量（度）。目标速度 = 朝落点的拉力（Pull，准星在碰撞箱里为 0，出箱全力）+ 跟随目标角速度（Lock），
    * 再经一阶平滑（Smoothness）得到实际角速度，所以整体是连续平滑的；随机性全部是低频起伏
    * （拉力快慢、轨迹弯曲、跟随量），手抖只在自己在转时出现。
    */
   private double[] control(double dt, double eYaw, double ePitch, double ffY, double ffP, double fade, double k) {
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
         tYaw = eYaw / err * spd;
         tPitch = ePitch / err * spd;
         // 轨迹弯曲：垂直于误差方向，最多拉回速度的 20%
         double bend = 0.2 * rnd * this.noise(1, t1);
         double by = -tPitch * bend;
         double bp = tYaw * bend;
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

   private boolean canAssist() {
      if (mc.currentScreen != null || !mc.inGameHasFocus) {
         return false;
      }

      // 灵敏度被缩放 / 镜头不跟随玩家视角时让出
      if (mc.gameSettings.smoothCamera || mc.entityRenderer.isZoomed() || FreeLookComponent.freelooking || mc.entityRenderer.getCameraAnimation().isFreeLookMouse()) {
         return false;
      }

      if (RotationUtil.currentRotation != null || this.isEnabled(Scaffold.class)) {
         return false;
      }

      ItemStack held = mc.thePlayer.getHeldItem();
      Item item = held == null ? null : held.getItem();
      boolean projectile = this.projectileAim.get() && (item instanceof ItemSnowball || item instanceof ItemEgg || item instanceof ItemBow);
      if (this.onlyWeapon.get() && !(item instanceof ItemSword) && !(item instanceof ItemAxe) && !projectile) {
         return false;
      }

      if (this.onlyClick.get()) {
         boolean clicking = mc.gameSettings.keyBindAttack.isKeyDown() || System.currentTimeMillis() - this.lastClickMs < 400L;
         return clicking || projectile && mc.gameSettings.keyBindUseItem.isKeyDown();
      }

      return true;
   }

   // ---- 目标选择 ----

   private void selectTarget() {
      EntityLivingBase best = null;
      double bestScore = Double.MAX_VALUE;
      boolean bestCovered = false;
      for (Entity e : mc.theWorld.loadedEntityList) {
         if (!(e instanceof EntityLivingBase l) || !this.isCandidate(l)) {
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

   private boolean isCandidate(EntityLivingBase e) {
      if (e == mc.thePlayer || !e.isEntityAlive() || e.isInvisible() && !this.targetOption.isEnabled("Invisible")) {
         return false;
      }

      if (e instanceof EntityPlayer p) {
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

      return this.throughWalls.get() || mc.thePlayer.canEntityBeSeen(e);
   }

   private boolean isEnemy(EntityPlayer p) {
      return !(this.filter.isEnabled("Teams") && PlayerUtil.isInTeam(p))
         && !(this.filter.isEnabled("Friends") && Client.INSTANCE.getFriendManager().isFriend(p))
         && !(this.isEnabled(AntiBot.class) && this.getModule(AntiBot.class).isBot(p));
   }

   private boolean crosshairCovers(EntityLivingBase e) {
      Vec3 eye = mc.thePlayer.getPositionEyes(1.0F);
      Vec3 look = mc.thePlayer.getLook(1.0F);
      double r = this.range.getValue() + 2.0;
      float b = e.getCollisionBorderSize();
      AxisAlignedBB box = e.getEntityBoundingBox().expand(b, b, b);
      return box.isVecInside(eye) || box.calculateIntercept(eye, eye.addVector(look.xCoord * r, look.yCoord * r, look.zCoord * r)) != null;
   }

   // ---- 引导点 ----

   /**
    * 渲染插值位置的碰撞箱 + 短提前量。提前量 = 速度 × Predict Ticks，水平最多偏半个身宽：
    * 客户端点击判定用的是渲染出来的箱子，偏太多准星就落在箱子外，点了也不出刀。
    */
   private AxisAlignedBB leadBox(Entity t, float pt) {
      double ix = t.lastTickPosX + (t.posX - t.lastTickPosX) * pt;
      double iy = t.lastTickPosY + (t.posY - t.lastTickPosY) * pt;
      double iz = t.lastTickPosZ + (t.posZ - t.lastTickPosZ) * pt;
      double lead = this.predictTicks.getValue();
      double ox = 0.0;
      double oz = 0.0;
      if (lead > 0.0 && t == this.velEntity) {
         ox = this.velX * lead;
         oz = this.velZ * lead;
         double m = Math.hypot(ox, oz);
         double lim = t.width * 0.5;
         if (m > lim) {
            ox *= lim / m;
            oz *= lim / m;
         }
      }

      return t.getEntityBoundingBox().offset(ix - t.posX + ox, iy - t.posY, iz - t.posZ + oz);
   }

   /**
    * 返回 {yaw, pitch, outside}。准星射线只要还穿过完整碰撞箱（含原版 0.1 判定边）就是 0，不拉、不回正；
    * 出了箱子是 1，没有越靠近越软的过渡。拉向的落点在箱子中间 Aim Zone 比例的区域里慢慢漂。
    */
   private double[] boxGuide(AxisAlignedBB box, float pt) {
      Vec3 eye = mc.thePlayer.getPositionEyes(pt);
      Vec3 look = mc.thePlayer.getLook(pt);
      double r = this.range.getValue() + 4.0;
      boolean inside = box.isVecInside(eye) || box.calculateIntercept(eye, eye.addVector(look.xCoord * r, look.yCoord * r, look.zCoord * r)) != null;
      double shrink = (1.0 - this.freeZone.getValue()) * 0.5;
      double sx = (box.maxX - box.minX) * shrink;
      double sy = (box.maxY - box.minY) * shrink;
      double sz = (box.maxZ - box.minZ) * shrink;
      double cx = (box.minX + box.maxX) * 0.5;
      double cz = (box.minZ + box.maxZ) * 0.5;
      double dx = cx - eye.xCoord;
      double dz = cz - eye.zCoord;
      double dl = Math.max(1.0E-4, Math.hypot(dx, dz));
      double half = Math.max(box.maxX - box.minX - 2.0 * sx, box.maxZ - box.minZ - 2.0 * sz) * 0.5;
      double side = (this.aimU - 0.5) * 2.0 * half;
      double ax = cx - dz / dl * side;
      double az = cz + dx / dl * side;
      double ay = box.minY + sy + (box.maxY - box.minY - 2.0 * sy) * this.aimV;
      float[] rot = RotationUtil.getRotations(ax, ay, az, eye.xCoord, eye.yCoord, eye.zCoord);
      return new double[]{rot[0], rot[1], inside ? 0.0 : 1.0};
   }

   // ---- 敌方珍珠落点 ----

   private void trackPearls() {
      if (!this.enemyPearls.get()) {
         this.pearls.clear();
         return;
      }

      for (Entity e : mc.theWorld.loadedEntityList) {
         if (e instanceof EntityEnderPearl && !this.pearls.containsKey(e.getEntityId())) {
            EntityPlayer owner = this.pearlOwner(e);
            this.pearls.put(e.getEntityId(), owner == null || owner == mc.thePlayer || !this.isEnemy(owner) ? null : this.simulateLanding(e));
         }
      }

      this.pearls.keySet().removeIf(id -> {
         Entity e = mc.theWorld.getEntityByID(id);
         return e == null || e.isDead;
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
         if (land == null || mc.thePlayer.getDistanceSq(land[0], land[1], land[2]) > r2) {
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
   private EntityPlayer pearlOwner(Entity pearl) {
      EntityPlayer best = null;
      double bestD = 9.0;
      for (EntityPlayer p : mc.theWorld.playerEntities) {
         double d = p.getDistanceSq(pearl.posX, pearl.posY - p.getEyeHeight(), pearl.posZ);
         if (d < bestD) {
            bestD = d;
            best = p;
         }
      }

      return best;
   }

   private double[] simulateLanding(Entity e) {
      double x = e.posX;
      double y = e.posY;
      double z = e.posZ;
      double mx = e.motionX;
      double my = e.motionY;
      double mz = e.motionZ;
      for (int i = 0; i < 120 && y > 0.0; i++) {
         MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(new Vec3(x, y, z), new Vec3(x + mx, y + my, z + mz), false, true, false);
         if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            return new double[]{hit.hitVec.xCoord, hit.hitVec.yCoord, hit.hitVec.zCoord};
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
