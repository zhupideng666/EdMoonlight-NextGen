package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import com.cubk.EventPriority;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.misc.RespawnEvent;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Random;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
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
import wtf.moonlight.events.packet.PacketEvent;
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
import wtf.moonlight.util.LegacyCombat;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.CombatRaycast;
import wtf.moonlight.util.player.AuraAttackGuard;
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
   // 下面这些瞄点/随机选项只作用于 Custom Rotation Setting；默认转头是 EdNaven 3.3 KillAura 原样（ednavenRotation）。
   private final ListValue aimMode = new ListValue("Aim Position", new String[]{"Head", "Torso", "Legs", "Nearest", "Test"}, "Nearest", this, this::customAim);
   private final BoolValue inRange = new BoolValue("Rotation In Range", false, this, this::customAim);
   private final SliderValue minAimRange = new SliderValue("Lowest Aim Range", 1.0F, 0.0F, 1.0F, 0.05F, this, () -> this.customAim() && this.inRange.get());
   private final SliderValue maxAimRange = new SliderValue("Highest Aim Range", 1.0F, 0.0F, 1.0F, 0.05F, this, () -> this.customAim() && this.inRange.get());
   private final SliderValue fov = new SliderValue("FOV", 180.0F, 1.0F, 180.0F, this);
   private final BoolValue heuristics = new BoolValue("Heuristics", false, this, this::customAim);
   private final BoolValue bruteforce = new BoolValue("Bruteforce", true, this, () -> this.customAim() && this.throughWalls.get());
   private final BoolValue smartVec = new BoolValue("Smart Vec", true, this, this::customAim);
   private final BoolValue smartRotation = new BoolValue("Smart Rotation", true, this, this::customAim);
   /** EdNaven KillAura "Rotation Speed"：每 tick 每轴最多转的角度。 */
   private final SliderValue rotationSpeed = new SliderValue("Rotation Speed", 180.0F, 1.0F, 180.0F, 1.0F, this, () -> !this.customAim());
   /** Cryptix 2.7 KillAura Rotations（BlocksMC / Vulcan：预判 + 压低瞄点 + 灵敏度取整 + 俯仰随机），代替默认的 EdNaven 转头。 */
   private final ListValue cryptixRotations = new ListValue("Cryptix Rotations", new String[]{"Off", "BlocksMC", "Vulcan"}, "Off", this, () -> !this.customAim());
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
   private final BoolValue randomize = new BoolValue("Randomize", true, this, this::customAim);
   public final ListValue randomizerot = new ListValue("RandomizeRotation", new String[]{"Noise", "Random", "Advanced"}, "Noise", this, this::randomizeShown);
   private final SliderValue noiseStrength = new SliderValue("Noise Strength", 0.35F, 0.0F, 2.0F, 0.05F, this,
      () -> this.randomizeShown() && this.randomizerot.is("Noise"));
   public final SliderValue yawStrength = new SliderValue(
      "YawStrength", 5.0F, 1.0F, 35.0F, this, () -> this.randomizeShown() && this.randomizerot.is("Random")
   );
   public final SliderValue pitchStrength = new SliderValue(
      "PitchStrength", 5.0F, 1.0F, 35.0F, this, () -> this.randomizeShown() && this.randomizerot.is("Random")
   );
   public final MultiBoolValue rdadvanceaddons = new MultiBoolValue(
      "Random Addons", Arrays.asList(new BoolValue("Sin Cos Random", true), new BoolValue("Randomize", false)), this, this::randomizeShown
   );
   public final SliderValue frequency = new SliderValue(
      "SpeedSinCos", 1.5F, 0.0F, 5.0F, 0.01F, this, () -> this.randomizeShown() && this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Sin Cos Random")
   );
   public final SliderValue yStrengthAimPattern = new SliderValue(
      "YStrengthAmplitudeSinCos", 3.5F, 0.0F, 15.0F, 0.01F, this, () -> this.randomizeShown() && this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Sin Cos Random")
   );
   public final SliderValue xStrengthAimPattern = new SliderValue(
      "XStrengthAmplitudeSinCos", 3.5F, 0.0F, 15.0F, 0.01F, this, () -> this.randomizeShown() && this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Sin Cos Random")
   );
   public final SliderValue yawStrengthAddon = new SliderValue(
      "Yaw Strength Randomize", 5.0F, 1.0F, 35.0F, this, () -> this.randomizeShown() && this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Randomize")
   );
   public final SliderValue pitchStrengthAddon = new SliderValue(
      "Pitch Strength Randomize", 5.0F, 1.0F, 35.0F, this, () -> this.randomizeShown() && this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Randomize")
   );
   private final SliderValue minAps = new SliderValue("Min Aps", 9.0F, 1.0F, 20.0F, this);
   private final SliderValue maxAps = new SliderValue("Max Aps", 11.0F, 1.0F, 20.0F, this);
   private final ListValue apsMode = new ListValue("Aps Mode", new String[]{"Random", "Secure Random", "Full Random"}, "Random", this);
   // 1.9+ servers: only click once the attack cooldown is charged (CombatFix)
   private final BoolValue attackCooldown = new BoolValue("Attack Cooldown", true, this);
   private final SliderValue cooldownCharge = new SliderValue("Cooldown Charge", 1.0F, 0.5F, 1.0F, 0.05F, this, this.attackCooldown::get);
   // LiquidBounce KillAuraClickerItemCooldown.ignoreWhenExitingRange: hit before the charge is full when the target leaves range next tick
   private final BoolValue ignoreWhenExitingRange = new BoolValue("Ignore When Exiting Range", true, this, this.attackCooldown::get);
   // LiquidBounce Clicker.maxPerTick: clicks queued while the attack was paused (lag, Scaffold, inventory) never leave as one burst
   private final SliderValue maxPerTick = new SliderValue("Max Clicks Per Tick", 2.0F, 1.0F, 5.0F, 1.0F, this);
   public final BoolValue weaponOnly = new BoolValue("Weapon Only", true, this);
   public final BoolValue clickOnly = new BoolValue("Click Only", false, this);
   public final ListValue shieldPolicy = new ListValue("Shield Policy", new String[]{"Attack", "Skip", "Wait", "Axe Only"}, "Skip", this);
   public final BoolValue throughWalls = new BoolValue("Through Walls", false, this);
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
   public final SliderValue attackRange = new SliderValue("Swing Range", 3.0F, 2.0F, 6.0F, 0.1F, this);
   public final SliderValue hitSelectRange = new SliderValue("Hit Select Range", 3.0F, 2.0F, 6.0F, 0.1F, this, () -> this.addons.isEnabled("Hit Select"));
   public final BoolValue auto = new BoolValue("Auto", false, this, () -> this.addons.isEnabled("Hit Select"));
   public final BoolValue sprintCheck = new BoolValue("Sprint Check", false, this, () -> this.addons.isEnabled("Hit Select") && this.auto.get());
   public final SliderValue wallAttackRange = new SliderValue("Wall Attack Range", 3.0F, 0.0F, 6.0F, 0.1F, this, this.throughWalls::get);
   public final SliderValue blockRange = new SliderValue("Block Range", 5.0F, 2.0F, 16.0F, 0.1F, this);
   public final ListValue autoBlock = new ListValue("AutoBlock", new String[]{"None", "Vanilla", "HYT", "NCP", "Blink", "Release", "Interact", "BlocksMC (Cryptix)"}, "None", this);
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
   private InteractionHand modernBlockHand;
   private ItemStack modernBlockStack = ItemStack.EMPTY;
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
   private final Map<Integer, Vec3> aimPoints = new HashMap<>();
   private final Random aimRandom = new Random();
   private final SecureRandom clickRandom = new SecureRandom();
   private LivingEntity aimEntity;
   private Vec3 aimEntityPosition;
   private float ednYawJitter;
   private float ednPitchJitter;
   private float yawRemainder;
   private float pitchRemainder;
   private float yawNoise;
   private float pitchNoise;
   private float noiseGoalYaw;
   private float noiseGoalPitch;
   private int noiseTicks;
   private long combatGeneration;

   public long attackGeneration() {
      return this.combatGeneration;
   }

   @EventTarget
   @EventPriority(-1000)
   public void onAuraPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING) {
         AuraAttackGuard.trackCurrent(event.getPacket());
         if (!AuraAttackGuard.allowReplay(event.getPacket())) {
            event.setCancelled(true);
         }
      }
   }

   @Override
   public void onEnable() {
      this.clicks = 0;
      this.nextClickAt = 0L;
      this.attackTimer.reset();
      this.resetAimState();
   }

   @Override
   public void onDisable() {
      this.unblock();
      this.releaseBlockKey();
      this.cryptixAsw = 0;
      this.cryptixAttacks = 0;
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
      this.resetAimState();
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
   public void onWorld(WorldEvent event) {
      if (event.oldWorld() != null && event.oldWorld() != event.newWorld()) {
         this.disableForWorldChange();
      }
   }

   @EventTarget
   public void onRespawn(RespawnEvent event) {
      this.disableForWorldChange();
   }

   @EventTarget
   public void onTeleport(wtf.moonlight.events.player.TeleportEvent event) {
      // A server correction invalidates attacks planned from the previous position/rotation.
      this.resetAimState();
      this.aimPoints.clear();
      this.clicks = 0;
      this.nextClickAt = 0L;
   }

   private void disableForWorldChange() {
      // The server has already discarded the old player's use state and queued movement.
      this.isBlocking = false;
      this.modernBlockHand = null;
      this.modernBlockStack = ItemStack.EMPTY;
      if (this.blinked) {
         BlinkComponent.packets.clear();
      }
      this.setEnabled(false);
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.targets.clear();
      this.aimPoints.clear();
      if (mc.player == null || mc.level == null || !this.isActivationAllowed()) {
         this.pauseCombat();
         return;
      }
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
            this.resetAimState();
            this.unblock();
            this.releaseBlockKey();
            if (this.blinked) {
               BlinkComponent.dispatch();
               BlinkComponent.blinking = false;
               this.blinked = false;
            }

            this.clicks = 0;
            this.nextClickAt = 0L;
            this.blinkTicks = 0;
            this.cryptixAsw = 0;
            this.cryptixAttacks = 0;
            this.cryptixYaw = 0.0F;
            this.cryptixRotTarget = null;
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

            LivingEntity nextTarget = this.targets.get(Objects.equals(this.mode.getValue(), "Switch") ? this.index : 0);
            if (nextTarget != this.target) {
               this.resetAimState(false);
            }
            this.target = nextTarget;
            this.dropBlockIfNotNeeded();
            this.planClicks();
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
                  double maximumAttackRange = this.getMaximumAttackRange();
                  if (PlayerUtil.getDistanceToEntityBox(this.target)
                     < Math.max(this.rotationRange.getValue(), maximumAttackRange)) {
                     if (PlayerUtil.getDistanceToEntityBox(this.target) < this.pauseRange.getValue().floatValue() && this.pauseRotations.get()) {
                        return;
                     }

                     MovementCorrection correction = this.addons.isEnabled("Movement Fix")
                        ? (this.movementFix.is("Strict") ? MovementCorrection.STRICT : MovementCorrection.SILENT)
                        : MovementCorrection.OFF;
                     this.rotation = this.calcToEntity(this.target);
                     if (this.customAim()) {
                        RotationUtil.setRotation(
                           this.rotation,
                           this.smoothMode.getValue(),
                           correction,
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
                        // ednavenRotation 已经限速并按鼠标步长量化过
                        RotationUtil.setRotation(this.rotation, correction, this.keepLength.getValue().intValue(), false);
                     }

                     this.prevRotation = this.rotation;
                     double preSwingRange = mc.player.hasLineOfSight(this.target)
                        ? maximumAttackRange : this.throughWalls.get() ? this.wallReach() : 0.0;
                     if (this.preSwingWithRotationRange.get()
                        // Eating buffers movement: an out-of-reach swing cannot become a hit on release.
                        && !this.getModule(AutoGapple.class).isEating()
                        && PlayerUtil.getDistanceToEntityBox(this.target)
                           <= Math.max(this.rotationRange.getValue(), maximumAttackRange)
                        && PlayerUtil.getDistanceToEntityBox(this.target) > preSwingRange) {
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

                  if (this.cryptixBlocksMCTick()) {
                     return;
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
                        if (this.attack() == AttackResult.NOT_FACING) {
                           // 服务端朝向还没转到目标（转头限速/目标绕圈）：保留这次点击到下一 tick，
                           // 以前直接扣掉，等于这一刀凭空丢了 → 掉 APS。maxPerTick 限制积压。
                           break;
                        }
                        this.clicks--;
                     }
                  }

                  if (!this.autoBlock.is("None") && (this.shouldBlock() || this.autoBlock.is("HYT"))) {
                     if (LegacyCombat.isLegacyServer() && Mouse.isButtonDown(2)) {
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

   /** Wall-clock time of the next planned click; 0 = re-arm (first click fires on the next tick with a target). */
   private long nextClickAt;

   /** Milliseconds until the next click, drawn once per click from the APS settings. */
   private double nextClickInterval() {
      double min = this.minAps.getValue().floatValue();
      double max = Math.max(min, this.maxAps.getValue().floatValue());
      double aps;
      switch (this.apsMode.getValue()) {
         case "Secure Random":
            aps = Mth.clamp(min + (max - min) * this.clickRandom.nextDouble(), min, max);
            break;
         case "Full Random":
            double lo = min * MathUtil.nextDouble(0.0, 1.0);
            double hi = max * MathUtil.nextDouble(0.0, 1.0);
            aps = hi / lo * MathUtil.nextDouble(lo, hi);
            break;
         default:
            // nextInt 上界不含：Min 9 / Max 11 以前只出 9、10（平均 9.5）
            aps = MathUtil.nextInt((int)min, (int)max + 1);
      }
      if (!(aps >= 1.0) || Double.isInfinite(aps)) {
         aps = Math.max(1.0, min);
      }
      return 1000.0 / Math.min(aps, 20.0);
   }

   /**
    * Click planning, once per tick before the attack (LiquidBounce Clicker/ClickPlan). Used to run in Render2DEvent,
    * which 26.2 only fires while the HUD is shown: with F1 the aura never clicked, and APS was capped by the frame rate.
    * The schedule keeps the remainder between ticks, so 11 APS stays 11 instead of rounding every interval up to 100 ms.
    */
   private void planClicks() {
      if (this.target == null || !this.shouldAttack()) {
         this.nextClickAt = 0L;
         return;
      }

      long now = System.currentTimeMillis();
      int cap = Math.max(1, this.maxPerTick.getValue().intValue());
      if (this.attackCooldown.get() && de.florianmichael.viamcp.fixes.CombatFix.cooldown()) {
         // 1.9+: one click per charge. Clicked on the tick the charge fills (LiquidBounce ClickPlan.enforced) instead of
         // waiting for the APS timer, which lost up to one tick per hit; afterwards (attack speed high enough that it is
         // always charged) the APS timer paces the clicks.
         float charge = this.cooldownCharge.getValue().floatValue();
         boolean ready = de.florianmichael.viamcp.fixes.CombatFix.strength(0.5F) >= charge;
         boolean justFilled = ready && de.florianmichael.viamcp.fixes.CombatFix.strength(-0.5F) < charge;
         if (!ready) {
            // Not charged: no click (a swing at air would also reset the charge), unless the target leaves range next tick
            this.clicks = this.ignoreWhenExitingRange.get() && this.isExitingRange() ? 1 : 0;
            return;
         }
         if (justFilled || now >= this.nextClickAt) {
            this.clicks = 1;
            this.nextClickAt = now + (long)this.nextClickInterval();
         }
         return;
      }

      if (this.nextClickAt == 0L) {
         this.nextClickAt = now;
      }
      while (now >= this.nextClickAt && this.clicks < cap) {
         this.clicks++;
         this.nextClickAt += (long)Math.max(1.0, this.nextClickInterval());
      }
      if (now >= this.nextClickAt) {
         // Backlog past the cap (lag spike, attack paused): drop it instead of bursting later
         this.nextClickAt = now + (long)this.nextClickInterval();
      }
      this.clicks = Math.min(this.clicks, cap);
   }

   /**
    * LiquidBounce KillAuraClickerItemCooldown.predictExitingRange: both positions extrapolated one tick by their last
    * movement; true when the target is in attack range now and out of it next tick. Skipped right after a hit
    * (hurtTime > 7) so one exit does not turn into a hit every tick at low charge.
    */
   private boolean isExitingRange() {
      LivingEntity t = this.target;
      if (t == null || t.hurtTime > 7 || !this.shouldAttack()) {
         return false;
      }
      Vec3 selfMove = mc.player.position().subtract(mc.player.xo, mc.player.yo, mc.player.zo);
      Vec3 targetMove = t.position().subtract(t.xo, t.yo, t.zo);
      Vec3 eyes = mc.player.getEyePosition(1.0F).add(selfMove);
      AABB box = t.getBoundingBox().move(targetMove);
      double dx = Mth.clamp(eyes.x, box.minX, box.maxX) - eyes.x;
      double dy = Mth.clamp(eyes.y, box.minY, box.maxY) - eyes.y;
      double dz = Mth.clamp(eyes.z, box.minZ, box.maxZ) - eyes.z;
      Vec3 visible = this.visibleAimPoint(t);
      double maximumAttackRange = this.getMaximumAttackRange();
      double range = visible != null && CombatRaycast.canReachPoint(t, visible, maximumAttackRange, false)
         ? maximumAttackRange : this.throughWalls.get() ? this.wallReach() : 0.0;
      return Math.sqrt(dx * dx + dy * dy + dz * dz) > range;
   }

   /** Directional shield check; an axe is an attack policy, not a reason to hide the shield state. */
   private boolean wouldShieldBlock(LivingEntity entity) {
      if (!(entity instanceof Player) || ProtocolUtil.isOlderThanOrEqual1_8()) {
         return false;
      }
      ItemStack blockingWith = entity.getItemBlockingWith();
      if (blockingWith == null) {
         return false;
      }
      net.minecraft.world.item.component.BlocksAttacks blocks = blockingWith.get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
      if (blocks == null) {
         return false;
      }
      // LivingEntity.applyItemBlocking: angle between the defender's head yaw and the direction to the attacker
      Vec3 view = entity.calculateViewVector(0.0F, entity.getYHeadRot());
      Vec3 to = mc.player.position().subtract(entity.position());
      to = new Vec3(to.x, 0.0, to.z).normalize();
      double angle = Math.acos(Mth.clamp(to.dot(view), -1.0, 1.0));
      return blocks.resolveBlockedDamage(mc.player.damageSources().playerAttack(mc.player), 1.0F, angle) > 0.0F;
   }

   // ---- Cryptix 2.7 Rotations（RotationUtils.getRotations 的 BlocksMC / Vulcan 分支）----
   private float cryptixYaw;
   private float cryptixPitch;
   /** Cryptix KillAura.rotTick：转向同一目标的 tick 数；换目标 -1，一次转超过 40° 记 -2。BlocksMC 格挡要 > 0 才打。 */
   private int cryptixRotTick;
   private LivingEntity cryptixRotTarget;
   private final java.util.Random cryptixRandom = new java.util.Random();

   private float[] cryptixRotation(LivingEntity e) {
      if (e != this.cryptixRotTarget) {
         this.cryptixRotTarget = e;
         this.cryptixRotTick = -1;
      }

      this.cryptixRotTick++;
      double x = e.getX() + (e.getX() - e.xo) - mc.player.getX();
      double y = e.getY() - 3.4 + e.getEyeHeight() - mc.player.getY() + mc.player.getEyeHeight();
      double z = e.getZ() + (e.getZ() - e.zo) - mc.player.getZ();
      double dist = Math.sqrt(x * x + z * z);
      float targetYaw = (float)Math.toDegrees(-Math.atan(x / z));
      float targetPitch = (float)(-Math.toDegrees(Math.atan(y / dist)));
      if (this.cryptixRotations.is("Vulcan")) {
         if (mc.player.getY() < e.getY()) {
            targetPitch = 0.05F;
         }

         if (e.getY() + 1.0 > mc.player.getY() + mc.player.getEyeHeight()) {
            targetPitch = (float)(-Math.toDegrees(Math.atan((e.getY() - 3.3 + e.getEyeHeight() - mc.player.getY() + 1.0) / dist)));
         }
      }

      if (x < 0.0 && z < 0.0) {
         targetYaw = (float)(90.0 + Math.toDegrees(Math.atan(z / x)));
      } else if (x > 0.0 && z < 0.0) {
         targetYaw = (float)(-90.0 + Math.toDegrees(Math.atan(z / x)));
      }

      if (this.cryptixYaw == 0.0F) {
         float[] server = RotationUtil.serverRotation;
         this.cryptixYaw = server != null && server.length >= 2 ? server[0] : mc.player.getYRot();
      }

      float yawDiff = Mth.wrapDegrees(targetYaw - this.cryptixYaw);
      float f = (float)(mc.options.sensitivity().get() * 0.6F + 0.2F);
      float gcd = f * f * f * 1.2F;
      targetYaw = this.cryptixYaw + Math.round((targetYaw - this.cryptixYaw) / gcd) * gcd;
      targetPitch = Mth.clamp(this.cryptixPitch + Math.round((targetPitch - this.cryptixPitch) / gcd) * gcd, -90.0F, 90.0F);
      this.cryptixYaw = Mth.wrapDegrees(targetYaw);
      float pitchDiff = Mth.wrapDegrees(this.cryptixPitch - targetPitch);
      if (Math.abs(yawDiff) >= 40.0F) {
         this.cryptixRotTick = -2;
      }

      float min = -this.cryptixRandom.nextFloat() * 10.0F;
      float max = this.cryptixRandom.nextFloat() * 5.0F;
      float randomFloat = min + this.cryptixRandom.nextFloat() * (max - min);
      if (Math.abs(pitchDiff) > 7.5) {
         this.cryptixPitch = Mth.clamp(targetPitch - randomFloat, -90.0F, 90.0F);
      }

      return new float[]{Mth.wrapDegrees(this.cryptixYaw), Mth.clamp(this.cryptixPitch, -90.0F, 90.0F)};
   }

   // ---- Cryptix 2.7 AutoBlock BlocksMC ----
   /** Cryptix KillAura.asw：BlocksMC 格挡循环所处的 tick（Speed Cryptix BlocksMC2 读它）。 */
   public int cryptixAsw;
   private int cryptixAttacks;

   /**
    * Cryptix BlocksMC 自动格挡（不看 CPS，固定节奏）：
    * 第 1 tick 打一下 + 交互 + 格挡，然后放出 Blink 攒的包；第 2 tick 开 Blink，每第 3 次攻击用"切走再切回 + 使用物品"
    * 重新举剑（不发 C07）并直接回到第 1 tick，其余时候发 C07 松开格挡；第 3 tick 什么都不做。
    * 目标出格挡距离 / 手里不是剑时清空状态并交回普通攻击流程。
    *
    * @return true = 本 tick 已由这里处理，跳过普通攻击
    */
   private boolean cryptixBlocksMCTick() {
      if (!this.autoBlock.is("BlocksMC (Cryptix)")) {
         return false;
      }

      if (!LegacyCombat.isLegacyServer() || !this.shouldBlock() || this.getModule(AutoGapple.class).isEating()) {
         this.cryptixReset();
         return false;
      }

      this.cryptixAsw++;
      switch (this.cryptixAsw) {
         case 1:
            double range = BlinkComponent.blinking ? this.getMaximumAttackRange() : 3.0;
            boolean attacked = false;
            boolean rotated = this.cryptixRotations.is("Off") ? this.rotation != null : this.cryptixRotTick > 0;
            if (rotated && PlayerUtil.getDistanceToEntityBox(this.target) <= range && this.shouldAttack()) {
               this.attack();
               this.sendPacket(PacketUtils.interactPacket(this.target, mc.player.isShiftKeyDown(), InteractionHand.MAIN_HAND));
               this.cryptixAttacks++;
               attacked = true;
            }

            if (!attacked) {
               this.cryptixAttacks = 0;
               this.sendPacket(new net.minecraft.network.protocol.game.ServerboundSwingPacket(InteractionHand.MAIN_HAND));
            }

            this.sendBlockPackets(false);
            this.isBlocking = true;
            BlinkComponent.blinking = false;
            BlinkComponent.dispatch();
            this.blinked = false;
            break;
         case 2:
            BlinkComponent.blinking = true;
            this.blinked = true;
            this.blinkGuard.reset();
            if (this.cryptixAttacks % 3 == 0) {
               int slot = mc.player.getInventory().getSelectedSlot();
               this.sendPacket(new ServerboundSetCarriedItemPacket((slot + 2) % 8));
               this.sendPacket(new ServerboundSetCarriedItemPacket(slot));
               this.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
               this.cryptixAsw = 0;
            } else {
               this.unblock();
            }
            break;
         default:
            this.cryptixAsw = 0;
      }

      return true;
   }

   private void cryptixReset() {
      if (this.cryptixAsw == 0 && this.cryptixAttacks == 0) {
         return;
      }

      this.cryptixAsw = 0;
      this.cryptixAttacks = 0;
      if (this.blinked) {
         BlinkComponent.blinking = false;
         BlinkComponent.dispatch();
         this.blinked = false;
      }

      if (this.isBlocking && this.isHoldingSword()) {
         this.unblock();
      }
   }

   private boolean preTickBlock() {
      if (!LegacyCombat.isLegacyServer()) {
         return false;
      }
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
      if (!LegacyCombat.isLegacyServer()) {
         this.unblock();
         return false;
      }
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
      if (!LegacyCombat.isLegacyServer()) {
         this.block();
         return;
      }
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
               this.blockKeyHeld = true;
            } else {
               this.releaseBlockKey();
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
      if (!LegacyCombat.isLegacyServer()) {
         this.blockModern();
         return;
      }
      ItemStack heldItem = mc.player.getMainHandItem();
      if (heldItem != null && InventoryUtil.isSword(heldItem) && !InventoryUtil.isRightClickableItem(heldItem)) {
         if (!this.isBlocking || this.autoBlock.is("Vanilla")) {
            // Vanilla + AutoGapple 吃苹果中：以前整个攒包期（约 32 tick）都不发格挡，期间 ArmorBreaker 换剑 / 释放的 C03
            // 会让服务端取消格挡且一直补不回来（漏防）。攒包期服务端手持的仍是剑，格挡是合法的；
            // 直接发出（不进 AutoGapple 缓存），保证换剑后服务端立刻重新格挡。苹果真正使用时 AutoGapple 会自己切换并在吃完后重新举剑。
            boolean eatBypass = this.getModule(AutoGapple.class).eating && this.autoBlock.is("Vanilla");
            if (interact && !this.isBlocking) {
               ServerboundInteractPacket interactPacket = PacketUtils.interactPacket(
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

   private InteractionHand modernBlockingHand() {
      if (mc.player == null || mc.player.isSpectator()) {
         return null;
      }
      for (InteractionHand hand : InteractionHand.values()) {
         ItemStack stack = mc.player.getItemInHand(hand);
         if (!stack.isEmpty() && stack.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS)
            && stack.getUseDuration(mc.player) > 0 && !mc.player.getCooldowns().isOnCooldown(stack)
            && (!mc.player.isUsingItem() || mc.player.getUsedItemHand() == hand && mc.player.getUseItem() == stack)) {
            return hand;
         }
      }
      return null;
   }

   private boolean isUsingAuraBlock() {
      return this.modernBlockHand != null && mc.player != null && mc.player.isUsingItem()
         && mc.player.getUsedItemHand() == this.modernBlockHand && mc.player.getUseItem() == this.modernBlockStack
         && mc.player.getItemInHand(this.modernBlockHand) == this.modernBlockStack;
   }

   private void blockModern() {
      if (mc.gameMode == null || mc.level == null || !this.shouldBlock()) {
         this.unblock();
         return;
      }
      if (!this.isUsingAuraBlock()) {
         this.modernBlockHand = null;
         this.modernBlockStack = ItemStack.EMPTY;
         this.isBlocking = false;
         this.releaseBlockKey();
         // Never take ownership of manual item use (including eating or a manually raised shield).
         if (mc.player.isUsingItem() || this.getModule(AutoGapple.class).isEating()) {
            return;
         }
         InteractionHand hand = this.modernBlockingHand();
         if (hand == null) {
            return;
         }
         mc.gameMode.useItem(mc.player, hand);
         if (!mc.player.isUsingItem() || mc.player.getUsedItemHand() != hand
            || mc.player.getUseItem() != mc.player.getItemInHand(hand)) {
            return;
         }
         this.modernBlockHand = hand;
         this.modernBlockStack = mc.player.getUseItem();
      }
      this.isBlocking = true;
      // Vanilla releases active use when keyUse is up; retain the real local use and its normal slowdown.
      Keys.setState(Keys.code(mc.options.keyUse), true);
      this.blockKeyHeld = true;
   }

   /** Aura 持有的右键（旧版 HYT 或现代物品使用），结束后恢复玩家真实按键状态。 */
   private boolean blockKeyHeld;

   private void releaseBlockKey() {
      if (this.blockKeyHeld) {
         this.blockKeyHeld = false;
         Keys.setState(Keys.code(mc.options.keyUse), Keys.isPhysicallyDown(mc.options.keyUse));
      }
   }

   /**
    * 不该格挡时解除：目标在格挡距离外、手里不是剑（被换成斧头/方块等）、AutoBlock 关了。
    * 以前只有目标列表清空才 unblock，目标还在但走出格挡距离时服务端一直处于格挡（减速、不能疾跑）。
    * 手里已经不是剑时服务端那边的格挡随换手结束了，只同步本地状态，不发 C07（否则会打断吃东西等）。
    */
   private void dropBlockIfNotNeeded() {
      if (!LegacyCombat.isLegacyServer()) {
         this.isBlocking = this.isUsingAuraBlock();
         if (!this.isBlocking || this.autoBlock.is("None") || !this.shouldBlock()) {
            this.unblock();
         }
         return;
      }
      if (this.autoBlock.is("HYT")) {
         if (!this.shouldBlock()) {
            this.releaseBlockKey();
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
      if (!LegacyCombat.isLegacyServer() || this.modernBlockHand != null) {
         if (mc.gameMode != null && mc.level != null && this.isUsingAuraBlock()) {
            mc.gameMode.releaseUsingItem(mc.player);
         }
         this.modernBlockHand = null;
         this.modernBlockStack = ItemStack.EMPTY;
         this.isBlocking = false;
         this.releaseBlockKey();
         return;
      }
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

   public enum AttackResult { SENT, NOT_FACING, SKIPPED }

   public AttackResult attack() {
      if (!this.canAttackTarget(this.target)) {
         return AttackResult.NOT_FACING;
      }
      if (!this.canAttack(this.target)) {
         return AttackResult.SKIPPED;
      }
      if (this.autoBlock.is("Release")) {
         this.unblock();
      }

      AutoGapple gapple = this.getModule(AutoGapple.class);
      boolean direct = gapple.isEnabled() && gapple.alwaysAttack.get() && gapple.eating;
      // 1.8.9: called for every attack, not only while eating. Outside an apple it always allows the hit but decays
      // the Grim cancelBuffer model by on-aim hits; calling it only while eating left the buffer at 1 after the first
      // off-aim hit forever, so every later apple held all off-aim hits (only targets straight ahead were hit).
      boolean send = !gapple.isEnabled() || gapple.prepareDirectAttack(this.target);
      if (direct && !send) return AttackResult.SKIPPED;
      try (AuraAttackGuard.Scope ignored = AuraAttackGuard.begin(this.target, this)) {
         if (direct) {
            de.florianmichael.viamcp.fixes.AttackOrder.sendFixedAttackNoPacketEvent(mc.player, this.target);
         } else {
            de.florianmichael.viamcp.fixes.AttackOrder.sendFixedAttack(mc.player, this.target);
         }
         this.perfectHitTimer.reset();
      }
      return AttackResult.SENT;
   }

   public boolean canAttack(LivingEntity entity) {
      if (entity == null) {
         return false;
      }
      if (this.addons.isEnabled("Hit Select")) {
         if (mc.player.hurtTime >= 5 && !this.autoHitSelect) {
            this.doHitSelect = false;
         } else if (this.getDistanceToEntity(this.target) < this.hitSelectRange.getValue().floatValue()) {
            this.doHitSelect = true;
         }

         if (this.getDistanceToEntity(this.target) > this.hitSelectRange.getValue().floatValue()) {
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
      if (mc.level == null || mc.player == null) {
         return;
      }

      double range = Math.max(this.searchRange.getValue().doubleValue(), this.getMaximumAttackRange());
      AABB searchBox = mc.player.getBoundingBox().inflate(range);
      for (Entity entity : mc.level.getEntities(mc.player, searchBox, candidate -> candidate instanceof LivingEntity)) {
         LivingEntity e = (LivingEntity)entity;
         if (this.isValid(e)
               && PlayerUtil.getDistanceToEntityBox(e) <= range
               && (this.fov.getValue() == 180.0F || RotationUtil.getRotationDifference(e) <= this.fov.getValue())
            && (!this.shieldPolicy.is("Skip") || !this.wouldShieldBlock(e))
            && (this.throughWalls.get() || this.visibleAimPoint(e) != null)) {
            this.targets.add(e);
         }
      }
   }

   public double getDistanceToEntity(Entity entity) {
      String var2 = this.rangeMode.getValue();
      switch (var2) {
         case "Client":
            return PlayerUtil.getDistanceToEntityBox(entity);
         case "Server":
         case "Server Test":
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
            return PlayerUtil.getDistanceToEntityBox(entity);
      }
   }

   public boolean isValid(Entity entity) {
      if (wtf.moonlight.util.ClientVisualEntities.isVisual(entity)) {
         return false;
      }
      if (this.filter.isEnabled("Teams") && PlayerUtil.isInTeam(entity)) {
         return false;
      } else if (!(entity instanceof LivingEntity) || !this.targetOption.isEnabled("Dead") && !entity.isAlive() || entity == mc.player) {
         return false;
      } else if ((this.targetOption.isEnabled("Invisible") || !entity.isInvisible())
         && this.targetOption.isEnabled("Players")
         && entity instanceof Player) {
         return wtf.moonlight.module.impl.misc.IRC.isIrcFriend(entity) || this.filter.isEnabled("Friends") && Client.INSTANCE.getFriendManager().isFriend((Player)entity)
            ? false
            : !this.isEnabled(AntiBot.class) || !this.getModule(AntiBot.class).isBot((Player)entity);
      } else {
         return this.targetOption.isEnabled("Mobs") && PlayerUtil.isMob(entity) || this.targetOption.isEnabled("Animals") && PlayerUtil.isAnimal(entity);
      }
   }

   public boolean shouldAttack() {
      if (this.target == null || !this.isActivationAllowed() || !this.shieldAllowsAttack(this.target)) {
         return false;
      }
      double range = this.getMaximumAttackRange();
      Vec3 point = this.visibleAimPoint(this.target);
      return point != null && CombatRaycast.canReachPoint(this.target, point, range, false)
         || this.throughWalls.get() && this.wallReach() > 0.0
            && PlayerUtil.getDistanceToEntityBox(this.target) <= this.wallReach();
   }

   /** Shared by Aura and its supplementary attacks; the final ray is never inferred from eye-to-eye visibility. */
   public boolean canAttackTarget(LivingEntity entity) {
      if (entity == null || mc.level == null || !this.isActivationAllowed() || !this.isValid(entity)
         || !LegacyCombat.isLegacyServer() && mc.player.isUsingItem()
         || !this.shieldAllowsAttack(entity)) {
         return false;
      }
      double range = this.getMaximumAttackRange();
      float[] facing = RotationUtil.serverRotation;
      AutoGapple gapple = this.getModule(AutoGapple.class);
      if (gapple.isEnabled() && gapple.eating && this.rotation != null && this.rotation.length >= 2) {
         // Eating holds every C03, so serverRotation stays frozen at the start of the apple and only targets in that
         // direction passed this ray (hits only "in front"). Use the aim of this tick like 1.8.9 (no facing ray there);
         // AutoGapple.prepareDirectAttack still decides which direct hits Grim will settle.
         facing = this.rotation;
      }
      if (CombatRaycast.hitsTarget(entity, facing, range, false)) {
         return true;
      }
      if (!this.throughWalls.get()) {
         return false;
      }
      if (this.addons.isEnabled("Ray Cast")) {
         return CombatRaycast.hitsTarget(entity, facing, this.wallReach(), true);
      }
      Vec3 visible = this.visibleAimPoint(entity);
      return visible != null && CombatRaycast.canReachPoint(entity, visible, range, false)
         || this.wallReach() > 0.0 && PlayerUtil.getDistanceToEntityBox(entity) <= this.wallReach();
   }

   public boolean isActivationAllowed() {
      if (mc.player == null || mc.player.isSpectator() || !mc.player.isAlive()
         || !LegacyCombat.isLegacyServer() && mc.player.isUsingItem() && !this.isUsingAuraBlock()
         || this.noBlink.get() && this.isEnabled(Blink.class)
         || this.noInventory.get() && mc.gui.screen() instanceof AbstractContainerScreen
         || this.noScaffold.get() && this.isEnabled(Scaffold.class)
         || this.noBedNuker.get() && this.isEnabled(BedNuker.class) && this.getModule(BedNuker.class).bedPos != null
         || Clutch.isWorking()) {
         return false;
      }
      ItemStack held = mc.player.getMainHandItem();
      // Native spear thrusts use piercingAttack(), not the ordinary attack packet Aura sends.
      if (held.has(net.minecraft.core.component.DataComponents.PIERCING_WEAPON)) {
         return false;
      }
      boolean weapon = InventoryUtil.isSword(held) || InventoryUtil.isAxe(held)
         || held.is(Items.TRIDENT) || held.is(Items.MACE);
      return (!this.weaponOnly.get() || weapon)
         && (!this.clickOnly.get() || mc.isWindowActive() && mc.gui.screen() == null && Keys.isPhysicallyDown(mc.options.keyAttack));
   }

   private boolean shieldAllowsAttack(LivingEntity entity) {
      return this.shieldPolicy.is("Attack") || !this.wouldShieldBlock(entity)
         || this.shieldPolicy.is("Axe Only") && InventoryUtil.isAxe(mc.player.getMainHandItem());
   }

   private double wallReach() {
      return Math.min(this.getMaximumAttackRange(), this.wallAttackRange.getValue());
   }

   /** Reach may extend KillAura's configured attack range. */
   public double getMaximumAttackRange() {
      double triggerRange = this.attackRange.getValue();
      if (mc.player == null || mc.level == null || Client.INSTANCE.getModuleManager() == null) {
         return triggerRange;
      }
      Reach reach = this.getModule(Reach.class);
      return reach != null && reach.isEnabled() ? Math.max(triggerRange, reach.range.getValue()) : triggerRange;
   }

   private void resetAimState() {
      this.resetAimState(true);
   }

   private void resetAimState(boolean resetTurn) {
      RotationUtil.releaseNaturalRotation();
      this.combatGeneration++;
      this.aimEntity = null;
      this.aimEntityPosition = null;
      this.prevRotation = this.rotation = null;
      this.prevVec = this.currentVec = this.targetVec = null;
      if (resetTurn) this.ednYawJitter = this.ednPitchJitter = 0.0F;
      this.yawNoise = this.pitchNoise = 0.0F;
      this.yawRemainder = this.pitchRemainder = 0.0F;
      this.noiseTicks = 0;
   }

   private void pauseCombat() {
      if (mc.player != null) {
         this.unblock();
         this.releaseBlockKey();
      } else {
         this.isBlocking = false;
         this.modernBlockHand = null;
         this.modernBlockStack = ItemStack.EMPTY;
         this.blockKeyHeld = false;
      }
      if (this.blinked) {
         BlinkComponent.dispatch();
         BlinkComponent.blinking = false;
         this.blinked = false;
      }
      this.target = null;
      this.renderBlocking = false;
      this.clicks = this.blinkTicks = 0;
      this.nextClickAt = 0L;
      this.resetAimState();
   }

   private Vec3 preferredAimPoint(LivingEntity entity) {
      AABB box = entity.getBoundingBox();
      Vec3 point = switch (this.aimMode.getValue()) {
         case "Head" -> entity.position().add(0.0, entity.getEyeHeight(), 0.0);
         case "Torso" -> entity.position().add(0.0, entity.getBbHeight() * 0.75, 0.0);
         case "Legs" -> entity.position().add(0.0, entity.getBbHeight() * 0.3, 0.0);
         case "Test" -> new Vec3(entity.getX(), Mth.clamp(mc.player.getEyePosition(1.0F).y, box.minY + 0.1, box.maxY - 0.1), entity.getZ());
         default -> RotationUtil.getBestHitVec(entity);
      };
      if (this.smartVec.get() && this.aimEntity == entity && this.currentVec != null && this.aimEntityPosition != null) {
         point = this.currentVec.add(entity.position().subtract(this.aimEntityPosition));
      }
      if (this.heuristics.get()) {
         point = RotationUtil.heuristics(entity, point);
      }
      if (this.inRange.get()) {
         double lower = entity.getY() + entity.getEyeHeight() * Math.min(this.minAimRange.getValue(), this.maxAimRange.getValue());
         double upper = entity.getY() + entity.getEyeHeight() * Math.max(this.minAimRange.getValue(), this.maxAimRange.getValue());
         point = new Vec3(point.x, Mth.clamp(point.y, lower, upper), point.z);
      }
      return CombatRaycast.clampToBox(box, point);
   }

   private Vec3 visibleAimPoint(LivingEntity entity) {
      if (!this.aimPoints.containsKey(entity.getId())) {
         Vec3 preferred = this.preferredAimPoint(entity);
         boolean sample = !this.throughWalls.get() || this.bruteforce.get();
         double search = Math.max(this.searchRange.getValue(), this.rotationRange.getValue());
         double attackRange = this.getMaximumAttackRange();
         search = Math.max(search, attackRange);
         Vec3 point = sample ? CombatRaycast.findVisiblePoint(entity, preferred, attackRange, search)
            : CombatRaycast.canReachPoint(entity, preferred, search, false) ? preferred : null;
         this.aimPoints.put(entity.getId(), point);
      }
      return this.aimPoints.get(entity.getId());
   }

   public boolean shouldBlock() {
      return this.target != null && mc.player != null
         && PlayerUtil.getDistanceToEntityBox(this.target) <= this.blockRange.getValue().floatValue()
         && (LegacyCombat.isLegacyServer() ? this.isHoldingSword() : this.modernBlockingHand() != null);
   }

   public float[] calcToEntity(LivingEntity entity) {
      if (!this.customAim() && !this.cryptixRotations.is("Off")) {
         return this.cryptixRotation(entity);
      }
      if (!this.customAim()) {
         return this.ednavenRotation(entity);
      }
      this.prevVec = this.currentVec;
      Vec3 point = this.visibleAimPoint(entity);
      if (point == null) {
         point = this.preferredAimPoint(entity);
      }
      this.currentVec = this.targetVec = point;
      this.aimEntity = entity;
      this.aimEntityPosition = entity.position();

      float[] desired = RotationUtil.getRotations(point);
      float[] baseline = RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      desired[0] = baseline[0] + Mth.wrapDegrees(desired[0] - baseline[0]);
      this.updateAimNoise();
      float[] varied = {desired[0] + this.yawNoise, Mth.clamp(desired[1] + this.pitchNoise, -90.0F, 90.0F)};
      // Once a visible point is in attack reach, drift must stay in that same reach band.
      // Rotation range alone can accept a ray to farther feet that an actual attack cannot reach.
      double attackRange = this.getMaximumAttackRange();
      double range = CombatRaycast.canReachPoint(entity, point, attackRange, this.throughWalls.get())
         ? attackRange : Math.max(this.rotationRange.getValue(), attackRange);
      // Noise is constrained by the real hitbox and visible ray, never allowed to point through nearby cover.
      if (CombatRaycast.hitsTarget(entity, varied, range, this.throughWalls.get())) {
         desired = varied;
      } else {
         // A narrow opening may constrain one axis only; retain legal drift on the other axis.
         float[] pitchOnly = {desired[0], varied[1]};
         float[] yawOnly = {varied[0], desired[1]};
         if (CombatRaycast.hitsTarget(entity, pitchOnly, range, this.throughWalls.get())) {
            desired = pitchOnly;
         } else if (CombatRaycast.hitsTarget(entity, yawOnly, range, this.throughWalls.get())) {
            desired = yawOnly;
         }
      }
      if (!this.randomize.get() && this.smartRotation.get() && this.prevRotation != null
         && CombatRaycast.hitsTarget(entity, this.prevRotation, range, this.throughWalls.get())) {
         desired = this.prevRotation.clone();
      }
      desired[1] = Mth.clamp(desired[1], -90.0F, 90.0F);
      return desired;
   }

   private float[] quantizeVisibleRotation(LivingEntity entity, float[] baseline, float[] desired, double range) {
      float[] input = {desired[0] + this.yawRemainder, Mth.clamp(desired[1] + this.pitchRemainder, -90.0F, 90.0F)};
      float[] quantized = RotationUtil.applyGCDFix(baseline, input);
      this.yawRemainder = input[0] - quantized[0];
      this.pitchRemainder = input[1] - quantized[1];
      if (!CombatRaycast.hitsTarget(entity, desired, range, this.throughWalls.get())
         || CombatRaycast.hitsTarget(entity, quantized, range, this.throughWalls.get())) {
         return quantized;
      }
      // At a thin opening, rounding to the nearest mouse step can cross the cover. Try adjacent legal steps.
      float step = (float)RotationUtil.sensitivityStep();
      float[] best = null;
      double score = Double.POSITIVE_INFINITY;
      int yawCounts = (int)Math.round((quantized[0] - baseline[0]) / step);
      int pitchCounts = (int)Math.round((quantized[1] - baseline[1]) / step);
      for (int yaw = -1; yaw <= 1; yaw++) {
         for (int pitch = -1; pitch <= 1; pitch++) {
            float[] candidate = {RotationUtil.applySensitivityCounts(baseline[0], yawCounts + yaw),
               Mth.clamp(RotationUtil.applySensitivityCounts(baseline[1], pitchCounts + pitch), -90.0F, 90.0F)};
            if (CombatRaycast.hitsTarget(entity, candidate, range, this.throughWalls.get())) {
               double error = Math.pow(Mth.wrapDegrees(candidate[0] - desired[0]), 2) + Math.pow(candidate[1] - desired[1], 2);
               if (error < score) {
                  best = candidate;
                  score = error;
               }
            }
         }
      }
      if (best != null) {
         this.yawRemainder = this.pitchRemainder = 0.0F;
         return best;
      }
      return CombatRaycast.hitsTarget(entity, baseline, range, this.throughWalls.get()) ? baseline.clone() : quantized;
   }

   private boolean customAim() {
      return this.customRotationSetting.get();
   }

   private boolean randomizeShown() {
      return this.customAim() && this.randomize.get();
   }

   /**
    * EdNaven 3.3 Module_KillAura 转头（CFR 版 xheoshe/jcxos/ixhx + Class_396/Class_297）：
    * 瞄眼睛（蜘蛛网里瞄 30% 身高），看不到就在贴近自己的竖线和中心竖线上从 75% 往下找；
    * 叠加随机游走抖动（yaw ±0.5、pitch ±1 每 tick），抖动后射线不再打中目标就清零；
    * 每轴限速 Rotation Speed，再按鼠标步长量化。
    */
   private float[] ednavenRotation(LivingEntity entity) {
      float[] baseline = RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      double attackRange = this.getMaximumAttackRange();
      double aimRange = Math.max(this.rotationRange.getValue(), attackRange);
      Vec3 point = this.ednavenAimPoint(entity, aimRange);
      this.prevVec = this.currentVec;
      this.currentVec = this.targetVec = point;
      this.aimEntity = entity;
      this.aimEntityPosition = entity.position();

      float[] raw = RotationUtil.getRotations(point);
      raw[0] = baseline[0] + Mth.wrapDegrees(raw[0] - baseline[0]);
      raw[1] = Mth.clamp(raw[1], -90.0F, 90.0F);
      this.ednYawJitter += this.aimRandom.nextFloat() - 0.5F;
      this.ednPitchJitter += (this.aimRandom.nextFloat() - 0.5F) * 2.0F;
      float[] desired = {raw[0] + this.ednYawJitter, Mth.clamp(raw[1] + this.ednPitchJitter, -90.0F, 90.0F)};
      // 能在攻击距离内打到就把抖动限制在攻击距离里，避免抖到够不着的脚上
      double range = CombatRaycast.canReachPoint(entity, point, attackRange, this.throughWalls.get()) ? attackRange : aimRange;
      if (!CombatRaycast.hitsTarget(entity, desired, range, this.throughWalls.get())) {
         this.ednYawJitter = this.ednPitchJitter = 0.0F;
         desired = raw;
      }

      float speed = this.rotationSpeed.getValue();
      float yawStep = Mth.clamp(Mth.wrapDegrees(desired[0] - baseline[0]), -speed, speed);
      float pitchStep = Mth.clamp(desired[1] - baseline[1], -speed, speed);
      float[] limited = {baseline[0] + yawStep, Mth.clamp(baseline[1] + pitchStep, -90.0F, 90.0F)};
      return this.quantizeVisibleRotation(entity, baseline, limited, range);
   }

   private Vec3 ednavenAimPoint(LivingEntity entity, double range) {
      Vec3 eye = entity.getEyePosition();
      Vec3 aim = mc.level.getBlockState(BlockPos.containing(eye)).is(Blocks.COBWEB)
         ? entity.position().add(0.0, entity.getBbHeight() * 0.3, 0.0) : eye;
      if (this.ednavenVisible(entity, aim, range)) {
         return aim;
      }
      AABB box = entity.getBoundingBox();
      Vec3 from = mc.player.getEyePosition();
      double x = Mth.clamp(from.x, box.minX + 0.05, box.maxX - 0.05);
      double z = Mth.clamp(from.z, box.minZ + 0.05, box.maxZ - 0.05);
      double height = box.maxY - box.minY;
      for (double fraction : new double[]{0.75, 0.5, 0.3, 0.1}) {
         double y = box.minY + height * fraction;
         Vec3 near = new Vec3(x, y, z);
         if (this.ednavenVisible(entity, near, range)) {
            return near;
         }
         Vec3 center = new Vec3(entity.getX(), y, entity.getZ());
         if (this.ednavenVisible(entity, center, range)) {
            return center;
         }
      }
      // EdNaven 到这里会继续瞄被挡住的眼睛；窄缝里再用网格采样找一个看得见的点
      Vec3 visible = CombatRaycast.findVisiblePoint(entity, aim, this.getMaximumAttackRange(), range);
      return visible != null ? visible : aim;
   }

   private boolean ednavenVisible(LivingEntity entity, Vec3 point, double range) {
      return CombatRaycast.hitsTarget(entity, RotationUtil.getRotations(point), range, this.throughWalls.get());
   }

   private void updateAimNoise() {
      if (!this.randomize.get()) {
         this.yawNoise = this.pitchNoise = 0.0F;
         return;
      }
      if (--this.noiseTicks <= 0) {
         this.noiseTicks = 4 + this.aimRandom.nextInt(7);
         float yawStrength = this.noiseStrength.getValue();
         float pitchStrength = yawStrength * 0.65F;
         if (this.randomizerot.is("Random")) {
            yawStrength = this.yawStrength.getValue();
            pitchStrength = this.pitchStrength.getValue();
         } else if (this.randomizerot.is("Advanced")) {
            yawStrength = this.rdadvanceaddons.isEnabled("Randomize") ? this.yawStrengthAddon.getValue() : 0.0F;
            pitchStrength = this.rdadvanceaddons.isEnabled("Randomize") ? this.pitchStrengthAddon.getValue() : 0.0F;
         }
         this.noiseGoalYaw = (this.aimRandom.nextFloat() * 2.0F - 1.0F) * yawStrength;
         this.noiseGoalPitch = (this.aimRandom.nextFloat() * 2.0F - 1.0F) * pitchStrength;
      }
      float yawGoal = this.noiseGoalYaw;
      float pitchGoal = this.noiseGoalPitch;
      if (this.randomizerot.is("Advanced") && this.rdadvanceaddons.isEnabled("Sin Cos Random")) {
         double phase = System.nanoTime() * 1.0E-9 * this.frequency.getValue();
         yawGoal += (float)Math.sin(phase) * this.xStrengthAimPattern.getValue();
         pitchGoal += (float)Math.cos(phase * 0.83) * this.yStrengthAimPattern.getValue();
      }
      this.yawNoise += (yawGoal - this.yawNoise) * 0.22F;
      this.pitchNoise += (pitchGoal - this.pitchNoise) * 0.22F;
   }
}
