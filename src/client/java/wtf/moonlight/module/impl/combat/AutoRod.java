package wtf.moonlight.module.impl.combat;

import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.Objects;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePredictor;
import wtf.moonlight.module.impl.combat.projectile.UseActionPause;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "AutoRod",
   category = Categor.Combat
)
public class AutoRod extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   private final ListValue mode = new ListValue("Mode", new String[]{"Silent", "Always"}, "Silent", this);
   private final SliderValue range = new SliderValue("Range", 8.0F, 1.0F, 20.0F, 1.0F, this);
   private final SliderValue fov = new SliderValue("FOV", 180.0F, 1.0F, 180.0F, this);

  // ---- Timing ----
   private final LabelValue groupTiming = this.group("Timing");
   private final BoolValue attackFilter = new BoolValue("Attack Filter", true, this);
   private final SliderValue attackPause = new SliderValue("Attack Pause", 350.0F, 0.0F, 2000.0F, 25.0F, this, this.attackFilter::get);
   private final SliderValue delay = new SliderValue("Delay", 100.0F, 0.0F, 2000.0F, 25.0F, this);

  // ---- Rotation ----
   private final LabelValue groupRotation = this.group("Rotation");
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this);
   private final ListValue smoothMode = new ListValue(
      "Rotation Smoothing", RotationUtil.smoothModes, RotationUtil.smoothModes[0], this, this.customRotationSetting::get
   );
   public final BoolValue smoothlyResetRotation = new BoolValue("Smoothly Reset Rotation", true, this, this.customRotationSetting::get);
   private final BoolValue moveFix = new BoolValue("Move Fix", true, this);
   public final ListValue moveFixMode = new ListValue("Move Fix Mode", new String[]{"Silent", "Strict"}, "Silent", this);

  // ---- Speeds ----
   private final LabelValue groupSpeeds = this.group("Speeds");
   private final SliderValue minYawRotSpeed = new SliderValue("Min Yaw Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue minPitchRotSpeed = new SliderValue("Min Pitch Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxYawRotSpeed = new SliderValue("Max Yaw Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxPitchRotSpeed = new SliderValue("Max Pitch Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);

  // ---- Bezier ----
   private final LabelValue groupBezier = this.group("Bezier");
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

   private final TimerUtil delayTimer = new TimerUtil();
   private final TimerUtil castTimer = new TimerUtil();
   private int switchBack = -1;
   private long castTimeout;
   private long recastDelay;
   private FishingHook castHook;
   private Player castTarget;
   private double predictedFlightTicks = 10.0;
   private int flightLimitTicks;
   private int syncGraceTicks;
   private int missSinceTick = -1;
   private boolean legacyCast;
   private int legacyAttachmentTicks;
   private volatile long lastAttackAt;
   private Player target;
   private ProjectilePredictor.Prediction castPrediction;
   private final UseActionPause usePause = new UseActionPause();
   private float[] ownedRotation;

   @Override
   public void onEnable() {
      this.usePause.reset();
      this.resetCast();
   }

   @Override
   public void onDisable() {
      RotationUtil.releaseRotation(this.ownedRotation);
      this.ownedRotation = null;
      this.usePause.reset();
      this.restoreSlot();
      this.resetCast();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      RotationUtil.releaseRotation(this.ownedRotation);
      this.ownedRotation = null;
      this.usePause.reset();
      SpoofSlotComponent.stopSpoofing(this);
      this.resetCast();
   }

   private void resetCast() {
      this.switchBack = -1;
      this.recastDelay = 0L;
      this.castHook = null;
      this.castTarget = null;
      this.missSinceTick = -1;
      this.legacyAttachmentTicks = 0;
      this.lastAttackAt = 0L;
      this.target = null;
      this.castPrediction = null;
      this.delayTimer.reset();
   }

   @EventTarget
   @EventPriority(0)
   public void onRightClick(RightClickEvent event) {
      boolean releaseAim = RotationUtil.ownsRotation(this.ownedRotation);
      this.usePause.onUse();
      this.interruptForUse();
      if (releaseAim && mc.player != null && mc.level != null && mc.getCameraEntity() != null) {
         mc.hitResult = mc.player.raycastHitResult(1.0F, mc.getCameraEntity());
         mc.crosshairPickEntity = mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit ? hit.getEntity() : null;
      }
   }

   private boolean shouldPauseForUse() {
      return this.usePause.shouldPause(mc.gui.screen() != null || mc.options.keyUse.isDown()
         || mc.player.isUsingItem() || mc.player.isHandsBusy() || mc.gameMode.isDestroying());
   }

   private void interruptForUse() {
      RotationUtil.releaseRotation(this.ownedRotation);
      this.ownedRotation = null;
      SpoofSlotComponent.stopSpoofing(this);
  // Never retrieve an in-flight hook or select an old slot while yielding to the user.
      this.switchBack = -1;
      this.castHook = null;
      this.castTarget = null;
      this.target = null;
      this.castPrediction = null;
      this.missSinceTick = -1;
      this.legacyAttachmentTicks = 0;
      this.delayTimer.reset();
   }

   @EventTarget
   @EventPriority(1001)
   public void onAttack(AttackEvent event) {
      if (!event.isCancelled()) {
         this.lastAttackAt = System.currentTimeMillis();
      }
   }

   @EventTarget
   @EventPriority(1001)
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING && !event.isCancelled()
         && event.getPacket() instanceof ServerboundAttackPacket) {
         this.lastAttackAt = System.currentTimeMillis();
      }
   }

   private boolean shouldPauseForAttack() {
      if (!this.attackFilter.get()) {
         return false;
      }
      if (mc.options.keyAttack.isDown()) {
         this.lastAttackAt = System.currentTimeMillis();
         return true;
      }
      return this.lastAttackAt != 0L && System.currentTimeMillis() - this.lastAttackAt < this.attackPause.getValue().longValue();
   }

   private void restoreSlot() {
      SpoofSlotComponent.stopSpoofing(this);
      if (this.switchBack != -1 && mc.player != null) {
         if (mc.player.getMainHandItem().getItem() instanceof FishingRodItem) {
            int slot = this.switchBack;
            if (mc.player.getInventory().getItem(slot).getItem() instanceof FishingRodItem) {
               slot = this.findSwitchBackSlot();
            }
            if (slot != -1) {
               mc.player.getInventory().setSelectedSlot(slot);
            }
         }
         if (mc.gameMode != null) {
            mc.gameMode.ensureHasSentCarriedItem();
         }
      }
      this.switchBack = -1;
      this.castHook = null;
      this.castTarget = null;
      this.missSinceTick = -1;
      this.legacyAttachmentTicks = 0;
      this.delayTimer.reset();
   }

   private boolean isLegacyHookAttached(FishingHook hook) {
      if (!this.legacyCast || this.castTarget == null || this.castTarget.isRemoved()) {
         return false;
      }
  // 1.8 does not synchronize a hooked-entity id. Its server instead places
  // the hook at the victim's attachment point. Use received positions,
  // since the modern client's local hook simulation can still be moving.
      var receivedHook = hook.getPositionCodec().getBase();
      var receivedTarget = this.castTarget.getPositionCodec().getBase();
      double dx = receivedHook.x - receivedTarget.x;
      double dz = receivedHook.z - receivedTarget.z;
      double dy = receivedHook.y - (receivedTarget.y + this.castTarget.getBbHeight() * 0.8);
      if (dx * dx + dz * dz <= 0.04 && Math.abs(dy) <= 0.25) {
         return ++this.legacyAttachmentTicks >= 2;
      }
      this.legacyAttachmentTicks = 0;
      return false;
   }

   private void updateCast() {
      FishingHook hook = mc.player.fishing;
      if (hook == null) {
  // A removed hook or a rejected cast must also release our slot owner.
         if (this.castHook != null || this.castTimer.hasTimeElapsed(this.castTimeout)) {
            this.restoreSlot();
         }
         return;
      }

      this.castHook = hook;
  // This field is populated from server entity metadata, not a local ray cast.
      if (hook.getHookedIn() != null || this.isLegacyHookAttached(hook) || hook.isRemoved()) {
         this.restoreSlot();
         return;
      }

      boolean missed = hook.onGround() || hook.horizontalCollision || hook.isInWater()
         || hook.tickCount >= this.flightLimitTicks;
      if (!missed && this.castTarget != null && !this.castTarget.isRemoved()
         && hook.tickCount >= Math.ceil(this.predictedFlightTicks)) {
         var offset = this.castTarget.getBoundingBox().getCenter().subtract(hook.position());
         var movement = hook.getDeltaMovement();
  // Once the hook has passed the player and is moving away, allow time
  // for a delayed server hit notification before declaring the miss.
         missed = offset.horizontalDistanceSqr() > 1.0
            && offset.x * movement.x + offset.z * movement.z < 0.0;
      }

      if (missed) {
         if (this.missSinceTick == -1) {
            this.missSinceTick = hook.tickCount;
         }
         if (hook.tickCount - this.missSinceTick >= this.syncGraceTicks) {
            this.restoreSlot();
         }
      } else {
         this.missSinceTick = -1;
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null || mc.level == null || mc.gameMode == null) {
         return;
      }

      if (this.shouldPauseForUse()) {
         this.interruptForUse();
         return;
      }

      boolean pauseForAttack = this.shouldPauseForAttack();
  // An in-flight cast finishes independently of target selection and attack
  // filtering. Keep the rod equipped until a confirmed hit or a missed shot.
      if (this.switchBack != -1) {
         this.updateCast();
         return;
      }
      if (pauseForAttack) {
         return;
      }

      this.target = PlayerUtil.getTarget(this.range.getValue().floatValue());
      if (this.target != null && !this.getModule(Scaffold.class).isEnabled()
         && this.getModule(KillAura.class).target == null
         && !this.isEnabled(Stuck.class)
         && mc.player.hasLineOfSight(this.target)
         && !mc.player.isUsingItem()
         && RenderUtil.isBBInFrustum(this.target.getBoundingBox())) {
         if (RotationUtil.getRotationDifference(this.target) <= this.fov.getValue() || this.fov.getValue() == 180.0F) {
            if (this.mode.is("Always") && this.findRod() != -1 && !this.rotate()) {
               return;
            }
            this.useRod();
         }
      }
   }

   private int findSwitchBackSlot() {
      int selected = mc.player.getInventory().getSelectedSlot();
      if (!(mc.player.getInventory().getItem(selected).getItem() instanceof FishingRodItem)) {
         return selected;
      }

      for (int slot = 0; slot < 9; slot++) {
         if (!(mc.player.getInventory().getItem(slot).getItem() instanceof FishingRodItem)) {
            return slot;
         }
      }

      return -1;
   }

   private int findRod() {
      for (int i = 36; i < 45; i++) {
         ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
         if (!stack.isEmpty() && stack.getItem() instanceof FishingRodItem) {
            return i;
         }
      }

      return -1;
   }

   private void useRod() {
      if (this.shouldPauseForUse()) {
         this.interruptForUse();
         return;
      }
      int projectile = this.findRod();
  // Using a rod with a live hook retrieves it and can consume durability.
  // A rod in the offhand prevents the server from discarding the hook on switch.
      if (projectile == -1 || mc.player.fishing != null || SpoofSlotComponent.isSpoofing()
         || mc.player.getOffhandItem().getItem() instanceof FishingRodItem) {
         return;
      }

      int switchBack = this.findSwitchBackSlot();
      if (switchBack == -1) {
         return;
      }
      if (!this.delayTimer.hasTimeElapsed(Math.max(this.delay.getValue().longValue(), this.recastDelay))) {
         return;
      }
      if (this.mode.is("Silent") && !this.rotate()) {
         return;
      }
      if (!this.getModule(AutoProjectile.class).canUsePrediction(this.target, this.castPrediction)) return;

      this.switchBack = switchBack;
      var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
      long ping = info == null ? 0L : Math.max(0, info.getLatency());
      this.legacyCast = ProtocolUtil.isOlderThanOrEqual1_8();
      this.castTimeout = 1000L + 2L * ping;
      this.recastDelay = 100L + ping;
      this.syncGraceTicks = (int)Math.min(40L, (this.legacyCast ? 7L : 2L) + (ping + 49L) / 50L);
      this.flightLimitTicks = Math.max(12, (int)Math.ceil(this.predictedFlightTicks * 1.5) + 6 + this.syncGraceTicks);
      this.castTarget = this.target;
      this.castHook = null;
      this.missSinceTick = -1;
      this.legacyAttachmentTicks = 0;
      boolean used = false;
      try {
         SpoofSlotComponent.startSpoofing(this, projectile - 36);
         this.castTimer.reset();
         this.delayTimer.reset();
         mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
  // ViaFabricPlus 1.8 can return PASS even after sending a valid cast.
         used = true;
      } finally {
         if (!used) {
            this.restoreSlot();
         }
      }
   }

   private boolean rotate() {
      var prediction = this.getModule(AutoProjectile.class).predictRodFor(this.target);
      this.castPrediction = prediction;
      if (prediction == null) return false;
      this.predictedFlightTicks = prediction.flightTicks;
      float[] finalRotation = new float[]{prediction.yaw, prediction.pitch};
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
      this.ownedRotation = RotationUtil.currentRotation;
      return true;
   }
}
