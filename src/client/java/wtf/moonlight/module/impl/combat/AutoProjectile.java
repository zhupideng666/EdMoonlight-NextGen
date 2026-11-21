package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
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
import wtf.moonlight.Client;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.projectile.MotionTracker;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePhysics;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePredictor;
import wtf.moonlight.module.impl.combat.projectile.ResidualCorrector;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "AutoProjectile",
   category = Categor.Combat
)
public class AutoProjectile extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Silent", "Always"}, "Silent", this);
   private final SliderValue fov = new SliderValue("FOV", 180.0F, 1.0F, 180.0F, this);
   private final SliderValue range = new SliderValue("Range", 8.0F, 1.0F, 20.0F, 1.0F, this);
   private final SliderValue delay = new SliderValue("Delay", 100.0F, 0.0F, 2000.0F, 25.0F, this);
   private final SliderValue switchBackDelay = new SliderValue("Switch Back Delay", 500.0F, 50.0F, 2000.0F, 25.0F, this);
   private final ListValue predictor = new ListValue("Predictor", new String[]{"Iterative", "Legacy"}, "Iterative", this);
   private final SliderValue predictSize = new SliderValue("Predict Size", 2.0F, 0.1F, 5.0F, 0.1F, this, () -> this.predictor.is("Legacy"));
   private final SliderValue maxIterations = new SliderValue("Max Iterations", 8.0F, 1.0F, 20.0F, 1.0F, this, () -> this.predictor.is("Iterative"));
   private final SliderValue convergeEpsilon = new SliderValue("Converge Epsilon", 0.02F, 0.005F, 0.2F, 0.005F, this, () -> this.predictor.is("Iterative"));
   private final ListValue horizontalModel = new ListValue(
      "Horizontal Model", new String[]{"Linear", "Accel"}, "Linear", this, () -> this.predictor.is("Iterative")
   );
   private final ListValue verticalModel = new ListValue(
      "Vertical Model", new String[]{"Gravity", "Linear", "None"}, "Gravity", this, () -> this.predictor.is("Iterative")
   );
   private final SliderValue aimHeight = new SliderValue("Aim Height", 0.5F, 0.1F, 0.9F, 0.05F, this, () -> this.predictor.is("Iterative"));
   private final SliderValue latencyComp = new SliderValue("Latency Comp", 1.0F, 0.0F, 1.5F, 0.05F, this, () -> this.predictor.is("Iterative"));
   private final SliderValue maxStallTicks = new SliderValue("Max Stall Ticks", 3.0F, 0.0F, 8.0F, 1.0F, this, () -> this.predictor.is("Iterative"));
   private final SliderValue minThrowConfidence = new SliderValue(
      "Min Throw Confidence", 0.0F, 0.0F, 0.95F, 0.05F, this, () -> this.predictor.is("Iterative")
   );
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
   private final BoolValue predictLog = new BoolValue("Predict Log", false, this, () -> this.predictor.is("Iterative"));
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this);
   private final ListValue smoothMode = new ListValue(
      "Rotations Smooth", RotationUtil.smoothModes, RotationUtil.smoothModes[0], this, this.customRotationSetting::get
   );
   private final SliderValue minYawRotSpeed = new SliderValue("Min Yaw Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue minPitchRotSpeed = new SliderValue("Min Pitch Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxYawRotSpeed = new SliderValue("Max Yaw Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxPitchRotSpeed = new SliderValue("Max Pitch Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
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
   public final BoolValue smoothlyResetRotation = new BoolValue("Smoothly Reset Rotation", true, this, this.customRotationSetting::get);
   private final BoolValue moveFix = new BoolValue("Move Fix", true, this);
   public final ListValue moveFixMode = new ListValue("Move Fix Mode", new String[]{"Silent", "Strict"}, "Silent", this);
   private final TimerUtil projectilePullTimer = new TimerUtil();
   private final TimerUtil delayTimer = new TimerUtil();
   private boolean projectileInUse;
   private int switchBack;
   private Player target;
   private boolean wasThrowing;
   private int waitTick = 0;
   private final ResidualCorrector corrector = new ResidualCorrector();
   private final ArrayDeque<PendingSample> pending = new ArrayDeque<>();
   private ProjectilePredictor.Prediction lastPrediction;
   private int passiveTick;
   private int budgetCooldown;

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
   }

   @Override
   public void onDisable() {
      SpoofSlotComponent.stopSpoofing(this);
      this.pending.clear();
      this.lastPrediction = null;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.corrector.reset();
      this.pending.clear();
      this.lastPrediction = null;
   }

   /** 最近一次 onUpdate 给当前目标算出的预测（未启用 / 无解 / Legacy 时为 null）。 */
   public ProjectilePredictor.Prediction getLastPrediction() {
      return this.lastPrediction;
   }

   /**
    * 用本模块的预测设置给任意玩家算一次弹道预测（AimAssist 等复用）。
    * speed/gravity 为弹射物参数；无解或样本不足返回 null。
    */
   public ProjectilePredictor.Prediction predictFor(Player target, double speed, double gravity) {
      if (mc.player == null || target == null || this.budgetCooldown > 0) {
         return null;
      }

      MotionTracker.INSTANCE.tick();
      ProjectilePredictor.Params p = new ProjectilePredictor.Params();
      p.maxIterations = this.maxIterations.getValue().intValue();
      p.epsilon = this.convergeEpsilon.getValue();
      p.aimHeight = this.aimHeight.getValue();
      p.speed = speed;
      p.gravity = gravity;
      p.maxStallTicks = this.maxStallTicks.getValue().intValue();
      p.horizontal = this.horizontalModel.is("Accel") ? ProjectilePredictor.Horizontal.ACCEL : ProjectilePredictor.Horizontal.LINEAR;
      p.vertical = this.verticalModel.is("Linear")
         ? ProjectilePredictor.Vertical.LINEAR
         : this.verticalModel.is("None") ? ProjectilePredictor.Vertical.NONE : ProjectilePredictor.Vertical.GRAVITY;
      double rtt = this.rttTicks();
      // 1 tick：转头和出手之间固定隔一 tick（throwProjectile 的 waitTick）；看到的服务端位置晚单程、弹丸生成又晚单程 ≈ 一个往返
      p.extraLeadTicks = 1.0 + Math.min(10.0, rtt * this.latencyComp.getValue());
      // 出手时（下一 tick）自己的眼睛位置
      double[] eye = new double[]{
         mc.player.getX() + (mc.player.getX() - mc.player.xo),
         mc.player.getY() + mc.player.getEyeHeight() + (mc.player.getY() - mc.player.yo),
         mc.player.getZ() + (mc.player.getZ() - mc.player.zo)
      };
      this.corrector.minSamples = this.residualMinSamples.getValue().intValue();
      this.corrector.maxCorrection = this.residualMaxCorrection.getValue();
      ProjectilePredictor.Prediction r = ProjectilePredictor.predict(
         eye, MotionTracker.INSTANCE.get(target), p, rtt, this.residualLearning.get() ? this.corrector : null
      );
      if (r != null && r.nanos > p.budgetNanos) {
         // 超预算：本次结果降为不可信，接下来 20 tick 不再算（调用方回退）
         this.budgetCooldown = 20;
         r.confidence = 0.0;
      }

      return r;
   }

   private double rttTicks() {
      PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
      return info == null ? 0.0 : Math.max(0, Math.min(1000, info.getLatency())) / 50.0;
   }

   private void recordSample(Player target, ProjectilePredictor.Prediction p) {
      if (!this.residualLearning.get() || p == null || p.features == null || this.pending.size() >= 64) {
         return;
      }

      MotionTracker.Track t = MotionTracker.INSTANCE.get(target);
      if (t == null) {
         return;
      }

      PendingSample s = new PendingSample();
      s.entityId = target.getId();
      // 预测点是服务端在 leadTicks 后的位置；本地看到的服务端位置本身晚单程，减掉的单程已含在 leadTicks 里，故按 leadTicks 结算
      s.dueClock = MotionTracker.INSTANCE.clock() + Math.max(1L, Math.round(p.leadTicks));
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
         if (t == null || !e.isAlive() || t.hurtTime >= 8 || now - s.dueClock > 3 || t.lastClock() != now) {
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
         if (this.predictLog.get() && this.corrector.samples() % 40 == 0) {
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
      if (this.budgetCooldown > 0) {
         this.budgetCooldown--;
      }

      this.lastPrediction = null;
      if (!this.predictor.is("Iterative") || mc.level == null) {
         return;
      }

      MotionTracker.INSTANCE.tick();
      this.resolveSamples();
      if (this.target == null) {
         return;
      }

      this.lastPrediction = this.predictFor(this.target, ProjectilePhysics.SPEED_THROWABLE, ProjectilePhysics.GRAVITY_THROWABLE);
      if (this.lastPrediction != null && this.passiveLearning.get() && ++this.passiveTick >= 4) {
         // 不扔也能学：预测"目标 lead tick 后在哪"，到时对答案
         this.passiveTick = 0;
         this.recordSample(this.target, this.lastPrediction);
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      boolean usingProjectile = mc.player.isUsingItem()
            && !mc.player.getMainHandItem().isEmpty()
            && (mc.player.getMainHandItem().getItem() instanceof SnowballItem || mc.player.getMainHandItem().getItem() instanceof EggItem)
         || this.projectileInUse;
      this.target = PlayerUtil.getTarget(this.range.getValue().floatValue());
      this.updatePrediction();
      if (PingSpoofComponent.packets.isEmpty() && this.getModule(ChestStealer.class).tick <= 0 && !Clutch.isWorking()) {
         if (this.target == null && this.wasThrowing) {
            this.restoreSlot();
            SpoofSlotComponent.stopSpoofing(this);
            this.wasThrowing = false;
         }

         if (!this.getModule(Scaffold.class).isEnabled()
            && this.getModule(KillAura.class).target == null
            && !this.isEnabled(Stuck.class)
            && this.target != null && mc.player.hasLineOfSight(this.target)
            && !mc.player.isUsingItem()) {
            if (this.target != null && (RotationUtil.getRotationDifference(this.target) <= this.fov.getValue() || this.fov.getValue() == 180.0F)) {
               if (this.mode.is("Always") && this.findProjectile() != -1) {
                  this.rotate();
               }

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
      int projectile = this.findProjectile();
      // 默认 0 = 不拦；调高后预测不可信时不出手（转头照常）
      if (this.predictor.is("Iterative")
         && this.minThrowConfidence.getValue() > 0.0F
         && (this.lastPrediction == null || this.lastPrediction.confidence < this.minThrowConfidence.getValue())) {
         return;
      }

      if (this.delayTimer.hasTimeElapsed(this.delay.getValue().longValue())) {
         if (this.mode.is("Silent")) {
            this.rotate();
         }

         mc.player.getInventory().setSelectedSlot(projectile - 36);
         this.projectilePullTimer.reset();
         if (this.waitTick > 1) {
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            this.recordSample(this.target, this.lastPrediction);
            if (this.predictLog.get() && this.lastPrediction != null) {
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

   private void rotate() {
      // 迭代预测无解（射程外 / 样本不足 / 超预算冷却）时回退到原来的单次公式
      ProjectilePredictor.Prediction p = this.predictor.is("Iterative") ? this.lastPrediction : null;
      float[] finalRotation = p != null && !Float.isNaN(p.yaw) && !Float.isNaN(p.pitch)
         ? new float[]{p.yaw, Mth.clamp(p.pitch, -90.0F, 90.0F)}
         : RotationUtil.faceTrajectory(this.target, true, this.predictSize.getValue(), 0.03F, 0.5F);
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
            this.smoothlyResetRotation.get()
         );
      } else {
         RotationUtil.setRotation(
            finalRotation,
            this.moveFix.get()
               ? (Objects.equals(this.moveFixMode.getValue(), "Silent") ? MovementCorrection.SILENT : MovementCorrection.STRICT)
               : MovementCorrection.OFF
         );
      }
   }
}
