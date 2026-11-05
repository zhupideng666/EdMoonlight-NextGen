package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;
import java.util.Objects;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.RandomUtils;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.Client;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.module.impl.movement.Blink;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.player.BedNuker;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;

@ModuleInfo(
   name = "KillAura",
   category = Categor.Combat,
   key = 19
)
public class KillAura extends Module {
   private final ListValue priority = new ListValue("Priority", new String[]{"Range", "Armor", "Health", "HurtTime", "FOV"}, "Health", this);
   private final ListValue mode = new ListValue("Mode", new String[]{"Switch", "Single"}, "Switch", this);
   public final SliderValue switchDelayValue = new SliderValue("SwitchDelay", 15.0F, 0.0F, 20.0F, this, () -> this.mode.is("Switch"));
   private final ListValue aimMode = new ListValue("Aim Position", new String[]{"Head", "Torso", "Legs", "Nearest", "Test"}, "Nearest", this);
   private final BoolValue inRange = new BoolValue("Rotation In Range", false, this);
   private final SliderValue minAimRange = new SliderValue("Lowest Aim Range", 1.0F, 0.0F, 1.0F, 0.05F, this, this.inRange::get);
   private final SliderValue maxAimRange = new SliderValue("Highest Aim Range", 1.0F, 0.0F, 1.0F, 0.05F, this, this.inRange::get);
   private final SliderValue fov = new SliderValue("FOV", 180.0F, 1.0F, 180.0F, this);
   private final BoolValue heuristics = new BoolValue("Heuristics", false, this);
   private final BoolValue bruteforce = new BoolValue("Bruteforce", true, this);
   private final BoolValue smartVec = new BoolValue("Smart Vec", true, this);
   private final BoolValue smartRotation = new BoolValue("Smart Rotation", true, this);
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this);
   private final ListValue smoothMode = new ListValue(
      "Rotations Smooth",
      RotationUtil.smoothModes,
      RotationUtil.smoothModes[0],
      this,
      () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get()
   );
   private final SliderValue minYawRotSpeed = new SliderValue(
      "Min Yaw Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get()
   );
   private final SliderValue minPitchRotSpeed = new SliderValue(
      "Min Pitch Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get()
   );
   private final SliderValue maxYawRotSpeed = new SliderValue(
      "Max Yaw Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get()
   );
   private final SliderValue maxPitchRotSpeed = new SliderValue(
      "Max Pitch Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get()
   );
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
   private final SliderValue keepLength = new SliderValue("Keep Length", 1.0F, 0.0F, 20.0F, 1.0F, this);
   public final BoolValue smoothlyResetRotation = new BoolValue(
      "Smoothly Reset Rotation", true, this, () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get()
   );
   private final BoolValue randomize = new BoolValue("Randomize", false, this);
   public final ListValue randomizerot = new ListValue("RandomizeRotation", new String[]{"Random", "Advanced"}, "Noise", this, this.randomize::get);
   public final SliderValue yawStrength = new SliderValue(
      "YawStrength", 5.0F, 1.0F, 35.0F, this, () -> this.randomize.get() && this.randomizerot.is("Random") || this.randomizerot.is("RandomSecure")
   );
   public final SliderValue pitchStrength = new SliderValue(
      "PitchStrength", 5.0F, 1.0F, 35.0F, this, () -> this.randomize.get() && this.randomizerot.is("Random") || this.randomizerot.is("RandomSecure")
   );
   public final MultiBoolValue rdadvanceaddons = new MultiBoolValue(
      "Random Addons", Arrays.asList(new BoolValue("Sin Cos Random", true), new BoolValue("Randomize", false)), this, this.randomize::get
   );
   public final SliderValue frequency = new SliderValue(
      "SpeedSinCos", 1.5F, 0.0F, 5.0F, 0.01F, this, () -> this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Sin Cos Random")
   );
   public final SliderValue yStrengthAimPattern = new SliderValue(
      "YStrengthAmplitudeSinCos", 3.5F, 0.0F, 15.0F, 0.01F, this, () -> this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Sin Cos Random")
   );
   public final SliderValue xStrengthAimPattern = new SliderValue(
      "XStrengthAmplitudeSinCos", 3.5F, 0.0F, 15.0F, 0.01F, this, () -> this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Sin Cos Random")
   );
   public final SliderValue yawStrengthAddon = new SliderValue(
      "Yaw Strength Randomize", 5.0F, 1.0F, 35.0F, this, () -> this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Randomize")
   );
   public final SliderValue pitchStrengthAddon = new SliderValue(
      "Pitch Strength Randomize", 5.0F, 1.0F, 35.0F, this, () -> this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Randomize")
   );
   private final SliderValue minAps = new SliderValue("Min Aps", 9.0F, 1.0F, 20.0F, this);
   private final SliderValue maxAps = new SliderValue("Max Aps", 11.0F, 1.0F, 20.0F, this);
   private final ListValue apsMode = new ListValue("Aps Mode", new String[]{"Random", "Secure Random", "Full Random"}, "Random", this);
   public final ListValue rangeMode = new ListValue("Range Mode", new String[]{"Client", "Client 2", "Client 3", "Server Test"}, "Client", this);
   public final SliderValue searchRange = new SliderValue("Search Range", 6.0F, 2.0F, 16.0F, 0.1F, this);
   private final BoolValue pauseRotations = new BoolValue("Pause Rotations", false, this);
   private final SliderValue pauseRange = new SliderValue("Pause Range", 0.5F, 0.1F, 6.0F, 0.1F, this, this.pauseRotations::get);
   public final SliderValue rotationRange = new SliderValue("Rotation Range", 3.0F, 2.0F, 16.0F, 0.1F, this);
   public final BoolValue preSwingWithRotationRange = new BoolValue("Pre Swing With Rotation Range", true, this);
   public final MultiBoolValue addons = new MultiBoolValue(
      "Addons",
      Arrays.asList(
         new BoolValue("Movement Fix", false), new BoolValue("Perfect Hit", false), new BoolValue("Ray Cast", true), new BoolValue("Hit Select", false)
      ),
      this
   );
   public final SliderValue attackRange = new SliderValue("Attack Range", 3.0F, 2.0F, 6.0F, 0.1F, this);
   public final SliderValue hitSelectRange = new SliderValue("Hit Select Range", 3.0F, 2.0F, 6.0F, 0.1F, this, () -> this.addons.isEnabled("Hit Select"));
   public final BoolValue auto = new BoolValue("Auto", false, this, () -> this.addons.isEnabled("Hit Select"));
   public final BoolValue sprintCheck = new BoolValue("Sprint Check", false, this, () -> this.addons.isEnabled("Hit Select") && this.auto.get());
   public final SliderValue wallAttackRange = new SliderValue("Wall Attack Range", 0.0F, 0.0F, 6.0F, 0.1F, this);
   public final SliderValue blockRange = new SliderValue("Block Range", 5.0F, 2.0F, 16.0F, 0.1F, this);
   public final ListValue autoBlock = new ListValue("AutoBlock", new String[]{"None", "Vanilla", "HYT", "NCP", "Blink", "Release", "Interact"}, "Fake", this);
   public final BoolValue interact = new BoolValue("Interact", false, this, () -> !this.autoBlock.is("None"));
   public final BoolValue via = new BoolValue("Via", false, this, () -> !this.autoBlock.is("None"));
   public final BoolValue slow = new BoolValue("Slowdown", false, this, () -> !this.autoBlock.is("None"));
   public final SliderValue releaseBlockRate = new SliderValue("Block Rate", 100.0F, 1.0F, 100.0F, 1.0F, this, () -> this.autoBlock.is("Release"));
   public final SliderValue blinkTick = new SliderValue("Blink Tick", 3.0F, 1.0F, 5.0F, this, () -> this.autoBlock.is("Blink"));
   public final BoolValue forceDisplayBlocking = new BoolValue("Force Display Blocking", false, this);
   /** 在屏幕上显示防砍率（BlockRateWidget，打开聊天栏可拖动）。数据见 BlockRateComponent。 */
   public final BoolValue blockRateDisplay = new BoolValue("Block Rate Display", false, this, () -> !this.autoBlock.is("None"));
   private final MultiBoolValue targetOption = new MultiBoolValue(
      "Targets",
      Arrays.asList(
         new BoolValue("Players", true),
         new BoolValue("Mobs", false),
         new BoolValue("Animals", false),
         new BoolValue("Invisible", true),
         new BoolValue("Dead", false)
      ),
      this
   );
   public final MultiBoolValue filter = new MultiBoolValue("Filter", Arrays.asList(new BoolValue("Teams", true), new BoolValue("Friends", true)), this);
   public final ListValue movementFix = new ListValue("Movement", new String[]{"Silent", "Strict"}, "Silent", this, () -> this.addons.isEnabled("Movement Fix"));
   public final BoolValue onlyJumpStrict = new BoolValue("Only Jump Strict", false, this, () -> this.addons.isEnabled("Movement Fix"));
   public final BoolValue noScaffold = new BoolValue("No Scaffold", false, this);
   public final BoolValue noBlink = new BoolValue("No Blink", false, this);
   public final BoolValue noInventory = new BoolValue("No Inventory", false, this);
   public final BoolValue noBedNuker = new BoolValue("No Bed Nuker", false, this);
   public final List<LivingEntity> targets = new ArrayList<>();
   public LivingEntity target;
   private final TimerUtil attackTimer = new TimerUtil();
   private final TimerUtil switchTimer = new TimerUtil();
   private final TimerUtil perfectHitTimer = new TimerUtil();
   private final TimerUtil afterHitSelectTimer = new TimerUtil();
   private final TimerUtil blinkGuard = new TimerUtil();
   private int index;
   private int clicks;
   private int maxClicks;
   public boolean isBlocking;
   public boolean renderBlocking;
   public boolean blinked;
   public int blinkTicks;
   public float[] prevRotation;
   public Vec3 prevVec;
   public Vec3 currentVec;
   public Vec3 targetVec;
   public boolean doHitSelect = false;
   public boolean autoHitSelect;
   public float[] rotation;

   @Override
   public void onEnable() {
      this.clicks = 0;
      this.attackTimer.reset();
   }

   @Override
   public void onDisable() {
      this.unblock();
      this.releaseHytKey();
      if (this.renderBlocking) {
         this.renderBlocking = false;
      }

      BlinkComponent.dispatch();
      BlinkComponent.blinking = false;
      this.target = null;
      this.targets.clear();
      this.index = 0;
      this.switchTimer.reset();
      this.prevRotation = this.rotation = null;
      this.prevVec = this.currentVec = this.targetVec = null;
      this.blinkTicks = 0;
      this.blinked = false;
      Iterator<Entry<Player, DecelerateAnimation>> iterator = TargetHUD.animationEntityPlayerMap.entrySet().iterator();

      while (iterator.hasNext()) {
         Entry<Player, DecelerateAnimation> entry = iterator.next();
         DecelerateAnimation animation = entry.getValue();
         animation.setDirection(Direction.BACKWARDS);
         if (animation.finished(Direction.BACKWARDS)) {
            iterator.remove();
         }
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.targets.clear();
      if ((this.target == null || !this.shouldBlock()) && this.renderBlocking) {
         this.renderBlocking = false;
      }

      // Blink watchdog: if Blink was triggered by this module but the attack flow got interrupted
      // (target out of attack range, inventory open, Clutch active, noBlink skipping the body, etc.),
      // the dispatch heartbeat stops; force resume packet sending after a timeout to prevent
      // BlinkComponent.blinking being stuck at true, which causes endless fake movement (blink symptoms).
      if (this.blinked && BlinkComponent.blinking && this.blinkGuard.hasTimeElapsed(1000L)) {
         BlinkComponent.dispatch();
         BlinkComponent.blinking = false;
         this.blinked = false;
         this.blinkTicks = 0;
      }

      if (!this.noBlink.get() || !this.isEnabled(Blink.class)) {
         if (this.onlyJumpStrict.get()) {
            if (mc.player.jumping) {
               this.movementFix.setValue("Strict");
            } else {
               this.movementFix.setValue("Silent");
            }
         }

         this.setTag(this.mode.getValue());
         if ((
               this.isEnabled(Scaffold.class) && this.noScaffold.get()
                  || !this.noScaffold.get() && this.getModule(Scaffold.class).isPlacementPending()
                  || this.noInventory.get() && mc.gui.screen() instanceof AbstractContainerScreen
                  || this.noBedNuker.get() && this.isEnabled(BedNuker.class) && this.getModule(BedNuker.class).bedPos != null
                  || !this.noBedNuker.get() && this.isEnabled(BedNuker.class) && this.getModule(BedNuker.class).rotate
            )
            && this.target != null
            && this.blinked) {
            BlinkComponent.dispatch();
            BlinkComponent.blinking = false;
            this.blinked = false;
         }

         this.getTargets();
         if (this.targets.isEmpty()) {
            this.target = null;
            this.prevRotation = this.rotation = null;
            this.prevVec = this.currentVec = this.targetVec = null;
            this.unblock();
            this.releaseHytKey();
            if (this.blinked) {
               BlinkComponent.dispatch();
               BlinkComponent.blinking = false;
               this.blinked = false;
            }

            this.clicks = 0;
            this.blinkTicks = 0;
         } else {
            if (this.targets.size() > 1) {
               String i = this.priority.getValue();
               switch (i) {
                  case "Armor":
                     this.targets.sort(Comparator.comparingInt(LivingEntity::getArmorValue));
                     break;
                  case "Range":
                     this.targets.sort(Comparator.comparingDouble(mc.player::distanceTo));
                     break;
                  case "Health":
                     this.targets.sort(Comparator.comparingDouble(LivingEntity::getHealth));
                     break;
                  case "HurtTime":
                     this.targets.sort(Comparator.comparingInt(entity -> entity.hurtTime));
                     break;
                  case "FOV":
                     this.targets.sort(Comparator.comparingDouble(RotationUtil::distanceFromYaw));
               }
            }

            if (this.switchTimer.hasTimeElapsed((long)(this.switchDelayValue.getValue() * 100.0F)) && this.targets.size() > 1) {
               this.index++;
               this.switchTimer.reset();
            }

            if (this.index >= this.targets.size()) {
               this.index = 0;
            }

            this.target = this.targets.get(Objects.equals(this.mode.getValue(), "Switch") ? this.index : 0);
            this.dropBlockIfNotNeeded();
            if (!mc.player.isSpectator()
               && !mc.player.isRemoved()
               && (!this.isEnabled(Scaffold.class) || !this.noScaffold.get())
               // Scaffold 本 tick 要补脚下方块时让出旋转（旧代码查的是支撑块本身，几乎永远不是空气，且 data 为空时 NPE）
               && (this.noScaffold.get() || !this.getModule(Scaffold.class).isPlacementPending())
               && (!this.noInventory.get() || !(mc.gui.screen() instanceof AbstractContainerScreen))
               && (!this.noBedNuker.get() || !this.isEnabled(BedNuker.class) || this.getModule(BedNuker.class).bedPos == null)
               && (this.noBedNuker.get() || !this.isEnabled(BedNuker.class) || !this.getModule(BedNuker.class).rotate)
               && !Clutch.isWorking()) {
               if (this.target != null) {
                  if (PlayerUtil.getDistanceToEntityBox(this.target) < this.rotationRange.getValue().floatValue()) {
                     if (PlayerUtil.getDistanceToEntityBox(this.target) < this.pauseRange.getValue().floatValue() && this.pauseRotations.get()) {
                        return;
                     }

                     this.rotation = this.calcToEntity(this.target);
                     if (this.customRotationSetting.canDisplay() && this.customRotationSetting.get()) {
                        RotationUtil.setRotation(
                           this.rotation,
                           this.smoothMode.getValue(),
                           this.addons.isEnabled("Movement Fix")
                              ? (this.movementFix.is("Strict") ? MovementCorrection.STRICT : MovementCorrection.SILENT)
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
                           this.keepLength.getValue().intValue(),
                           this.smoothlyResetRotation.get()
                        );
                     } else {
                        RotationUtil.setRotation(
                           this.rotation,
                           this.addons.isEnabled("Movement Fix")
                              ? (this.movementFix.is("Strict") ? MovementCorrection.STRICT : MovementCorrection.SILENT)
                              : MovementCorrection.OFF,
                           this.keepLength.getValue().intValue()
                        );
                     }

                     this.prevRotation = this.rotation;
                     if (this.preSwingWithRotationRange.get()
                        && PlayerUtil.getDistanceToEntityBox(this.target) <= (mc.player.hasLineOfSight(this.target) ? this.rotationRange.getValue() : 0.0F)
                        && PlayerUtil.getDistanceToEntityBox(this.target)
                           > (!mc.player.hasLineOfSight(this.target) ? this.wallAttackRange.getValue() : this.attackRange.getValue()).floatValue()) {
                        this.maxClicks = this.clicks;

                        for (int i = 0; i < this.maxClicks; i++) {
                           mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                           this.clicks--;
                        }
                     }
                  }

                  if (this.shouldBlock()) {
                     this.renderBlocking = true;
                  }

                  if (this.preTickBlock()) {
                     return;
                  }

                  if (this.clicks == 0) {
                     return;
                  }

                  if ((this.isBlocking || this.autoBlock.is("HYT")) && this.preAttack()) {
                     return;
                  }

                  if (this.shouldAttack()) {
                     this.maxClicks = this.clicks;

                     for (int i = 0; i < this.maxClicks; i++) {
                        this.attack();
                        this.clicks--;
                     }
                  }

                  if (!this.autoBlock.is("None") && (this.shouldBlock() || this.autoBlock.is("HYT"))) {
                     if (Mouse.isButtonDown(2)) {
                        Keys.setState(Keys.code(mc.options.keyUse), false);
                     }

                     this.postAttack();
                  }
               }
            }
         }
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (this.auto.canDisplay()
         && this.auto.get()
         && this.target != null
         && this.shouldAttack()
         && this.target.hurtTime < 6
         && !mc.options.keyJump.isDown()
         && !this.checks()
         && mc.player.onGround()
         && (this.sprintCheck.get() && MovementUtil.canSprint(true) || !this.sprintCheck.get())) {
         mc.player.jumpFromGround();
         if (mc.player.ed().offGroundTicks >= 4) {
            this.autoHitSelect = true;
         }
      } else {
         this.autoHitSelect = false;
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.target != null && (!PlayerUtil.hasCooldown() || PlayerUtil.attackCooldownProgress() >= 1.0F) && this.shouldAttack()) {
         double min = this.minAps.getValue().floatValue();
         double max = this.maxAps.getValue().floatValue();
         String var6 = this.apsMode.getValue();
         switch (var6) {
            case "Random":
               if (this.attackTimer.hasTimeElapsed(1000L / MathUtil.nextInt((int)min, (int)max)) && this.target != null) {
                  this.clicks++;
                  this.attackTimer.reset();
               }
               break;
            case "Secure Random":
               double timex = Mth.clamp(min + (max - min) * new SecureRandom().nextDouble(), min, max);
               if (this.attackTimer.hasTimeElapsed((double)((float)(1000.0 / timex)))) {
                  this.clicks++;
                  this.attackTimer.reset();
               }
               break;
            case "Full Random":
               min *= MathUtil.nextDouble(0.0, 1.0);
               max *= MathUtil.nextDouble(0.0, 1.0);
               double time = max / min * MathUtil.nextDouble(min, max);
               if (this.attackTimer.hasTimeElapsed((double)((float)(1000.0 / time)))) {
                  this.clicks++;
                  this.attackTimer.reset();
               }
         }
      }
   }

   private boolean preTickBlock() {
      if (this.autoBlock.is("Blink")) {
         if (this.blinkTicks >= this.blinkTick.getValue()) {
            this.blinkTicks = 0;
         }

         this.blinkTicks++;
         switch (this.blinkTicks) {
            case 0:
               return true;
            case 1:
               if (this.isBlocking) {
                  BlinkComponent.blinking = true;
                  this.unblock();
                  this.blinked = true;
                  return true;
               }
            case 2:
               return false;
         }
      }

      return false;
   }

   private boolean preAttack() {
      String var1 = this.autoBlock.getValue();
      switch (var1) {
         case "Release":
            if (this.clicks + 1 == this.maxClicks && this.releaseBlockRate.getValue() > 0.0F && RandomUtils.nextInt(0, 100) <= this.releaseBlockRate.getValue()
               )
             {
               this.block();
               this.isBlocking = true;
            }
            break;
         case "Interact":
            if (this.isBlocking) {
               this.unblock();
               return true;
            }
            break;
         case "HYT":
            if (this.isBlocking) {
               this.unblock();
            }
      }

      return false;
   }

   private void postAttack() {
      String var1 = this.autoBlock.getValue();
      switch (var1) {
         case "Vanilla":
            this.block();
            break;
         case "Interact":
            this.block(true);
            break;
         case "HYT":
            // 只在该格挡时按住右键（拿着剑且目标在格挡距离内）；以前只看手里是不是剑，目标在格挡距离外也一直举着
            if (this.shouldBlock()
               && !InventoryUtil.isRightClickableItem(mc.player.getMainHandItem())
               && !this.getModule(AutoGapple.class).isEating()) {
               Keys.setState(Keys.code(mc.options.keyUse), true);
               this.hytHolding = true;
            } else {
               this.releaseHytKey();
            }
            break;
         case "Blink":
            this.block(true);
            BlinkComponent.dispatch();
            this.blinkGuard.reset();
            break;
         case "NCP":
            this.block();
      }
   }

   private void block() {
      this.block(this.interact.get());
   }

   public void block(boolean interact) {
      ItemStack heldItem = mc.player.getMainHandItem();
      if (heldItem != null && InventoryUtil.isSword(heldItem) && !InventoryUtil.isRightClickableItem(heldItem)) {
         if (!this.isBlocking || this.autoBlock.is("Vanilla")) {
            // Vanilla + AutoGapple 吃苹果中：以前整个攒包期（约 32 tick）都不发格挡，期间 ArmorBreaker 换剑 / 释放的 C03
            // 会让服务端取消格挡且一直补不回来（漏防）。攒包期服务端手持的仍是剑，格挡是合法的；
            // 直接发出（不进 AutoGapple 缓存），保证换剑后服务端立刻重新格挡。苹果真正使用时 AutoGapple 会自己切换并在吃完后重新举剑。
            boolean eatBypass = this.getModule(AutoGapple.class).eating && this.autoBlock.is("Vanilla");
            if (interact && !this.isBlocking) {
               ServerboundInteractPacket interactPacket = ServerboundInteractPacket.createInteractionPacket(
                  this.target, mc.player.isShiftKeyDown(), InteractionHand.MAIN_HAND
               );
               if (eatBypass) {
                  this.sendPacketNoEvent(interactPacket);
               } else {
                  this.sendPacket(interactPacket);
               }
            }

            if (eatBypass) {
               this.sendBlockPackets(true);
               this.isBlocking = true;
            } else if (!this.getModule(AutoGapple.class).eating) {
               if (this.autoBlock.is("NCP")) {
                  this.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
                  DebugUtil.sendMessage("Block!");
                  this.isBlocking = true;
                  return;
               }

               this.sendBlockPackets(false);
               this.isBlocking = true;
            }
         }
      }
   }

   private void sendBlockPackets(boolean noEvent) {
      if (!this.via.get()) {
         if (noEvent) {
            this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
         } else {
            this.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
         }
      } else if (ProtocolUtil.isNewerThanOrEqual1_9()) {
         if (noEvent) {
            this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
            this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.OFF_HAND));
         } else {
            this.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
            this.sendPacket(PacketUtils.useItemPacket(InteractionHand.OFF_HAND));
         }
      }
   }

   /** HYT 模式是否由本模块按住了右键（需要时松开，交还给玩家真实按键状态）。 */
   private boolean hytHolding;

   private void releaseHytKey() {
      if (this.hytHolding) {
         this.hytHolding = false;
         Keys.setState(Keys.code(mc.options.keyUse), Keys.isPhysicallyDown(mc.options.keyUse));
      }
   }

   /**
    * 不该格挡时解除：目标在格挡距离外、手里不是剑（被换成斧头/方块等）、AutoBlock 关了。
    * 以前只有目标列表清空才 unblock，目标还在但走出格挡距离时服务端一直处于格挡（减速、不能疾跑）。
    * 手里已经不是剑时服务端那边的格挡随换手结束了，只同步本地状态，不发 C07（否则会打断吃东西等）。
    */
   private void dropBlockIfNotNeeded() {
      if (this.autoBlock.is("HYT")) {
         if (!this.shouldBlock()) {
            this.releaseHytKey();
         }

         return;
      }

      if (!this.isBlocking || !this.autoBlock.is("None") && this.shouldBlock()) {
         return;
      }

      if (this.isHoldingSword()) {
         this.unblock();
      } else {
         this.isBlocking = false;
      }
   }

   public void unblock() {
      if (this.isBlocking) {
         if (this.autoBlock.is("HYT")) {
            this.sendPacket(new ServerboundSetCarriedItemPacket((mc.player.getInventory().getSelectedSlot() + 1) % 8));
            this.sendPacket(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
         } else {
            this.sendPacket(new ServerboundPlayerActionPacket(
               ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, net.minecraft.core.Direction.DOWN
            ));
         }

         this.isBlocking = false;
      }
   }

   public void attack() {
      if (this.autoBlock.is("Release")) {
         this.unblock();
      }

      boolean test = RotationUtil.isLookingAtEntity(this.target, this.attackRange.getValue().floatValue());
      if (this.canAttack(this.target) && (this.addons.isEnabled("Ray Cast") && test || !this.addons.isEnabled("Ray Cast"))) {
         AutoGapple gapple = this.getModule(AutoGapple.class);
         // 吃苹果冻结服务端转头时只发 Grim 会结算的刀（见 AutoGapple.prepareDirectAttack）；平时也调用，用来跟踪 Grim 的 cancelBuffer
         boolean send = !gapple.isEnabled() || gapple.prepareDirectAttack(this.target);
         if (gapple.isEnabled() && gapple.alwaysAttack.get() && gapple.eating) {
            if (send) {
               this.attackNoPacketEvent();
            }
         } else {
            PlayerUtil.attack(this.target, true);
         }
      }

      this.perfectHitTimer.reset();
   }

   private void attackNoPacketEvent() {
      wtf.moonlight.events.player.AttackEvent event = wtf.moonlight.hook.Hooks.call(new wtf.moonlight.events.player.AttackEvent(this.target));
      if (event.isCancelled()) {
         return;
      }

      try {
         java.lang.reflect.Method sync = mc.gameMode.getClass().getDeclaredMethod("ensureHasSentCarriedItem");
         sync.setAccessible(true);
         sync.invoke(mc.gameMode);
      } catch (ReflectiveOperationException e) {
         throw new RuntimeException(e);
      }

      if (ProtocolUtil.isOlderThanOrEqual1_8()) {
         mc.player.swing(InteractionHand.MAIN_HAND);
      }

      PacketUtils.sendPacketNoEvent(ServerboundInteractPacket.createAttackPacket(this.target, mc.player.isShiftKeyDown()));
      if (!mc.gameMode.isSpectator()) {
         mc.player.attack(this.target);
         mc.player.resetAttackStrengthTicker();
      }

      if (!ProtocolUtil.isOlderThanOrEqual1_8()) {
         mc.player.swing(InteractionHand.MAIN_HAND);
      }
   }

   public boolean canAttack(LivingEntity entity) {
      if (this.addons.isEnabled("Hit Select")) {
         if (mc.player.hurtTime >= 5 && !this.autoHitSelect) {
            this.doHitSelect = false;
         } else if (mc.player.distanceTo(this.target) < this.hitSelectRange.getValue().floatValue()) {
            this.doHitSelect = true;
         }

         if (mc.player.distanceTo(this.target) > this.hitSelectRange.getValue().floatValue()) {
            this.doHitSelect = false;
         } else if (this.afterHitSelectTimer.hasTimeElapsed(900L)) {
            this.doHitSelect = false;
            this.afterHitSelectTimer.reset();
         }

         if (!this.doHitSelect) {
            return false;
         }
      }

      return !this.addons.isEnabled("Perfect Hit") ? true : entity.hurtTime <= 2 || this.perfectHitTimer.hasTimeElapsed(900L);
   }

   public boolean isHoldingSword() {
      return mc.player.getMainHandItem() != null && InventoryUtil.isSword(mc.player.getMainHandItem());
   }

   private boolean checks() {
      return mc.player.isInLava() || mc.player.isOnFire() || mc.player.isInWater() || mc.player.isInWeb();
   }

   private void getTargets() {
      for (Entity entity : mc.level.entitiesForRendering()) {
         if (entity instanceof LivingEntity e) {
            if (!this.isValid(e)
               || !(PlayerUtil.getDistanceToEntityBox(e) <= this.searchRange.getValue().floatValue())
               || !(RotationUtil.getRotationDifference(e) <= this.fov.getValue()) && this.fov.getValue() != 180.0F) {
               this.targets.remove(e);
            } else {
               this.targets.add(e);
            }
         }
      }
   }

   public double getDistanceToEntity(Entity entity) {
      String var2 = this.rangeMode.getValue();
      switch (var2) {
         case "Client":
            return PlayerUtil.getDistanceToEntityBox(entity);
         case "Server":
            Vec3 serverPos = entity.getInterpolation() != null ? entity.getInterpolation().position() : entity.position();
            float border = ProtocolUtil.isOlderThanOrEqual1_8() ? 0.1F : entity.getPickRadius();
            return serverPos.add(0.0, mc.player.getEyeHeight(), 0.0).distanceTo(
               new Vec3(mc.player.getX() + border, mc.player.getY(), mc.player.getZ() + border)
            );
         case "Client 2":
            return entity.position().distanceTo(mc.player.getEyePosition(1.0F));
         case "Client 3":
            return PlayerUtil.calculatePerfectRangeToEntity(entity);
         default:
            return 0.0;
      }
   }

   public boolean isValid(Entity entity) {
      if (this.filter.isEnabled("Teams") && PlayerUtil.isInTeam(entity)) {
         return false;
      } else if (!(entity instanceof LivingEntity) || !this.targetOption.isEnabled("Dead") && !entity.isAlive() || entity == mc.player) {
         return false;
      } else if ((this.targetOption.isEnabled("Invisible") || !entity.isInvisible())
         && this.targetOption.isEnabled("Players")
         && entity instanceof Player) {
         return this.filter.isEnabled("Friends") && Client.INSTANCE.getFriendManager().isFriend((Player)entity)
            ? false
            : !this.isEnabled(AntiBot.class) || !this.getModule(AntiBot.class).isBot((Player)entity);
      } else {
         return this.targetOption.isEnabled("Mobs") && PlayerUtil.isMob(entity) || this.targetOption.isEnabled("Animals") && PlayerUtil.isAnimal(entity);
      }
   }

   public boolean shouldAttack() {
      return PlayerUtil.getDistanceToEntityBox(this.target)
         <= (!mc.player.hasLineOfSight(this.target) ? this.wallAttackRange.getValue() : this.attackRange.getValue()).floatValue();
   }

   public boolean shouldBlock() {
      return PlayerUtil.getDistanceToEntityBox(this.target) <= this.blockRange.getValue().floatValue() && this.isHoldingSword();
   }

   public float[] calcToEntity(LivingEntity entity) {
      this.prevVec = this.currentVec;
      Vec3 playerPos = mc.player.getEyePosition(1.0F);
      Vec3 entityPos = entity.position();
      AABB boundingBox = entity.getBoundingBox();
      String aimPosition = this.aimMode.getValue();
      switch (aimPosition) {
         case "Head":
            this.targetVec = entityPos.add(0.0, entity.getEyeHeight(), 0.0);
            break;
         case "Torso":
            this.targetVec = entityPos.add(0.0, entity.getBbHeight() * 0.75, 0.0);
            break;
         case "Legs":
            this.targetVec = entityPos.add(0.0, entity.getBbHeight() * 0.45, 0.0);
            break;
         case "Nearest":
            this.targetVec = RotationUtil.getBestHitVec(entity);
            break;
         case "Test":
            Vec3 test = new Vec3(entity.getX(), entity.getY(), entity.getZ());

            for (double diffY = boundingBox.minY + 0.7; diffY < boundingBox.maxY - 0.1; diffY += 0.1) {
               if (mc.player.getEyePosition(1.0F).distanceTo(new Vec3(entity.getX(), diffY, entity.getZ()))
                  < mc.player.getEyePosition(1.0F).distanceTo(test)) {
                  test = new Vec3(entity.getX(), diffY, entity.getZ());
               }
            }

            this.targetVec = test;
            break;
         default:
            this.targetVec = entityPos;
      }

      if (this.heuristics.get()) {
         RotationUtil.heuristics(entity, this.targetVec);
      }

      if (this.bruteforce.get() && !RotationUtil.isLookingAtEntity(RotationUtil.getRotations(this.targetVec), this.rotationRange.getValue().floatValue())) {
         double xWidth = boundingBox.maxX - boundingBox.minX;
         double zWidth = boundingBox.maxZ - boundingBox.minZ;
         double height = boundingBox.maxY - boundingBox.minY;

         for (double x = 0.0; x < 1.0; x += 0.2) {
            for (double y = 0.0; y < 1.0; y += 0.2) {
               for (double z = 0.0; z < 1.0; z += 0.2) {
                  Vec3 hitVec = new Vec3(boundingBox.minX + xWidth * x, boundingBox.minY + height * y, boundingBox.minZ + zWidth * z);
                  if (RotationUtil.isLookingAtEntity(RotationUtil.getRotations(hitVec), this.rotationRange.getValue().floatValue())) {
                     this.targetVec = hitVec;
                  }
               }
            }
         }
      }

      if (this.inRange.get()) {
         double minAimY = entity.getY() + entity.getEyeHeight() * this.minAimRange.getValue();
         double maxAimY = entity.getY() + entity.getEyeHeight() * this.maxAimRange.getValue();
         if (RotationUtil.getBestHitVec(entity).y < minAimY) {
            this.targetVec = new Vec3(this.targetVec.x, minAimY, this.targetVec.z);
         }

         if (RotationUtil.getBestHitVec(entity).y > maxAimY) {
            this.targetVec = new Vec3(this.targetVec.x, maxAimY, this.targetVec.z);
         }
      }

      this.currentVec = this.targetVec;
      if (this.smartVec.get()) {
         boolean test = RotationUtil.isLookingAtEntity(RotationUtil.getRotations(this.prevVec), this.rotationRange.getValue().floatValue());
         if (test) {
            this.currentVec = this.prevVec;
         }
      }

      double deltaX = this.currentVec.x - playerPos.x;
      double deltaY = this.currentVec.y - playerPos.y;
      double deltaZ = this.currentVec.z - playerPos.z;
      float yaw = (float)(-(Math.atan2(deltaX, deltaZ) * (180.0 / Math.PI)));
      float pitch = (float)(-Math.toDegrees(Math.atan2(deltaY, Math.hypot(deltaX, deltaZ))));
      if (this.randomize.get()) {
         String var33 = this.randomizerot.getValue();
         switch (var33) {
            case "Random":
               yaw += (float)MathUtil.randomizeDouble(-this.yawStrength.getValue(), this.yawStrength.getValue().floatValue());
               pitch += (float)MathUtil.randomizeDouble(-this.pitchStrength.getValue(), this.pitchStrength.getValue().floatValue());
               break;
            case "Advanced":
               if (this.rdadvanceaddons.isEnabled("Sin Cos Random")) {
                  double time = System.currentTimeMillis() / 1000.0;
                  double frequency = this.frequency.getValue().floatValue();
                  double yawAmplitude = this.xStrengthAimPattern.getValue().floatValue();
                  double pitchAmplitude = this.yStrengthAimPattern.getValue().floatValue();
                  yaw += (float)(Math.sin(time * frequency) * yawAmplitude);
                  pitch += (float)(Math.cos(time * frequency) * pitchAmplitude);
               }

               if (this.rdadvanceaddons.isEnabled("Randomize")) {
                  yaw += (float)MathUtil.randomizeDouble(-this.yawStrengthAddon.getValue(), this.yawStrengthAddon.getValue().floatValue());
                  pitch += (float)MathUtil.randomizeDouble(-this.pitchStrengthAddon.getValue(), this.pitchStrengthAddon.getValue().floatValue());
               }
         }
      }

      if (this.smartRotation.get() && this.prevRotation != null) {
         boolean test = RotationUtil.isLookingAtEntity(this.prevRotation, this.rotationRange.getValue().floatValue());
         boolean test2 = RotationUtil.isLookingAtEntity(new float[]{yaw, this.prevRotation[1]}, this.rotationRange.getValue().floatValue());
         boolean test3 = RotationUtil.isLookingAtEntity(new float[]{this.prevRotation[0], pitch}, this.rotationRange.getValue().floatValue());
         if (test) {
            return this.prevRotation;
         }

         if (test2) {
            return new float[]{yaw, this.prevRotation[1]};
         }

         if (test3) {
            return new float[]{this.prevRotation[0], pitch};
         }
      }

      pitch = Mth.clamp(pitch, -90.0F, 90.0F);
      return new float[]{yaw, pitch};
   }
}
