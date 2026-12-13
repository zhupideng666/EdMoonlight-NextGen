package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import com.cubk.EventPriority;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Objects;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.phys.AABB;
import wtf.moonlight.Client;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.projectile.MotionTracker;
import wtf.moonlight.module.impl.combat.projectile.MinecraftMovementEnvironment;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementPredictor;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation;
import wtf.moonlight.module.impl.combat.projectile.PredictionLatency;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePhysics;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePathValidator;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePredictor;
import wtf.moonlight.module.impl.combat.projectile.ResidualCorrector;
import wtf.moonlight.module.impl.combat.projectile.UseActionPause;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "AutoProjectile",
   category = Categor.Combat
)
public class AutoProjectile extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   private final SliderValue range = new SliderValue("Range", 8.0F, 1.0F, 20.0F, 1.0F, this);
   private final SliderValue fov = new SliderValue("FOV", 180.0F, 1.0F, 180.0F, this);
   private final SliderValue delay = new SliderValue("Delay", 100.0F, 0.0F, 2000.0F, 25.0F, this);
   private final SliderValue switchBackDelay = new SliderValue("Switch Back Delay", 500.0F, 50.0F, 2000.0F, 25.0F, this);

  // ---- Prediction ----
   private final LabelValue groupPrediction = this.group("Prediction");
   private final ListValue predictor = new ListValue("Predictor", new String[]{"Iterative", "Legacy"}, "Iterative", this);
   private final SliderValue predictSize = new SliderValue("Predict Size", 2.0F, 0.1F, 5.0F, 0.1F, this, () -> this.predictor.is("Legacy"));
   private final SliderValue maxIterations = new SliderValue("Max Iterations", 8.0F, 1.0F, 20.0F, 1.0F, this, () -> this.predictor.is("Iterative"));
   private final SliderValue convergeEpsilon = new SliderValue("Converge Epsilon", 0.02F, 0.005F, 0.2F, 0.005F, this, () -> this.predictor.is("Iterative"));
   private final ListValue verticalModel = new ListValue(
      "Vertical Model", new String[]{"Gravity", "Linear", "None"}, "Gravity", this, () -> this.predictor.is("Iterative")
   );
   private final SliderValue aimHeight = new SliderValue("Aim Height", 0.5F, 0.1F, 0.9F, 0.05F, this, () -> this.predictor.is("Iterative"));
   private final SliderValue latencyComp = new SliderValue("Latency Comp", 1.0F, 0.0F, 1.5F, 0.05F, this, () -> this.predictor.is("Iterative"));
   private final SliderValue maxStallTicks = new SliderValue("Max Stall Ticks", 3.0F, 0.0F, 8.0F, 1.0F, this, () -> this.predictor.is("Iterative"));
   private final SliderValue minThrowConfidence = new SliderValue(
      "Min Throw Confidence", 0.0F, 0.0F, 0.95F, 0.05F, this, () -> this.predictor.is("Iterative")
   );

  // ---- Rotations ----
   private final LabelValue groupRotations = this.group("Rotations");
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this);
   private final ListValue smoothMode = new ListValue(
      "Rotation Smoothing", RotationUtil.smoothModes, RotationUtil.smoothModes[0], this, this.customRotationSetting::get
   );
   public final BoolValue smoothlyResetRotation = new BoolValue("Smoothly Reset Rotation", true, this, this.customRotationSetting::get);
   private final SliderValue minYawRotSpeed = new SliderValue("Min Yaw Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue minPitchRotSpeed = new SliderValue("Min Pitch Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxYawRotSpeed = new SliderValue("Max Yaw Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxPitchRotSpeed = new SliderValue("Max Pitch Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);

  // ---- Style ----
   private final LabelValue groupStyle = this.group("Style");
   private final SliderValue bezierP0 = new SliderValue(
      "Bezier P0",
      0.0F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP1 = new SliderValue(
      "Bezier P1",
      0.05F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP2 = new SliderValue(
      "Bezier P2",
      0.2F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP3 = new SliderValue(
      "Bezier P3",
      0.4F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP4 = new SliderValue(
      "Bezier P4",
      0.6F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP5 = new SliderValue(
      "Bezier P5",
      0.8F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP6 = new SliderValue(
      "Bezier P6",
      0.95F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP7 = new SliderValue(
      "Bezier P7",
      0.1F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue elasticity = new SliderValue(
      "Elasticity",
      0.3F,
      0.1F,
      1.0F,
      0.01F,
      this,
      () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get() && this.smoothMode.is(RotationUtil.smoothModes[7])
   );
   private final SliderValue dampingFactor = new SliderValue(
      "Damping Factor",
      0.5F,
      0.1F,
      1.0F,
      0.01F,
      this,
      () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get() && this.smoothMode.is(RotationUtil.smoothModes[7])
   );

  // ---- Advanced ----
   private final LabelValue groupAdvanced = this.group("Advanced");
   private final BoolValue residualLearning = new BoolValue("Residual Learning", true, this, () -> this.predictor.is("Iterative"));
   private final SliderValue residualMinSamples = new SliderValue(
      "Residual Min Samples", 30.0F, 10.0F, 200.0F, 5.0F, this, () -> this.predictor.is("Iterative") && this.residualLearning.get()
   );
   private final SliderValue residualMaxCorrection = new SliderValue(
      "Residual Max Correction", 0.5F, 0.05F, 1.0F, 0.05F, this, () -> this.predictor.is("Iterative") && this.residualLearning.get()
   );
   private final BoolValue passiveLearning = new BoolValue(
      "Passive Learning", true, this, () -> this.predictor.is("Iterative") && this.residualLearning.get()
   );
   private final BoolValue moveFix = new BoolValue("Move Fix", true, this);
   public final ListValue moveFixMode = new ListValue("Move Fix Mode", new String[]{"Silent", "Strict"}, "Silent", this);

   private final TimerUtil projectilePullTimer = new TimerUtil();
   private final TimerUtil delayTimer = new TimerUtil();
   private boolean projectileInUse;
   private int switchBack = -1;
   private Player target;
   private boolean wasThrowing;
   private int waitTick = 0;
   private final ResidualCorrector corrector = new ResidualCorrector();
   private final ArrayDeque<PendingSample> pending = new ArrayDeque<>();
   private ProjectilePredictor.Prediction lastPrediction;
   private int passiveTick;
   private final PredictionLatency latency = new PredictionLatency();
   private Object predictionWorld;
   private final UseActionPause usePause = new UseActionPause();
   private float[] ownedRotation;

  /** 一次待结算的残差样本：到预计到达时刻再取目标真实位置。 */
   private static final class PendingSample {
      int entityId;
      long dueClock;
      double baseX;
      double baseY;
      double baseZ;
      double aimOffset;
      double frameX;
      double frameZ;
      double[] features;
      MotionTracker.Track track;
      int generation;
   }

   @Override
   public void onDisable() {
      this.interruptForUse();
      this.usePause.reset();
      SpoofSlotComponent.stopSpoofing(this);
      this.pending.clear();
      this.lastPrediction = null;
      this.latency.reset();
      this.predictionWorld = null;
      this.waitTick = 0;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.interruptForUse();
      this.usePause.reset();
      this.corrector.reset();
      this.pending.clear();
      this.lastPrediction = null;
      this.latency.reset();
      this.predictionWorld = null;
      this.waitTick = 0;
   }

   @EventTarget
   @EventPriority(0)
   public void onRightClick(RightClickEvent event) {
      boolean releaseAim = RotationUtil.ownsRotation(this.ownedRotation);
      this.usePause.onUse();
      this.interruptForUse();
      if (releaseAim && mc.player != null && mc.level != null && mc.getCameraEntity() != null) {
  // Minecraft picked before handling this click. Recompute with the player's view after yielding.
         mc.hitResult = mc.player.raycastHitResult(1.0F, mc.getCameraEntity());
         mc.crosshairPickEntity = mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit ? hit.getEntity() : null;
      }
   }

   private boolean shouldPauseForUse() {
      return this.usePause.shouldPause(mc.gui.screen() != null || mc.options.keyUse.isDown()
         || mc.player.isUsingItem() || mc.player.isHandsBusy() || mc.gameMode.isDestroying());
   }

   private void interruptForUse() {
      this.waitTick = 0;
      this.lastPrediction = null;
      this.target = null;
      this.projectileInUse = false;
      this.wasThrowing = false;
      RotationUtil.releaseRotation(this.ownedRotation);
      this.ownedRotation = null;
  // Release only our slot owner. Do not stop or release the player's active item use.
      SpoofSlotComponent.stopSpoofing(this);
      this.switchBack = -1;
      this.delayTimer.reset();
   }

  /** Most recent unobstructed prediction for the current target. */
   public ProjectilePredictor.Prediction getLastPrediction() {
      return this.lastPrediction;
   }

  /**
  * 用本模块的预测设置给任意玩家算一次弹道预测（AimAssist 等复用）。
  * speed/gravity 为弹射物参数；无解或样本不足返回 null。
  */
   public ProjectilePredictor.Prediction predictFor(Player target, double speed, double gravity) {
      return this.predictFor(target, speed, gravity, 0.0);
   }

  /** releaseDelay is the caller's remaining preparation time, independent of network delay. */
   public ProjectilePredictor.Prediction predictFor(Player target, double speed, double gravity, double releaseDelay) {
      return this.predictFor(target, speed, gravity, releaseDelay, false, true);
   }

   public ProjectilePredictor.Prediction predictRodFor(Player target) {
      return this.predictFor(target, 1.1, 0.03, 0.0, true, true);
   }

  /**
  * requireLineOfSight 只给别的模块（AimAssist / AutoRod）用：视线被挡就不是合理目标。
  * 本模块自己出手时关掉它——眼睛到眼睛的射线被挡，不代表抛物线被挡（可以越墙吊射），
  * 真正该否决的是 ProjectilePathValidator 的整条弹道检查。之前两者都要过，导致贴墙、
  * 半砖后、吊射时明明能打中却完全不预测、完全不出手。
  */
   private ProjectilePredictor.Prediction predictFor(Player target, double speed, double gravity, double releaseDelay,
                                                     boolean fishingHook, boolean requireLineOfSight) {
      if (mc.player == null || mc.level == null || target == null) {
         return null;
      }
      if (requireLineOfSight && !mc.player.hasLineOfSight(target)) {
         return null;
      }

      MotionTracker.INSTANCE.tick();
      MotionTracker.Track track = MotionTracker.INSTANCE.get(target);
      if (track == null || track.size() < 2) return null;
      if (this.predictionWorld != mc.level) {
         this.predictionWorld = mc.level;
         this.latency.reset();
         this.pending.clear();
         this.corrector.reset();
      }
      ProjectilePredictor.Params p = new ProjectilePredictor.Params();
      p.maxIterations = this.maxIterations.getValue().intValue();
      p.epsilon = this.convergeEpsilon.getValue();
      p.aimHeight = this.aimHeight.getValue();
      p.speed = speed;
      p.gravity = gravity;
      p.maxStallTicks = this.maxStallTicks.getValue().intValue();
      p.horizontal = ProjectilePredictor.Horizontal.SIMULATED;
      p.vertical = this.verticalModel.is("Linear")
         ? ProjectilePredictor.Vertical.LINEAR
         : this.verticalModel.is("None") ? ProjectilePredictor.Vertical.NONE : ProjectilePredictor.Vertical.GRAVITY;
      this.latency.sample(MotionTracker.INSTANCE.clock(), this.rttTicks());
      double rtt = this.latency.roundTripTicks();
      releaseDelay = Double.isFinite(releaseDelay) ? Math.max(0.0, Math.min(10.0, releaseDelay)) : 0.0;
  // The observed target is one downstream trip old and use reaches the server one upstream trip later.
  // The target's own tab-list ping is not another travel time for our projectile.
      p.extraLeadTicks = PredictionLatency.leadTicks(releaseDelay, rtt, this.latencyComp.getValue());
      p.latencyUncertainty = this.latency.uncertaintyTicks();
      MinecraftMovementEnvironment environment = new MinecraftMovementEnvironment(target);
      p.simulation = PlayerMovementPredictor.forPlayer(target, track, p.maxStallTicks, environment);
      p.correctionEnvironment = environment;
      PlayerMovementSimulation shooterSimulation = PlayerMovementPredictor.local(mc.player);
      PlayerMovementSimulation.State shooter = shooterSimulation.stateAt(releaseDelay);
      double[] eye = new double[]{shooter.position().x(), shooter.position().y() + mc.player.getEyeHeight(), shooter.position().z()};
      boolean legacy = ProtocolUtil.isOlderThanOrEqual1_8();
      p.spawnSide = legacy ? ProjectilePhysics.SPAWN_SIDE : 0.0;
      p.fishingHook = fishingHook;
      p.legacyFishingHook = legacy;
      if (fishingHook && !legacy) {
         p.spawnDown = 0.0;
         p.spawnForward = 0.3;
      }
  // Native 26.2 throwables apply gravity/inertia before moving; arrows retain the older order.
      p.modernThrowable = ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_21_11)
         && gravity == ProjectilePhysics.GRAVITY_THROWABLE;
      if (!legacy && !fishingHook) {
         var actualVelocity = mc.player.getKnownMovement();
         p.inheritedX = releaseDelay == 0.0 ? actualVelocity.x : shooter.velocity().x();
         p.inheritedY = releaseDelay == 0.0 ? (mc.player.onGround() ? 0.0 : actualVelocity.y)
            : shooter.onGround() ? 0.0 : shooter.velocity().y();
         p.inheritedZ = releaseDelay == 0.0 ? actualVelocity.z : shooter.velocity().z();
         if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_21_11)) {
  // ServerPlayer stores received positional displacement as known movement, not post-drag velocity.
            var movement = MotionTracker.INSTANCE.localMovement();
            if (releaseDelay > 0.0) {
               var before = shooterSimulation.stateAt(Math.max(0.0, releaseDelay - 1.0)).position();
               double interval = Math.min(1.0, releaseDelay);
               movement = new net.minecraft.world.phys.Vec3((shooter.position().x() - before.x()) / interval,
                  (shooter.position().y() - before.y()) / interval, (shooter.position().z() - before.z()) / interval);
            }
            p.inheritedX = movement.x;
            p.inheritedY = (releaseDelay == 0.0 ? mc.player.onGround() : shooter.onGround()) ? 0.0 : movement.y;
            p.inheritedZ = movement.z;
         }
      }
      this.corrector.minSamples = this.residualMinSamples.getValue().intValue();
      this.corrector.maxCorrection = this.residualMaxCorrection.getValue();
      ProjectilePredictor.Prediction r = ProjectilePredictor.predict(
         eye, track, p, rtt, this.residualLearning.get() ? this.corrector : null
      );
      if (r != null && p.horizontal == ProjectilePredictor.Horizontal.SIMULATED) r.confidence *= environment.quality();
  // 未收敛的迭代点会偏离目标几十厘米，属于"算不准"而不是"能用的解"，不能拿去出手。
      return r != null && r.converged ? r : null;
   }

  /** 1.21 起 use 包自带朝向；更早的服务端只认最近一次移动包里的朝向，必须先自己把转身发出去。 */
   public static boolean usePacketCarriesRotation() {
      return ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_21);
   }

  /**
  * 1.21 起 use 包自带 yaw/pitch，服务端直接用包里的朝向。
  * 1.21 以前 use 包无朝向，服务端用上一 tick 移动包里的朝向。
  * waitTick > 1 保证 rotate() 在上一 tick 已跑过，RotationUtil.onPacket 把 currentRotation 注入了
  * 上一 tick 的移动包，服务端已知正确朝向，不需要再发多余的 Rot 包。
  * 额外发一个 Rot 包会在同 tick 内出现两个移动包，触发 Grim Timer 检测并被拉回（弹位），
  * 表现为"只要一转头就弹"。
  */
   private boolean dispatchAimRotation() {
      if (mc.player == null) {
         return false;
      }
      if (usePacketCarriesRotation()) {
         return true;
      }
  // Pre-1.21: aim rotation was already committed in the previous tick's normal move packet.
  // Just confirm rotate() has set a valid currentRotation; do NOT send an extra Rot packet.
      float[] rotation = RotationUtil.currentRotation;
      return rotation != null && rotation.length >= 2
         && Float.isFinite(rotation[0]) && Float.isFinite(rotation[1]);
   }

  /** Verify the effective use-packet rotation as well as the solved trajectory before an automatic use. */
   public boolean canUsePrediction(Player target, ProjectilePredictor.Prediction shot) {
      if (mc.player == null || mc.level == null || target == null || shot == null || !shot.converged
         || shot.launchEye == null || shot.pathParams == null
         || !Double.isFinite(shot.x) || !Double.isFinite(shot.y) || !Double.isFinite(shot.z)
         || !Float.isFinite(shot.yaw) || !Float.isFinite(shot.pitch)
         || !Double.isFinite(shot.flightTicks) || shot.flightTicks <= 0.0) return false;
  // Before 1.21 use packets have no rotation. Only a dispatched movement rotation is authoritative.
      float[] rotation = usePacketCarriesRotation() ? RotationUtil.currentRotation : RotationUtil.serverRotation;
      float yaw = rotation != null && rotation.length >= 2 ? rotation[0] : mc.player.getYRot();
      float pitch = rotation != null && rotation.length >= 2 ? rotation[1] : mc.player.getXRot();
      if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return false;
      double distance = Math.max(1.0, Math.sqrt(mc.player.distanceToSqr(shot.x, shot.y, shot.z)));
      double yawTolerance = Math.max(0.3, Math.toDegrees(Math.atan2(target.getBbWidth() * 0.4, distance)));
      double pitchTolerance = Math.max(0.3, Math.toDegrees(Math.atan2(target.getBbHeight() * 0.35, distance)));
      if (Math.abs(Mth.wrapDegrees(yaw - shot.yaw)) > yawTolerance || Math.abs(pitch - shot.pitch) > pitchTolerance) return false;
      ProjectilePredictor.Prediction actual = new ProjectilePredictor.Prediction();
      actual.yaw = yaw;
      actual.pitch = pitch;
      actual.flightTicks = shot.flightTicks;
      double x = shot.x - shot.corrX;
      double y = shot.y - shot.corrY - target.getBbHeight() * shot.pathParams.aimHeight;
      double z = shot.z - shot.corrZ;
      if (shot.pathParams.simulation != null) {
         var feet = shot.pathParams.simulation.stateAt(shot.flightTicks + shot.pathParams.extraLeadTicks + shot.sampleAgeTicks).position();
         x = feet.x();
         y = feet.y();
         z = feet.z();
      }
      AABB shape = target.getBoundingBox();
      AABB futureBody = new AABB(x + shape.minX - target.getX(), y, z + shape.minZ - target.getZ(),
         x + shape.maxX - target.getX(), y + shape.getYsize(), z + shape.maxZ - target.getZ());
      return ProjectilePathValidator.isClearAndHits(mc.level, mc.player, shot.launchEye, actual, shot.pathParams, futureBody);
   }

   private double rttTicks() {
      PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
      return info == null ? 0.0 : Math.max(0, Math.min(1000, info.getLatency())) / 50.0;
   }

   private void recordSample(Player target, ProjectilePredictor.Prediction p) {
      if (!this.residualLearning.get() || p == null || !p.converged || p.features == null || this.pending.size() >= 64) {
         return;
      }

      MotionTracker.Track t = MotionTracker.INSTANCE.get(target);
      if (t == null) {
         return;
      }

      PendingSample s = new PendingSample();
      s.entityId = target.getId();
  // Incoming truth is delayed by the same downstream trip. Local sample age is already elapsed.
      s.dueClock = MotionTracker.INSTANCE.clock() + Math.max(1L, Math.round(p.baseLeadTicks - p.sampleAgeTicks));
      s.track = t;
      s.generation = t.generation();
      s.baseX = p.baseX;
      s.baseY = p.baseY;
      s.baseZ = p.baseZ;
      s.aimOffset = t.height * this.aimHeight.getValue();
      s.frameX = p.frameX;
      s.frameZ = p.frameZ;
      s.features = p.features;
      this.pending.addLast(s);
   }

   private void resolveSamples() {
      long now = MotionTracker.INSTANCE.clock();
      Iterator<PendingSample> it = this.pending.iterator();
      while (it.hasNext()) {
         PendingSample s = it.next();
         if (s.dueClock > now) {
            continue;
         }

         it.remove();
         Entity e = mc.level.getEntity(s.entityId);
         MotionTracker.Track t = e instanceof Player ep ? MotionTracker.INSTANCE.get(ep) : null;
  // 目标消失 / 死了 / 刚被打（击退污染位置）/ 过期太久：丢弃
         if (t == null || t != s.track || t.generation() != s.generation || !e.isAlive()
            || t.hurtTime >= 8 || t.positionAgeTicks > 0 || now - s.dueClock > 3 || t.lastClock() != now) {
            continue;
         }

         double[] truth = t.pos();
         double dx = truth[0] - s.baseX;
         double dy = truth[1] + s.aimOffset - s.baseY;
         double dz = truth[2] - s.baseZ;
         if (dx * dx + dy * dy + dz * dz > 36.0) {
            continue;
         }

         double along = dx * s.frameX + dz * s.frameZ;
         double lateral = -dx * s.frameZ + dz * s.frameX;
         this.corrector.update(s.features, new double[]{along, lateral, dy});
         if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.AUTO_PROJECTILE) && this.corrector.samples() % 40 == 0) {
            Client.LOGGER.info(
               "[AutoProjectile] residual samples={} ready={} errBase={} errCorr={} w_along={}",
               this.corrector.samples(),
               this.corrector.ready(),
               String.format("%.3f", this.corrector.errBase()),
               String.format("%.3f", this.corrector.errCorr()),
               java.util.Arrays.toString(this.corrector.weights()[0])
            );
         }
      }
   }

   private void updatePrediction() {
      this.lastPrediction = null;
      if (mc.level == null) {
         return;
      }

      MotionTracker.INSTANCE.tick();
      this.resolveSamples();
      if (this.target == null) {
         return;
      }

  // 不再要求直线视线：抛物线可越过挡住视线的方块，弹道是否畅通由 canUsePrediction 的完整路径检查决定
      this.lastPrediction = this.predictFor(this.target, ProjectilePhysics.SPEED_THROWABLE, ProjectilePhysics.GRAVITY_THROWABLE,
         Math.max(0, 2 - this.waitTick), false, false);
      if (this.predictor.is("Iterative") && this.lastPrediction != null && this.passiveLearning.get() && ++this.passiveTick >= 4) {
  // 不扔也能学：预测"目标 lead tick 后在哪"，到时对答案
         this.passiveTick = 0;
         this.recordSample(this.target, this.lastPrediction);
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null || mc.level == null || mc.gameMode == null) return;
      if (this.shouldPauseForUse()) {
         this.interruptForUse();
         return;
      }
      boolean usingProjectile = mc.player.isUsingItem()
            && !mc.player.getMainHandItem().isEmpty()
            && (mc.player.getMainHandItem().getItem() instanceof SnowballItem || mc.player.getMainHandItem().getItem() instanceof EggItem)
         || this.projectileInUse;
      Player nextTarget = PlayerUtil.getTarget(this.range.getValue().floatValue());
      if (nextTarget != this.target) this.waitTick = 0;
      this.target = nextTarget;
      this.updatePrediction();
      if (this.lastPrediction == null && !this.projectileInUse) {
         this.waitTick = 0;
         if (this.wasThrowing) {
            this.restoreSlot();
            SpoofSlotComponent.stopSpoofing(this);
            this.wasThrowing = false;
         }
         return;
      }
      if (PingSpoofComponent.packets.isEmpty() && this.getModule(ChestStealer.class).tick <= 0 && !Clutch.isWorking()) {
         if (this.target == null && this.wasThrowing) {
            this.restoreSlot();
            SpoofSlotComponent.stopSpoofing(this);
            this.wasThrowing = false;
         }

         if (!this.getModule(Scaffold.class).isEnabled()
            && this.getModule(KillAura.class).target == null
            && !this.isEnabled(Stuck.class)
            && this.target != null
            && !mc.player.isUsingItem()) {
            if (this.target != null && (RotationUtil.getRotationDifference(this.target) <= this.fov.getValue() || this.fov.getValue() == 180.0F)) {
  // 不常驻瞄人：只在真正要扔的那几个 tick 里转头，平时把视角还给玩家。
               if (usingProjectile) {
                  if (this.projectilePullTimer.hasTimeElapsed(this.switchBackDelay.getValue().longValue()) || this.switchBackDelay.getValue() == 0.0F) {
                     if (this.switchBack != -1 && mc.player.getInventory().getSelectedSlot() != this.switchBack) {
                        mc.gameMode.ensureHasSentCarriedItem();
                     } else {
                        this.stopUsing();
                     }

                     SpoofSlotComponent.stopSpoofing(this);
                     this.switchBack = -1;
                     this.projectileInUse = false;
                  }
               } else {
                  if (mc.player.getMainHandItem().isEmpty()
                     || !(mc.player.getMainHandItem().getItem() instanceof SnowballItem) && !(mc.player.getMainHandItem().getItem() instanceof EggItem)) {
                     int projectile = this.findProjectile();
                     if (projectile == -1) {
                        return;
                     }

                     SpoofSlotComponent.startSpoofing(this, projectile - 36);
                     mc.gameMode.ensureHasSentCarriedItem();
                  }

                  this.throwProjectile();
                  this.wasThrowing = true;
               }
            }

            if ((this.projectilePullTimer.hasTimeElapsed(this.switchBackDelay.getValue().longValue()) || this.switchBackDelay.getValue() == 0.0F)
               && this.wasThrowing) {
               if (this.switchBack != -1 && mc.player.getInventory().getSelectedSlot() != this.switchBack) {
                  mc.player.getInventory().setSelectedSlot(this.switchBack);
                  mc.gameMode.ensureHasSentCarriedItem();
               } else {
                  this.stopUsing();
               }

               SpoofSlotComponent.stopSpoofing(this);
               this.switchBack = -1;
               this.projectileInUse = false;
               this.wasThrowing = false;
            }
         } else {
            this.waitTick = 0;
            if (this.wasThrowing) {
               this.restoreSlot();
               SpoofSlotComponent.stopSpoofing(this);
               this.wasThrowing = false;
            }
         }
      }
   }

  /**
  * 1.8 wrote inventory.currentItem = switchBack even when it was -1 (getCurrentItem then just returned null);
  * 26.2 setSelectedSlot throws for -1, which skipped stopSpoofing and left wasThrowing set, so the module threw every tick.
  */
   private void restoreSlot() {
      if (this.switchBack >= 0 && this.switchBack < 9) {
         mc.player.getInventory().setSelectedSlot(this.switchBack);
      }
   }

  /** 1.8 EntityPlayer.stopUsingItem(): 通知物品松手 + 清掉使用状态（客户端本地，不发包）。 */
   private void stopUsing() {
      mc.player.releaseUsingItem();
      mc.player.stopUsingItem();
   }

   private int findProjectile() {
      for (int i = 36; i < 45; i++) {
         ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
         if (!stack.isEmpty() && (stack.getItem() == Items.SNOWBALL || stack.getItem() == Items.EGG)) {
            return i;
         }
      }

      return -1;
   }

   private void throwProjectile() {
      if (this.shouldPauseForUse()) {
         this.interruptForUse();
         return;
      }
      int projectile = this.findProjectile();
      if (projectile == -1 || this.lastPrediction == null) {
         this.waitTick = 0;
         return;
      }
  // 默认 0 = 不拦；调高后预测不可信时不出手（转头照常）
      if (this.predictor.is("Iterative")
         && this.minThrowConfidence.getValue() > 0.0F
         && (this.lastPrediction == null || this.lastPrediction.confidence < this.minThrowConfidence.getValue())) {
         return;
      }

      if (this.delayTimer.hasTimeElapsed(this.delay.getValue().longValue())) {
  // 投掷窗口内才转头（每 tick 重新瞄准，出手前的等待 tick 也是从这里开始的）。
         if (!this.rotate()) return;

         mc.player.getInventory().setSelectedSlot(projectile - 36);
         this.projectilePullTimer.reset();
         if (this.waitTick > 1) {
  // 1.21 以前服务端按最近移动包朝向投掷：先把这 tick 的瞄准发出去，再按实际生效朝向校验弹道
            if (!this.dispatchAimRotation()) {
               this.waitTick = 0;
               return;
            }
            if (!this.canUsePrediction(this.target, this.lastPrediction)) {
               if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.AUTO_PROJECTILE)) {
                  Client.LOGGER.info("[AutoProjectile] skip: path blocked or rotation mismatch {}", this.lastPrediction);
               }
               return;
            }
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            this.recordSample(this.target, this.lastPrediction);
            if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.AUTO_PROJECTILE) && this.lastPrediction != null) {
               Client.LOGGER.info("[AutoProjectile] throw {}", this.lastPrediction);
            }

            this.projectileInUse = true;
            this.delayTimer.reset();
            this.waitTick = 0;
         } else {
            this.waitTick++;
         }
      }
   }

   private boolean rotate() {
  // A failed/obstructed solution must not silently become an unchecked legacy shot.
      if (this.lastPrediction == null) return false;
      ProjectilePredictor.Prediction p = this.predictor.is("Iterative") ? this.lastPrediction : null;
      float[] finalRotation = p != null && !Float.isNaN(p.yaw) && !Float.isNaN(p.pitch)
         ? new float[]{p.yaw, Mth.clamp(p.pitch, -90.0F, 90.0F)}
         : RotationUtil.faceTrajectory(this.target, true, this.predictSize.getValue(), 0.03F, 0.5F);
      if (!Float.isFinite(finalRotation[0]) || !Float.isFinite(finalRotation[1])) return false;
      if (this.customRotationSetting.get()) {
         RotationUtil.setRotation(
            finalRotation,
            this.smoothMode.getValue(),
            this.moveFix.get()
               ? (Objects.equals(this.moveFixMode.getValue(), "Silent") ? MovementCorrection.SILENT : MovementCorrection.STRICT)
               : MovementCorrection.OFF,
            this.minYawRotSpeed.getValue(),
            this.maxYawRotSpeed.getValue(),
            this.minPitchRotSpeed.getValue(),
            this.maxPitchRotSpeed.getValue(),
            this.bezierP0.getValue(),
            this.bezierP1.getValue(),
            this.bezierP2.getValue(),
            this.bezierP3.getValue(),
            this.bezierP4.getValue(),
            this.bezierP5.getValue(),
            this.bezierP6.getValue(),
            this.bezierP7.getValue(),
            this.elasticity.getValue(),
            this.dampingFactor.getValue(),
            1,
            this.smoothlyResetRotation.get()
         );
      } else {
         RotationUtil.setRotation(
            finalRotation,
            this.moveFix.get()
               ? (Objects.equals(this.moveFixMode.getValue(), "Silent") ? MovementCorrection.SILENT : MovementCorrection.STRICT)
               : MovementCorrection.OFF,
            1
         );
      }
      this.ownedRotation = RotationUtil.currentRotation;
      return true;
   }
}
