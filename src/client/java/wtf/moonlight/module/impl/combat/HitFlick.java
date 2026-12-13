package wtf.moonlight.module.impl.combat;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.awt.Color;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.hook.Hooks;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.misc.Debug;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.LegacyCombat;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.CombatRaycast;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.engine.Draw3D;

/**
 * Steers where a hit knocks the target.
 *
 * <p>Vanilla knockback has two parts. The base push (0.4, from {@code LivingEntity.hurt}) points away from the attacker's
 * position. The extra push (sprint hit +0.5, Knockback enchant +0.5 per level, {@code Player.causeExtraKnockback})
 * points along the attacker's yaw as the server has it when the attack packet arrives, i.e. the yaw of the last
 * movement packet. On 1.9+ the extra push first halves the velocity again, so the base share is 0.2; on 1.8 it is 0.4.
 * Without a sprint hit or Knockback the yaw changes nothing.
 *
 * <p>KillAura and manual hits (AimAssist, AutoClicker) are taken over: turn to the flick yaw for one tick, turn back,
 * attack (see {@link #deferAttack}). The client only turns and attacks; no extra packets. The hit lands one tick
 * later than it would have.
 */
@ModuleInfo(
   name = "HitFlick",
   category = Categor.Combat
)
public class HitFlick extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Auto", "Custom"}, "Auto", this);
  /** Custom: knockback direction relative to the normal one (away from you); positive = to your right. */
   private final SliderValue angle = new SliderValue("Angle", 90.0F, -180.0F, 180.0F, 5.0F, this, () -> this.mode.is("Custom"));

   private static final int DIRECTIONS = 48;
   private static final double SEARCH_RANGE = 5.0;
   private static final double SEARCH_STEP = 0.5;
  /** Falls of 3 blocks or less do no damage. */
   private static final int MIN_DEPTH = 4;
   private static final int MAX_SCAN = 96;
   private static final int VOID = Integer.MAX_VALUE;
   private static final int SAFE = -1;
  /** A flick smaller than this changes the push by a few degrees only; not worth delaying the hit. */
   private static final float MIN_FLICK = 6.0F;
  /** Head shown at the flick this many ticks (display only): one tick is too short to see in third person. */
   private static final int FLICK_TICKS = 2;

  /** Why a hit was or was not flicked; read by the Debug channel and the gametests. */
   public static int statSeen, statCancelled, statBlink, statNoTarget, statNoExtra, statNoPlan, statNoTurn, statFlicked;

   public static void resetStats() {
      statSeen = statCancelled = statBlink = statNoTarget = statNoExtra = statNoPlan = statNoTurn = statFlicked = statMissed = 0;
   }

   private record Plan(Vec3 dir, Vec3 spot) {}

  // Auto plan cache (per target, refreshed when it moves a block or every few ticks)
   private LivingEntity planTarget;
   private BlockPos planPos;
   private int planTick;
   private Plan plan;

   private LivingEntity lastFlickTarget;
  /** False until this tick's movement packet is on the wire; a flick must ride that packet, not the next one. */
   private boolean movementSent;
  /** Head yaw of the current flick and how many ticks of it are left to show (third person needs more than one). */
   private double flickYaw = Double.NaN;
   private int flickTicksLeft;

  // Arrow
   private LivingEntity shownTarget;
   private Vec3 shownDir;
   private Vec3 shownSpot;
   private boolean shownFlick;
   private double arrowYaw = Double.NaN;
   private double arrowAlpha;
   private long lastFrameNs;

   @Override
   public void onEnable() {
      this.reset();
  // Diagnostic: a cancelled START/STOP_SPRINTING leaves Grim with the wrong sprint state (Simulation .0294 every
  // tick until the next toggle). Name the handler that cancelled it.
      com.cubk.EventManager.CANCEL_TRACE = (event, method) -> {
         if (event instanceof PacketEvent packet && packet.getPacket() instanceof ServerboundPlayerCommandPacket command
            && (command.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING
            || command.getAction() == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING)) {
            Client.LOGGER.info("[HitFlick] sprint packet {} cancelled by {}.{} (client sprinting={}, pending={})",
               command.getAction(), method.getDeclaringClass().getSimpleName(), method.getName(),
               mc.player != null && mc.player.isSprinting(), this.pending != null);
         }
      };
   }

   @Override
   public void onDisable() {
      this.reset();
      com.cubk.EventManager.CANCEL_TRACE = null;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.reset();
   }

   private void reset() {
      this.pending = null;
      this.flickRotation = null;
      this.resendTick = Integer.MIN_VALUE;
      this.planTarget = null;
      this.planPos = null;
      this.planTick = 0;
      this.plan = null;
      this.lastFlickTarget = null;
      this.movementSent = false;
      this.flickYaw = Double.NaN;
      this.flickTicksLeft = 0;
      this.shownTarget = null;
      this.shownDir = null;
      this.shownSpot = null;
      this.arrowYaw = Double.NaN;
      this.arrowAlpha = 0.0;
   }

  // ---- Flick: turn, turn back, attack ----

  /** startAttack depth (HitFlickMinecraftMixin): attacks inside it are manual clicks / AutoClicker. */
   public static int manualAttack;

  /** Ticks counted at TickEvent (tickCount moves in the middle of the tick, between clicks and the aura). */
   private int clientTick;
   private LivingEntity pending;
  /** Tick whose movement packet carries the flick; the held hit goes out at the start of the tick after it. */
   private int flickTick;
   private int resendTick = Integer.MIN_VALUE;
   private float[] flickRotation;
   private float serverYawBefore;
  /** Movement keys of this tick before the move fix rewrote them (see {@link #onFlickInput}). */
   private float keyForward;
   private float keyStrafe;
  /** Debug: the flick tick's input after the sprint-safe move fix. */
   private String flickInput = "-";
  /** The held hit came from a left click (crosshair), not KillAura. */
   private boolean manualHit;
  /** The flick hit went out on {@link #resendTick}. */
   private boolean resentHit;
   public static int statMissed;

  /**
  * KillAura (AttackOrder) and manual clicks (MultiPlayerGameMode.attack inside startAttack) ask here before anything
  * is sent. When the hit should be steered, it is taken over. The client only turns and attacks:
  * <pre>
  * tick N  C03 with the flick yaw (move fix, head turns in third person)  - turn
  * tick N+1  start of the tick: ATTACK (+ swing)  - the server reads the flick yaw
  *  C03 with the aim again  - turn back
  * </pre>
  * The attack is sent once the client has turned back (its aim C03 follows the attack in the same tick), so Grim's
  * hit check sees a look at the target, while the knockback uses the flick the server has. Nothing extra is sent.
  *
  * @return true: the caller must not attack (no packet, no local attack, no swing)
  */
   public static boolean deferAttack(Entity entity) {
      if (Client.INSTANCE == null || Client.INSTANCE.getModuleManager() == null) {
         return false;
      }
      HitFlick module = Client.INSTANCE.getModuleManager().getModule(HitFlick.class);
      return module != null && module.isEnabled() && module.takeOver(entity);
   }

   private boolean takeOver(Entity entity) {
      if (mc.player == null || mc.level == null || mc.getConnection() == null
         || !(entity instanceof LivingEntity target) || !target.isAlive()) {
         return false;
      }
      statSeen++;
      if (this.pending != null) {
         statCancelled++;
         return true; // one hit per flick: a second click before it would reach the server first
      }
      if (this.clientTick == this.resendTick && this.resentHit) {
  // The flick hit already went out this tick. A second hit in the same tick would slow the client twice
  // (x0.6 each) while Grim allows one attack slow per tick without a Knockback sword: Simulation. Skip it,
  // like the 1.9+ cooldown would make it worthless anyway.
         statCancelled++;
         return true;
      }
      if (this.clientTick == this.resendTick) {
         return false; // this tick turns back to the aim; no new flick in it
      }
      AutoGapple gapple = this.getModule(AutoGapple.class);
      if (BlinkComponent.blinking || gapple.isEnabled() && gapple.eating) {
         statBlink++;
         return false; // movement packets are held: the flick would not reach the server before the hit
      }
      double extra = this.extraPush(mc.player.isSprinting());
      if (extra <= 0.0) {
         statNoExtra++;
         return false; // no sprint hit, no Knockback: the yaw changes nothing
      }
      Vec3 away = awayDir(target);
      Vec3 dir = this.desiredDir(target, away, basePush(), extra);
      if (dir == null) {
         statNoPlan++;
         return false; // Auto found no drop: leave the hit alone
      }
      float[] server = RotationUtil.serverRotation;
      float serverYaw = server.length >= 2 ? server[0] : mc.player.getYRot();
      float serverPitch = server.length >= 2 ? server[1] : mc.player.getXRot();
      float[] own = RotationUtil.currentRotation;
      float pitch = own != null && own.length >= 2 ? own[1] : mc.player.getXRot();
      float yaw = solveYaw(away, dir, basePush(), extra);
  // GCD-quantised before judging: a flick under one mouse count rounds back to the server's own yaw
      float[] flick = RotationUtil.applyGCDFix(new float[]{serverYaw, serverPitch},
         new float[]{serverYaw + Mth.wrapDegrees(yaw - serverYaw), pitch});
      if (Math.abs(Mth.wrapDegrees(flick[0] - serverYaw)) < MIN_FLICK) {
         statNoTurn++;
         return false; // the normal hit already pushes that way
      }
      statFlicked++;
      this.pending = target;
      this.manualHit = manualAttack > 0;
  // an attack after this tick's movement packet (aura on POST motion) turns on the next tick's packet
      this.flickTick = this.movementSent ? this.clientTick + 1 : this.clientTick;
      this.flickRotation = flick;
      this.serverYawBefore = serverYaw;
      this.flickInput = "-";
      this.lastFlickTarget = target;
      if (this.flickTick == this.clientTick) {
         this.applyFlick(flick);
      }
      return true;
   }

  /**
  * The flick goes through KillAura's own aim path ({@link KillAura#applyRotation}), so it gets the same movement
  * correction the aura uses (Silent: you keep walking the input direction while only the sent yaw turns). Kept for
  * one tick only: the next tick's movement packet is the turn back.
  *
  * <p>The head is written as well and held for {@link #FLICK_TICKS} ticks (display only). The renderer reads
  * {@code yHeadRot}, which the vanilla tick recomputes from the camera, so a one-tick flick never showed in third
  * person.
  */
   private void applyFlick(float[] flick) {
      KillAura aura = this.getModule(KillAura.class);
      if (aura != null && aura.isEnabled() && aura.rotationCorrection() != MovementCorrection.OFF) {
         aura.applyRotation(flick, 1);
      } else {
         RotationUtil.setRotation(flick, MovementCorrection.SILENT, 1, false);
      }
      this.flickYaw = flick[0];
      this.flickTicksLeft = FLICK_TICKS;
      LocalPlayer player = mc.player;
      player.yHeadRot = flick[0];
      player.ed().rotationPitchHead = flick[1];
   }

   @EventTarget
   public void onTick(TickEvent event) {
      this.clientTick++;
      this.movementSent = false;
      LivingEntity target = this.pending;
      if (target == null || mc.player == null || mc.level == null || mc.getConnection() == null) {
         return;
      }
      if (this.clientTick <= this.flickTick) {
         return; // the flick has not been sent yet
      }
      this.pending = null;
      this.resendTick = this.clientTick;
      this.resentHit = false;
      boolean valid = target.isAlive() && !target.isRemoved() && mc.level.getEntity(target.getId()) == target
         && mc.player.distanceTo(target) <= 6.0F;
  // The hit goes out one tick after the aura / click checked the range; both sides have moved since. Grim Reach
  // measures from the eyes to the target box: drop a hit that is now out of reach (3.007 blocks in the log).
      if (valid && boxDistance(mc.player.getEyePosition(), target) > mc.player.entityInteractionRange() - 0.05) {
         valid = false;
         statMissed++;
      }
  // Grim checks the hit against the look that follows it. For a click that is the crosshair one tick after the
  // click; if it moved off the target (mouse or target moved), the hit would be a Hitboxes flag: drop it,
  // like a vanilla click that misses.
      if (valid && this.manualHit && !CombatRaycast.hitsTarget(target,
         new float[]{mc.player.getYRot(), mc.player.getXRot()}, mc.player.entityInteractionRange(), false)) {
         valid = false;
         statMissed++;
      }
      boolean sent = false;
      if (valid && !Hooks.call(new AttackEvent(target)).isCancelled()) {
         mc.gameMode.ensureHasSentCarriedItem();
  // Through PacketEvent (Velocity / ArmorBreaker / AutoGapple watch attack packets). Not PacketUtils.attackPacket:
  // that tags it as a KillAura hit, and KillAura's replay guard ray-checks it against the last sent look, which
  // is the flick, so every wide flick was cancelled. The target was checked above; Grim checks the aim look.
         var listener = mc.getConnection();
         boolean swingFirst = ProtocolUtil.isOlderThanOrEqual1_8();
         if (swingFirst) {
            listener.send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
         }
         listener.send(new ServerboundAttackPacket(target.getId()));
         if (!swingFirst) {
            listener.send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
         }
         mc.player.swing(InteractionHand.MAIN_HAND, false);
         if (!mc.gameMode.isSpectator()) {
            mc.player.attack(target);
            mc.player.resetAttackStrengthTicker();
         }
         sent = true;
         this.resentHit = true;
      }
      if (Debug.on(Debug.Channel.HIT_FLICK)) {
         String line = String.format(Locale.ROOT, "[HitFlick] yaw %.1f->%.1f ROT(tick, input %s) -> %s -> aim ROT %s (sprint %s)",
            this.serverYawBefore, this.flickRotation[0], this.flickInput, sent ? "ATTACK" : "dropped", this.mode.getValue(),
            mc.player.isSprinting());
  // latest.log as well as chat: a gametest / a packet capture reads the log, not the HUD
         Client.LOGGER.info(line);
         DebugUtil.sendMessage(line);
      }
   }

   private static double boxDistance(Vec3 eyes, LivingEntity target) {
      var box = target.getBoundingBox();
      double x = Mth.clamp(eyes.x, box.minX, box.maxX);
      double y = Mth.clamp(eyes.y, box.minY, box.maxY);
      double z = Mth.clamp(eyes.z, box.minZ, box.maxZ);
      return eyes.distanceTo(new Vec3(x, y, z));
   }

  /** Manual clicks run before the modules' updates, a late aura after them: keep the flick as that tick's rotation. */
   @EventTarget
   @EventPriority(5000)
   public void onFlickRotation(UpdateEvent event) {
      if (this.pending != null && this.flickRotation != null && this.clientTick == this.flickTick) {
         this.applyFlick(this.flickRotation);
      }
   }

  /**
  * While a hit waits, a swing would reach the server before it (1.9+: a swing resets the attack strength, the hit
  * would be weak and lose the sprint bonus).
  */
   @EventTarget
   @EventPriority(Integer.MAX_VALUE)
   public void onPacket(PacketEvent event) {
      if (this.pending == null || event.getState() != PacketEvent.State.OUTGOING || event.isCancelled()) {
         return;
      }
      if (event.getPacket() instanceof ServerboundSwingPacket) {
         event.setCancelled(true);
      }
   }

  /** Runs before RotationUtil's move fix: keep the keys the player pressed. */
   @EventTarget
   @EventPriority(-1000)
   public void onKeys(MoveInputEvent event) {
      this.keyForward = event.getForward();
      this.keyStrafe = event.getStrafe();
   }

  /**
  * Move fix for the flick tick, after RotationUtil's (Silent picks the closest of the 8 inputs to where you walk).
  * Grim does not allow sprinting without a forward input (PredictionEngine.loopVectors: forwardMin = 1 while
  * sprinting), and vanilla drops the sprint without one, which loses the sprint hit. So while sprinting the input
  * must keep W relative to the flick yaw: the closest of W, W+A, W+D to the walk direction. For one tick you walk up
  * to 45 degrees off (more for a flick past 90 degrees) instead of losing the sprint; Simulation and the sprint packets
  * stay vanilla.
  */
   @EventTarget
   @EventPriority(1000)
   public void onFlickInput(MoveInputEvent event) {
      LocalPlayer player = mc.player;
      if (this.pending == null || this.clientTick != this.flickTick || player == null || !player.isSprinting()
         || event.getForward() > 0.0F || this.keyForward == 0.0F && this.keyStrafe == 0.0F) {
         return;
      }
      float[] rotation = RotationUtil.currentRotation;
      if (rotation == null || rotation.length < 2) {
         return;
      }
      double walk = Math.toDegrees(MovementUtil.direction(player.getYRot(), this.keyForward, this.keyStrafe));
      float bestStrafe = 0.0F;
      double best = Double.MAX_VALUE;
      for (float strafe = -1.0F; strafe <= 1.0F; strafe++) {
         double diff = Math.abs(Mth.wrapDegrees(walk - Math.toDegrees(MovementUtil.direction(rotation[0], 1.0, strafe))));
         if (diff < best) {
            best = diff;
            bestStrafe = strafe;
         }
      }
      event.setForward(1.0F);
      event.setStrafe(bestStrafe);
      this.flickInput = String.format(Locale.ROOT, "W%s %.0f off", bestStrafe > 0 ? "A" : bestStrafe < 0 ? "D" : "", best);
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }
      this.setTag(this.mode.getValue());
  // hold the head at the flick yaw: the vanilla tick recomputed it from the camera before this ran
      if (this.flickTicksLeft > 0) {
         this.flickTicksLeft--;
         if (!Double.isNaN(this.flickYaw)) {
            mc.player.yHeadRot = (float)this.flickYaw;
         }
      }
      if (this.lastFlickTarget != null && (!this.lastFlickTarget.isAlive() || this.lastFlickTarget.isRemoved())) {
         this.lastFlickTarget = null;
      }
      this.updateArrow();
   }

  /** sendPosition fires PRE, sends this tick's movement packet, then POST: only POST means it is on the wire. */
   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPost()) {
         this.movementSent = true;
      }
   }

  // ---- Knockback model ----

   private Vec3 desiredDir(LivingEntity target, Vec3 away, double base, double extra) {
      if (this.mode.is("Custom")) {
         return yawDir(dirYaw(away.x, away.z) + this.angle.getValue());
      }
      Plan p = this.autoPlan(target, away, base, extra);
      return p == null ? null : p.dir;
   }

  /** Share of the push that follows the position (away from the attacker). */
   private static double basePush() {
      return LegacyCombat.isLegacyServer() ? 0.4 : 0.2;
   }

  /** Share that follows the yaw: 0.5 per Knockback level, +0.5 for a sprint hit. */
   private double extraPush(boolean sprint) {
      int level = InventoryUtil.enchantLevel(mc.player.getMainHandItem(), Enchantments.KNOCKBACK);
      boolean sprintHit = sprint && (LegacyCombat.isLegacyServer() || mc.player.getAttackStrengthScale(0.5F) > 0.9F);
      return 0.5 * (level + (sprintHit ? 1 : 0));
   }

  /** Horizontal unit vector from the attacker to the target (direction of the base push). */
   private static Vec3 awayDir(Entity target) {
      double dx = target.getX() - mc.player.getX();
      double dz = target.getZ() - mc.player.getZ();
      double len = Math.sqrt(dx * dx + dz * dz);
      if (len < 1.0E-4) {
         return yawDir(mc.player.getYRot());
      }
      return new Vec3(dx / len, 0.0, dz / len);
   }

  /** Direction the extra push takes for {@code yaw}: (-sin, cos), the attacker's look. */
   static Vec3 yawDir(double yaw) {
      double r = Math.toRadians(yaw);
      return new Vec3(-Math.sin(r), 0.0, Math.cos(r));
   }

   static float dirYaw(double x, double z) {
      return (float)Math.toDegrees(Math.atan2(-x, z));
   }

  /** Yaw f with base*away + extra*f parallel to dir: f = t*dir - c*away, |f| = 1, c = base / extra. */
   static float solveYaw(Vec3 away, Vec3 dir, double base, double extra) {
      double c = base / extra;
      double du = dir.x * away.x + dir.z * away.z;
      double disc = Math.max(0.0, c * c * du * du - c * c + 1.0);
      double t = c * du + Math.sqrt(disc);
      return dirYaw(t * dir.x - c * away.x, t * dir.z - c * away.z);
   }

  /** Horizontal push of a hit sent with {@code yaw}. */
   private static Vec3 push(Vec3 away, double base, double extra, float yaw) {
      Vec3 f = yawDir(yaw);
      return new Vec3(away.x * base + f.x * extra, 0.0, away.z * base + f.z * extra);
   }

  // ---- Auto: nearest, deepest drop ----

   private Plan autoPlan(LivingEntity target, Vec3 away, double base, double extra) {
      BlockPos pos = target.blockPosition();
      if (target != this.planTarget || !pos.equals(this.planPos) || mc.player.tickCount - this.planTick >= 5) {
         this.planTarget = target;
         this.planPos = pos;
         this.planTick = mc.player.tickCount;
         this.plan = this.scan(target, away, base, extra);
      }
      return this.plan;
   }

   private Plan scan(LivingEntity target, Vec3 away, double base, double extra) {
      double ox = target.getX();
      double oz = target.getZ();
      int feetY = Mth.floor(target.getY() + 1.0E-3);
      Map<Long, Integer> drops = new HashMap<>();
      Plan best = null;
      double bestScore = 0.0;
      for (int i = 0; i < DIRECTIONS; i++) {
         Vec3 d = yawDir(i * 360.0 / DIRECTIONS);
         for (double dist = SEARCH_STEP; dist <= SEARCH_RANGE + 1.0E-6; dist += SEARCH_STEP) {
            int bx = Mth.floor(ox + d.x * dist);
            int bz = Mth.floor(oz + d.z * dist);
            if (!passable(bx, feetY, bz) || !passable(bx, feetY + 1, bz)) {
               break; // a wall stops the knockback
            }
            long key = BlockPos.asLong(bx, 0, bz);
            int drop = drops.computeIfAbsent(key, k -> dropBelow(bx, feetY, bz));
            if (drop == SAFE) {
               break; // water breaks the fall; anything past it is not reachable dry
            }
            if (drop < MIN_DEPTH) {
               continue;
            }
            double depth = drop == VOID ? 1.0 : 0.3 + 0.6 * Math.min(drop - MIN_DEPTH, 20) / 20.0;
            double near = 1.0 / (1.0 + 0.6 * (dist - SEARCH_STEP));
  // how much of the push still points that way once the flick is solved for it
            Vec3 p = push(away, base, extra, solveYaw(away, d, base, extra));
            double along = (p.x * d.x + p.z * d.z) / (base + extra);
            double score = depth * near * (0.3 + 0.7 * Math.max(0.0, along));
            if (score > bestScore) {
               bestScore = score;
               best = new Plan(d, new Vec3(ox + d.x * dist, feetY, oz + d.z * dist));
            }
            break; // nearest edge in this direction
         }
      }
      return best;
   }

   private static boolean passable(int x, int y, int z) {
      BlockPos pos = new BlockPos(x, y, z);
      return mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
   }

  /** Blocks fallen before landing at this column; VOID for the void or lava, SAFE for water. */
   private static int dropBelow(int x, int feetY, int z) {
      int minY = mc.level.getMinY();
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (int y = feetY - 1, n = 0; n < MAX_SCAN; y--, n++) {
         if (y < minY) {
            return VOID;
         }
         pos.set(x, y, z);
         BlockState state = mc.level.getBlockState(pos);
         if (state.getFluidState().is(FluidTags.LAVA)) {
            return VOID;
         }
         if (state.getFluidState().is(FluidTags.WATER)) {
            return SAFE;
         }
         if (!state.getCollisionShape(mc.level, pos).isEmpty()) {
            return feetY - 1 - y;
         }
      }
      return MAX_SCAN;
   }

  // ---- Arrow ----

   private LivingEntity arrowTarget() {
      KillAura aura = this.getModule(KillAura.class);
      if (aura.isEnabled() && aura.target != null) {
         return aura.target;
      }
      AimAssist assist = this.getModule(AimAssist.class);
      if (assist.isEnabled() && assist.getTarget() != null) {
         return assist.getTarget();
      }
      if (mc.crosshairPickEntity instanceof LivingEntity living && living.isAlive() && mc.player.distanceTo(living) <= 6.0F) {
         return living;
      }
      LivingEntity last = this.lastFlickTarget;
      return last != null && mc.player.distanceTo(last) <= 6.0F ? last : null;
   }

   private void updateArrow() {
      LivingEntity target = this.arrowTarget();
      this.shownTarget = target;
      this.shownDir = null;
      this.shownSpot = null;
      this.shownFlick = false;
      if (target == null) {
         return;
      }
      Vec3 away = awayDir(target);
      double base = basePush();
      double extra = this.extraPush(mc.player.isSprinting());
      float[] current = RotationUtil.currentRotation;
      float yaw = current != null && current.length >= 2 ? current[0] : mc.player.getYRot();
      if (extra > 0.0) {
         Vec3 dir = this.desiredDir(target, away, base, extra);
         if (dir != null) {
            yaw = solveYaw(away, dir, base, extra);
            this.shownFlick = true;
         }
      }
      Vec3 p = push(away, base, extra, yaw);
      double len = Math.sqrt(p.x * p.x + p.z * p.z);
      this.shownDir = len < 1.0E-6 ? away : new Vec3(p.x / len, 0.0, p.z / len);
      if (this.shownFlick && this.mode.is("Auto") && this.planTarget == target && this.plan != null) {
         this.shownSpot = this.plan.spot;
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      long now = System.nanoTime();
      double dt = this.lastFrameNs == 0L ? 0.0 : Math.min(0.1, (now - this.lastFrameNs) / 1.0E9);
      this.lastFrameNs = now;
      LivingEntity target = this.shownTarget;
      Vec3 dir = this.shownDir;
      boolean show = target != null && dir != null && target.isAlive();
      this.arrowAlpha += ((show ? 1.0 : 0.0) - this.arrowAlpha) * Math.min(1.0, dt * 12.0);
      if (!show) {
         if (this.arrowAlpha < 0.02) {
            this.arrowYaw = Double.NaN;
         }
         return;
      }
      double wanted = dirYaw(dir.x, dir.z);
      this.arrowYaw = Double.isNaN(this.arrowYaw) ? wanted : this.arrowYaw + Mth.wrapDegrees(wanted - this.arrowYaw) * Math.min(1.0, dt * 14.0);
      float pt = event.partialTicks();
      double cx = Mth.lerp(pt, target.xOld, target.getX());
      double cy = Mth.lerp(pt, target.yOld, target.getY()) + 0.03;
      double cz = Mth.lerp(pt, target.zOld, target.getZ());
      Color theme = new Color(this.getModule(Interface.class).color(0));
      int alpha = (int)(255 * this.arrowAlpha);
  // flick arrows in the theme colour, plain pushes (no sprint hit / no target spot) in white
      Color c = this.shownFlick ? theme : Color.WHITE;
      double pulse = 0.5 + 0.5 * Math.sin(now / 1.0E9 * 5.0);

      boolean depth = Draw3D.isDepthTest();
      Draw3D.depthTest(false);
      Vec3 d = yawDir(this.arrowYaw);
      this.arrow(cx, cy, cz, d, 1.9, 1.0, rgba(c, (int)(alpha * 0.22))); // soft halo
      this.arrow(cx, cy + 0.005, cz, d, 1.0, 0.0, rgba(c, (int)(alpha * 0.9)));
      Vec3 spot = this.shownSpot;
      if (spot != null) {
         double r = 0.28 + 0.06 * pulse;
         Draw3D.disc(spot.x, spot.y + 0.02, spot.z, 0.0, r + 0.25, rgba(c, (int)(alpha * 0.25)), rgba(c, 0), 32);
         Draw3D.circle(spot.x, spot.y + 0.02, spot.z, r, 2.0F, rgba(c, (int)(alpha * 0.9)), 32);
      }
      Draw3D.depthTest(depth);
   }

  /** Flat arrow on the ground from just outside the target's feet; {@code scale}/{@code grow} widen and lengthen it for the halo. */
   private void arrow(double cx, double cy, double cz, Vec3 d, double scale, double grow, int color) {
      double px = -d.z;
      double pz = d.x;
      double start = 0.45 - 0.08 * grow;
      double length = 1.75 + 0.1 * grow;
      double head = 0.55 * scale;
      double shaft = 0.075 * scale;
      double wing = 0.3 * scale;
      double sx = cx + d.x * start, sz = cz + d.z * start;
      double ex = cx + d.x * (length - head), ez = cz + d.z * (length - head);
      double tx = cx + d.x * length, tz = cz + d.z * length;
      Draw3D.quad(new Vec3(sx + px * shaft, cy, sz + pz * shaft), new Vec3(ex + px * shaft, cy, ez + pz * shaft),
         new Vec3(ex - px * shaft, cy, ez - pz * shaft), new Vec3(sx - px * shaft, cy, sz - pz * shaft), color);
      Draw3D.quad(new Vec3(ex + px * wing, cy, ez + pz * wing), new Vec3(tx, cy, tz), new Vec3(tx, cy, tz),
         new Vec3(ex - px * wing, cy, ez - pz * wing), color);
   }

   private static int rgba(Color c, int a) {
      return Mth.clamp(a, 0, 255) << 24 | (c.getRGB() & 0xFFFFFF);
   }
}
