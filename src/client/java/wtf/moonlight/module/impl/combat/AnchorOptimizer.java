package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import java.util.Random;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.player.WorldUtil;

/**
 * Anchor Optimizer: after the player places a respawn anchor by hand, (optionally) put a shield block between it and
 * the player, charge it with glowstone, explode it, and switch back to the anchor slot.
 *
 * <p>Every click aims with the rotation component the way KillAura's default (EdLumen 3.3) rotation does: per-axis
 * clamp to {@code Rotation Speed}, a small random walk that is dropped when its ray misses, mouse-step quantization
 * with the remainder carried over, and movement fix. The rotation goes out with the tick's movement packet and the
 * clicks follow it ({@code MotionEvent} POST) once the ray of the rotation the server got hits the target.
 *
 * <p>With {@code Delay} 0 the sequence starts in the tick of the place: without a shield, charge and explode go out in
 * that same tick (one rotation, both clicks on the anchor); the shield needs a rotation of its own, so it goes one tick
 * earlier. After the explode click it switches back at once and keeps watching: if the anchor is still there a round
 * trip later it explodes it again (up to 3 clicks). Outside the Nether only: there a charged anchor sets the spawn.
 *
 * <p>Debug log: {@code -Dedmoonlight.anchorDebug=true} (logger EdAnchor).
 */
@ModuleInfo(
   name = "AnchorOptimizer",
   category = Categor.Combat
)
public class AnchorOptimizer extends Module {
   private static final Logger LOGGER = LogManager.getLogger("EdAnchor");
   private static final String[] SLOTS = {"Auto", "1", "2", "3", "4", "5", "6", "7", "8", "9"};
   private static AnchorOptimizer instance;

  /** hotbar slot switched to for charging; Auto = the first glowstone in the hotbar */
   private final ListValue glowstoneSlot = new ListValue("Glowstone Slot", SLOTS, "Auto", this);
   private final SliderValue charges = new SliderValue("Charges", 1.0F, 1.0F, 4.0F, 1.0F, this);
  /** place a block between the anchor and the player before exploding */
   private final BoolValue shield = new BoolValue("Shield", false, this);
   private final ListValue shieldBlock = new ListValue("Shield Block",
      new String[]{"Any", "Obsidian", "Crying Obsidian", "Glowstone", "End Stone", "Cobblestone"}, "Obsidian", this, this.shield::get);
   private final BoolValue explode = new BoolValue("Explode", true, this);
  /** hotbar slot switched to for exploding; Auto = a totem if there is one, else the anchor slot */
   private final ListValue explodeSlot = new ListValue("Explode Slot", SLOTS, "Auto", this, this.explode::get);
  /** KillAura (EdLumen) "Rotation Speed": degrees per tick on each axis */
   private final SliderValue rotationSpeed = new SliderValue("Rotation Speed", 180.0F, 1.0F, 180.0F, 1.0F, this);
   private final ListValue movementFix = new ListValue("Movement Fix", new String[]{"Silent", "Strict"}, "Silent", this);
   private final BoolValue switchBack = new BoolValue("Switch Back", true, this);
  /** ticks between steps; 0 = as fast as the rotations allow */
   private final SliderValue delay = new SliderValue("Delay", 0.0F, 0.0F, 5.0F, 1.0F, this);

   private enum Step { SHIELD, ANCHOR, CONFIRM }

  /** where a step clicks: target block, the face it must hit (null = any), the slot it clicks with */
   private record Target(BlockPos pos, Direction face, int slot) {
   }

  /** ticks a step keeps aiming (plus ping for the anchor) before it gives up */
   private static final int AIM_TIMEOUT = 20;
   private static final int MAX_EXPLODE_TRIES = 3;

   private final Random random = new Random();

   private int tick;
   private boolean acting;
   private boolean placingAnchor;
   private boolean clickedWasAnchor;

  // the running sequence
   private BlockPos anchor;
   private int anchorSlot;
   private Step step;
  /** the step is waiting for Delay before it starts aiming */
   private int nextAt;
   private Target target;
   private int aimDeadline;
   private int charged;
   private int explodeTries;
   private int confirmUntil;

  // KillAura (EdLumen) rotation state
   private float yawJitter;
   private float pitchJitter;
   private float yawRemainder;
   private float pitchRemainder;
  /** the slot the module selected last: Switch Back only undoes the module's own switch */
   private int switchedSlot = -1;
  /** the anchor face picked last tick, kept while it still hits: the block does not move, only the eye does */
   private BlockPos resolvedPos;
   private Direction resolvedFace;

   public AnchorOptimizer() {
      instance = this;
   }

   public static AnchorOptimizer active() {
      AnchorOptimizer module = instance;
      return module != null && module.isEnabled() ? module : null;
   }

   @Override
   public void onEnable() {
      this.stop(null);
   }

   @Override
   public void onDisable() {
      this.stop(null);
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.stop(null);
   }

  // ---- MultiPlayerGameMode.useItemOn hooks: the player's own anchor place ----

   public void beforeUseItemOn(InteractionHand hand, BlockHitResult hit) {
      this.placingAnchor = false;
  // a click that is not ours must not inherit the previous click's state
      this.clickedWasAnchor = false;
      if (this.acting || mc.player == null || mc.level == null || hand != InteractionHand.MAIN_HAND
         || !mc.player.getItemInHand(hand).is(Items.RESPAWN_ANCHOR)) {
         return;
      }
  // a click on a charged anchor with an anchor in hand explodes it instead of placing
      BlockState state = mc.level.getBlockState(hit.getBlockPos());
      boolean sneakBypass = mc.player.isSecondaryUseActive();
      this.clickedWasAnchor = state.is(Blocks.RESPAWN_ANCHOR);
      this.placingAnchor = sneakBypass || !state.is(Blocks.RESPAWN_ANCHOR) || state.getValue(RespawnAnchorBlock.CHARGE) == 0;
   }

   public void afterUseItemOn(BlockHitResult hit, InteractionResult result) {
      if (!this.placingAnchor) {
         return;
      }
      this.placingAnchor = false;
      if (!(result instanceof InteractionResult.Success) || mc.level == null || mc.player == null) {
         return;
      }
  // the client places the block right away: it is either the clicked block (replaceable) or the one next to it
      BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
      if (!mc.level.getBlockState(pos).is(Blocks.RESPAWN_ANCHOR)) {
         pos = hit.getBlockPos();
         if (this.clickedWasAnchor || !mc.level.getBlockState(pos).is(Blocks.RESPAWN_ANCHOR)) {
            return;
         }
      }
  // the anchor is in hand right now: the new sequence starts from this slot, and the previous sequence (if it was
  // still confirming) must not drag the hotbar back to its own anchor slot
      int slot = mc.player.getInventory().getSelectedSlot();
      this.clear();
      this.anchor = pos.immutable();
      this.anchorSlot = slot;
      this.log("placed " + this.anchor.toShortString() + " from slot " + (this.anchorSlot + 1));
  // the shield goes first: charge and explode then share one rotation (both click the anchor)
      this.next(this.shield.get() && this.explode.get() && mc.level.dimension() != Level.NETHER ? Step.SHIELD : Step.ANCHOR);
   }

  // ---- the sequence ----

  /** Moves to a step: it starts aiming after Delay ticks, right now with Delay 0. */
   private void next(Step step) {
      this.step = step;
      this.target = null;
      this.nextAt = this.tick + this.delay.getValue().intValue();
      if (this.tick >= this.nextAt) {
         this.begin();
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      this.tick++;
      if (this.step == Step.CONFIRM) {
         this.confirm();
      } else if (this.step != null && this.target == null && this.tick >= this.nextAt) {
         this.begin();
      }
      if (this.step != null && mc.gui.screen() != null) {
  // a screen would swallow the clicks the sequence aims for: give up at once instead of at the aim timeout
         this.stop("screen open");
      }
   }

  /** Picks the step's target and starts turning to it (UpdateEvent); the click switches to its slot. */
   private void begin() {
      if (!this.ready()) {
         return;
      }
      if (this.step == Step.SHIELD) {
         BlockPos spot = this.shieldSpot();
         int slot = spot == null ? -1 : this.findShieldBlock();
         Target support = slot < 0 ? null : this.supportFace(spot, slot);
         if (support == null) {
            this.log("shield skipped: " + (spot == null ? "no free spot" : slot < 0 ? "no " + this.shieldBlock.getValue() + " in hotbar" : "no face to place on"));
  // through next(), so the ANCHOR step keeps its Delay instead of running on this tick
            this.next(Step.ANCHOR);
            return;
         }
         this.aimAt(support, AIM_TIMEOUT);
         return;
      }
      int charge = this.predictedCharge();
      int slot;
      if (this.charged < this.wantedCharges() && charge < RespawnAnchorBlock.MAX_CHARGES) {
         slot = this.slotSetting(this.glowstoneSlot, this.findHotbar(Items.GLOWSTONE));
         if (slot < 0 || !mc.player.getInventory().getItem(slot).is(Items.GLOWSTONE)) {
            if (charge == 0 || !this.canExplode()) {
               this.stop("no glowstone in slot " + (slot < 0 ? "-" : String.valueOf(slot + 1)));
               return;
            }
            this.charged = this.wantedCharges();
            slot = this.explodeSlot(charge);
         }
      } else if (this.canExplode()) {
         slot = this.explodeSlot(charge);
      } else {
         this.finish("done (no explode)");
         return;
      }
      this.aimAt(new Target(this.anchor, null, slot), AIM_TIMEOUT + this.pingTicks());
   }

   private void aimAt(Target target, int timeout) {
      this.target = target;
      this.aimDeadline = this.tick + timeout;
  // no slot switch while aiming: the click switches right before it, or the hotbar flickers for the whole turn
      this.log("aim " + this.step + " " + target.pos().toShortString() + (target.face() == null ? "" : " " + target.face()));
   }

  /** Player, level and the anchor are still there and no screen is open; stops the sequence otherwise. */
   private boolean ready() {
      if (mc.player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) {
         this.stop("no player / screen open");
         return false;
      }
      if (!mc.level.getBlockState(this.anchor).is(Blocks.RESPAWN_ANCHOR)) {
         if (this.explodeTries > 0) {
            this.finish("explode confirmed after " + this.explodeTries + " click(s)");
         } else {
            this.stop("anchor gone");
         }
         return false;
      }
      return true;
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.target != null && mc.player != null && mc.level != null) {
         this.rotate(this.target);
      }
   }

  /** After the movement packet that carried the rotation: click once its ray hits the target. */
   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPost() || this.target == null || !this.ready()) {
         return;
      }
      Target target = this.target;
      float[] sent = RotationUtil.serverRotation;
  // a click while sneaking (glowstone would be placed as a block) or eating would not reach the anchor
      boolean blocked = mc.player.isSecondaryUseActive() || mc.player.isUsingItem();
      BlockHitResult hit = blocked || sent == null || sent.length < 2 ? null
         : this.ray(mc.player.getEyePosition(), sent, target.pos(), target.face());
      if (hit == null) {
         if (this.tick >= this.aimDeadline) {
            if (this.step == Step.SHIELD) {
               this.log("shield skipped: could not aim");
               this.next(Step.ANCHOR);
            } else {
               this.stop("could not aim at the anchor");
            }
         }
         return;
      }
      this.target = null;
      if (this.step == Step.SHIELD) {
         this.select(target.slot());
         boolean ok = this.click(hit);
         this.log("shield " + (ok ? "placed" : "failed") + " from slot " + (target.slot() + 1));
         this.next(Step.ANCHOR);
         return;
      }
      this.anchorClicks(hit);
   }

  /** Charge clicks, then the explode click, all with the rotation just sent. */
   private void anchorClicks(BlockHitResult hit) {
      int charge = this.predictedCharge();
      boolean clickedCharge = false;
      while (this.charged < this.wantedCharges() && charge < RespawnAnchorBlock.MAX_CHARGES) {
         int slot = this.slotSetting(this.glowstoneSlot, this.findHotbar(Items.GLOWSTONE));
         if (slot < 0 || !mc.player.getInventory().getItem(slot).is(Items.GLOWSTONE)) {
            break;
         }
         this.select(slot);
         if (!this.click(hit)) {
            break;
         }
         this.charged++;
         charge++;
         clickedCharge = true;
         this.log("charge " + this.charged + "/" + this.wantedCharges());
         if (this.delay.getValue() > 0.0F) {
  // one click per Delay
            this.next(Step.ANCHOR);
            return;
         }
      }
      if (charge == 0) {
         this.stop("anchor not charged");
         return;
      }
      if (!this.canExplode()) {
         this.finish("done (no explode)");
         return;
      }
      if (clickedCharge && this.delay.getValue() > 0.0F) {
         this.next(Step.ANCHOR);
         return;
      }
      int slot = this.explodeSlot(charge);
      this.select(slot);
      boolean ok = this.click(hit);
      this.explodeTries++;
      this.log("explode click " + this.explodeTries + " from slot " + (slot + 1) + " -> " + ok);
      if (this.switchBack.get()) {
         this.select(this.anchorSlot);
      }
  // the anchor disappears with the server's block update: keep watching, explode again if it stays
      this.step = Step.CONFIRM;
      this.confirmUntil = this.tick + this.pingTicks() + 10;
   }

   private void confirm() {
      if (mc.level == null || !mc.level.getBlockState(this.anchor).is(Blocks.RESPAWN_ANCHOR)) {
         this.finish("explode confirmed after " + this.explodeTries + " click(s)");
         return;
      }
      if (this.tick < this.confirmUntil) {
         return;
      }
      if (this.explodeTries >= MAX_EXPLODE_TRIES) {
         this.stop("anchor still there after " + this.explodeTries + " explode clicks");
         return;
      }
      this.log("anchor still there, explode again");
      this.charged = this.wantedCharges();
      this.next(Step.ANCHOR);
   }

   private void finish(String reason) {
  // stop() restores the anchor slot on a Switch Back sequence
      this.stop(reason);
   }

   private boolean canExplode() {
      return this.explode.get() && mc.level.dimension() != Level.NETHER;
   }

   private int wantedCharges() {
      return this.charges.getValue().intValue();
   }

  /** The anchor's charge: the block state lags a round trip behind our glowstone clicks. */
   private int predictedCharge() {
      BlockState state = mc.level.getBlockState(this.anchor);
      int charge = state.is(Blocks.RESPAWN_ANCHOR) ? state.getValue(RespawnAnchorBlock.CHARGE) : 0;
      return Math.min(Math.max(charge, this.charged), RespawnAnchorBlock.MAX_CHARGES);
   }

  /**
  * The Explode Slot setting (Auto = a totem, else the anchor slot). A slot whose glowstone would charge the anchor
  * again instead of exploding it falls back to the first hotbar slot that holds no glowstone.
  */
   private int explodeSlot(int charge) {
      int totem = this.findHotbar(Items.TOTEM_OF_UNDYING);
      int slot = this.slotSetting(this.explodeSlot, totem >= 0 ? totem : this.anchorSlot);
      if (!mc.player.getInventory().getItem(slot).is(Items.GLOWSTONE) || charge >= RespawnAnchorBlock.MAX_CHARGES) {
         return slot;
      }
      if (!mc.player.getInventory().getItem(this.anchorSlot).is(Items.GLOWSTONE)) {
         return this.anchorSlot;
      }
      for (int i = 0; i < 9; i++) {
         if (!mc.player.getInventory().getItem(i).is(Items.GLOWSTONE)) {
            return i;
         }
      }
      return slot;
   }

  // ---- shield ----

  /** The block next to the anchor on the player's side, if it is free and the player is not standing in it. */
   private BlockPos shieldSpot() {
      Vec3 eye = mc.player.getEyePosition();
      double dx = eye.x - (this.anchor.getX() + 0.5);
      double dz = eye.z - (this.anchor.getZ() + 0.5);
      if (Math.abs(dx) < 0.5 && Math.abs(dz) < 0.5) {
         return null;
      }
      Direction side = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
      BlockPos spot = this.anchor.relative(side);
      if (!mc.level.getBlockState(spot).canBeReplaced() || mc.player.getBoundingBox().intersects(new AABB(spot))) {
         return null;
      }
      return spot;
   }

   private int findShieldBlock() {
      int selected = mc.player.getInventory().getSelectedSlot();
      if (this.isShieldBlock(mc.player.getInventory().getItem(selected))) {
         return selected;
      }
      for (int i = 0; i < 9; i++) {
         if (this.isShieldBlock(mc.player.getInventory().getItem(i))) {
            return i;
         }
      }
      return -1;
   }

   private boolean isShieldBlock(ItemStack stack) {
      if (!(stack.getItem() instanceof BlockItem blockItem)) {
         return false;
      }
      return switch (this.shieldBlock.getValue()) {
         case "Obsidian" -> stack.is(Items.OBSIDIAN);
         case "Crying Obsidian" -> stack.is(Items.CRYING_OBSIDIAN);
         case "Glowstone" -> stack.is(Items.GLOWSTONE);
         case "End Stone" -> stack.is(Items.END_STONE);
         case "Cobblestone" -> stack.is(Items.COBBLESTONE);
  // any full solid block that stays where it is put
         default -> blockItem.getBlock() != Blocks.RESPAWN_ANCHOR && !(blockItem.getBlock() instanceof FallingBlock)
            && blockItem.getBlock().defaultBlockState().isCollisionShapeFullBlock(mc.level, BlockPos.ZERO);
      };
   }

  /** A face of a solid neighbour of the spot to place against (never the anchor: clicking it would explode it). */
   private Target supportFace(BlockPos spot, int slot) {
      Target best = null;
      double bestTurn = Double.MAX_VALUE;
      for (Direction toSupport : Direction.values()) {
         BlockPos support = spot.relative(toSupport);
         BlockState state = mc.level.getBlockState(support);
         if (support.equals(this.anchor) || state.canBeReplaced() || state.hasBlockEntity()) {
            continue;
         }
         Direction face = toSupport.getOpposite();
         float[] rot = this.aimRotation(support, face);
         if (rot != null && this.turn(rot) < bestTurn) {
            bestTurn = this.turn(rot);
            best = new Target(support, face, slot);
         }
      }
      return best;
   }

  // ---- rotation: KillAura's default (EdLumen 3.3) rotation, aimed at a block face ----

   private void rotate(Target target) {
      float[] baseline = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      float[] raw = this.aimRotation(target.pos(), target.face());
      if (raw == null) {
  // out of sight from here: keep turning towards the block, the next tick may see it
         raw = RotationUtil.getRotations(Vec3.atCenterOf(target.pos()));
      }
      raw[0] = baseline[0] + Mth.wrapDegrees(raw[0] - baseline[0]);
      raw[1] = Mth.clamp(raw[1], -90.0F, 90.0F);
  // random walk (yaw ±0.5, pitch ±1 per tick), dropped as soon as its ray misses
      this.yawJitter += this.random.nextFloat() - 0.5F;
      this.pitchJitter += (this.random.nextFloat() - 0.5F) * 2.0F;
      float[] desired = {raw[0] + this.yawJitter, Mth.clamp(raw[1] + this.pitchJitter, -90.0F, 90.0F)};
      if (!this.aimHits(desired, target)) {
         this.yawJitter = this.pitchJitter = 0.0F;
         desired = raw;
      }
      float speed = this.rotationSpeed.getValue();
      float yawStep = Mth.clamp(Mth.wrapDegrees(desired[0] - baseline[0]), -speed, speed);
      float pitchStep = Mth.clamp(desired[1] - baseline[1], -speed, speed);
      float[] limited = {baseline[0] + yawStep, Mth.clamp(baseline[1] + pitchStep, -90.0F, 90.0F)};
      RotationUtil.setRotation(this.quantize(baseline, limited, target), this.correction(), 2, false);
   }

  /** Mouse-step quantization with the remainder carried over; keeps a ray that hit the target on it. */
   private float[] quantize(float[] baseline, float[] desired, Target target) {
      float[] input = {desired[0] + this.yawRemainder, Mth.clamp(desired[1] + this.pitchRemainder, -90.0F, 90.0F)};
      float[] quantized = RotationUtil.applyGCDFix(baseline, input);
      this.yawRemainder = input[0] - quantized[0];
      this.pitchRemainder = input[1] - quantized[1];
      if (!this.aimHits(desired, target) || this.aimHits(quantized, target)) {
         return quantized;
      }
  // rounding to the nearest mouse step can slip off the edge of the face: try the adjacent legal steps
      float step = (float) RotationUtil.sensitivityStep();
      int yawCounts = Math.round((quantized[0] - baseline[0]) / step);
      int pitchCounts = Math.round((quantized[1] - baseline[1]) / step);
      float[] best = null;
      double score = Double.POSITIVE_INFINITY;
      for (int yaw = -1; yaw <= 1; yaw++) {
         for (int pitch = -1; pitch <= 1; pitch++) {
            float[] candidate = {RotationUtil.applySensitivityCounts(baseline[0], yawCounts + yaw),
               Mth.clamp(RotationUtil.applySensitivityCounts(baseline[1], pitchCounts + pitch), -90.0F, 90.0F)};
            if (this.aimHits(candidate, target)) {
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
      return quantized;
   }

   private MovementCorrection correction() {
      return this.movementFix.is("Strict") ? MovementCorrection.STRICT : MovementCorrection.SILENT;
   }

  /** The rotation hits the target from the eye now and from where it will be when the rotation is sent. */
   private boolean aimHits(float[] rot, Target target) {
      Vec3 eye = mc.player.getEyePosition();
      return this.ray(eye, rot, target.pos(), target.face()) != null
         && this.ray(eye.add(mc.player.getDeltaMovement()), rot, target.pos(), target.face()) != null;
   }

  /**
  * A rotation onto pos (face, or the face needing the smallest turn when null) that hits it from both eye positions:
  * the face centre when it works (most margin), else the sample needing the smallest turn.
  */
   private float[] aimRotation(BlockPos pos, Direction face) {
      if (face == null) {
  // the anchor does not move: keep the face picked last tick while it still hits (six faces, nine samples each)
         if (pos.equals(this.resolvedPos) && this.resolvedFace != null) {
            float[] cached = this.aimRotation(pos, this.resolvedFace);
            if (cached != null) {
               return cached;
            }
            this.resolvedFace = null;
         }
         float[] best = null;
         Direction bestFace = null;
         for (Direction each : Direction.values()) {
            float[] rot = this.aimRotation(pos, each);
            if (rot != null && (best == null || this.turn(rot) < this.turn(best))) {
               best = rot;
               bestFace = each;
            }
         }
         this.resolvedPos = pos;
         this.resolvedFace = bestFace;
         return best;
      }
      Vec3 eye = mc.player.getEyePosition();
      Vec3 next = eye.add(mc.player.getDeltaMovement());
      Vec3 center = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
      Vec3 toEye = next.subtract(center);
      if (toEye.x * face.getStepX() + toEye.y * face.getStepY() + toEye.z * face.getStepZ() <= 0.0) {
         return null;
      }
      Target target = new Target(pos, face, -1);
      float[] best = null;
      double[][] samples = {{0.0, 0.0}, {-0.25, 0.0}, {0.25, 0.0}, {0.0, -0.25}, {0.0, 0.25},
         {-0.3, -0.3}, {-0.3, 0.3}, {0.3, -0.3}, {0.3, 0.3}};
      for (double[] uv : samples) {
         Vec3 point = switch (face.getAxis()) {
            case X -> center.add(0.0, uv[0], uv[1]);
            case Y -> center.add(uv[0], 0.0, uv[1]);
            case Z -> center.add(uv[0], uv[1], 0.0);
         };
         float[] rot = RotationUtil.getRotations(point.x, point.y, point.z, next.x, next.y, next.z);
         if (this.aimHits(rot, target)) {
            if (uv[0] == 0.0 && uv[1] == 0.0) {
               return rot;
            }
            if (best == null || this.turn(rot) < this.turn(best)) {
               best = rot;
            }
         }
      }
      return best;
   }

  /** The turn from the rotation the server has now. */
   private double turn(float[] rot) {
      float[] from = RotationUtil.serverRotation;
      if (from == null || from.length < 2) {
         from = new float[]{mc.player.getYRot(), mc.player.getXRot()};
      }
      return RotationUtil.getRotationDifference(rot, from);
   }

   private BlockHitResult ray(Vec3 from, float[] rot, BlockPos pos, Direction face) {
      Vec3 look = mc.player.getLookCustom(rot[0], rot[1]);
      HitResult ray = WorldUtil.rayTraceBlocks(mc.level, from, from.add(look.scale(mc.player.blockInteractionRange())), false, false, true);
      if (ray instanceof BlockHitResult blockHit && ray.getType() == HitResult.Type.BLOCK && blockHit.getBlockPos().equals(pos)
         && (face == null || blockHit.getDirection() == face)) {
         return blockHit;
      }
      return null;
   }

  // ---- helpers ----

   private boolean click(BlockHitResult hit) {
      this.acting = true;
      try {
         InteractionResult result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
         if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.CLIENT) {
            mc.player.swing(InteractionHand.MAIN_HAND);
         } else if (!(result instanceof InteractionResult.Success)) {
  // the client does not predict the charge, so an explode click on a "still empty" anchor is a PASS here;
  // the packet went out anyway and the server explodes it
            mc.player.swing(InteractionHand.MAIN_HAND);
         }
  // the packet always goes out; only a consuming result means the click was accepted locally
         return result.consumesAction();
      } finally {
         this.acting = false;
      }
   }

   private int slotSetting(ListValue value, int auto) {
      return value.is("Auto") ? auto : Integer.parseInt(value.getValue()) - 1;
   }

   private int findHotbar(Item item) {
      int selected = mc.player.getInventory().getSelectedSlot();
      if (mc.player.getInventory().getItem(selected).is(item)) {
         return selected;
      }
      for (int i = 0; i < 9; i++) {
         if (mc.player.getInventory().getItem(i).is(item)) {
            return i;
         }
      }
      return -1;
   }

   private void select(int slot) {
      if (slot >= 0 && slot <= 8 && mc.player != null && mc.player.getInventory().getSelectedSlot() != slot) {
         mc.player.getInventory().setSelectedSlot(slot);
         this.switchedSlot = slot;
      }
   }

  /**
  * Switch Back: put the anchor slot back when the module is what moved the hotbar. Nothing happens if the player
  * switched by hand during the sequence (the selected slot is no longer the one the module picked).
  */
   private void restoreSlot() {
      if (this.switchBack.get() && this.anchorSlot >= 0 && mc.player != null
         && (this.switchedSlot < 0 || mc.player.getInventory().getSelectedSlot() == this.switchedSlot)) {
         this.select(this.anchorSlot);
      }
      this.switchedSlot = -1;
   }

  /** Round trip in ticks (from the tab list latency), at least 1. */
   private int pingTicks() {
      int ping = 100;
      if (mc.getConnection() != null && mc.player != null) {
         PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
         if (info != null && info.getLatency() > 0) {
            ping = info.getLatency();
         }
      }
      return Math.clamp((ping + 49) / 50, 1, 20);
   }

  /** Drops the running sequence without touching the hotbar (a new sequence starts in the slot the player used). */
   private void clear() {
      this.step = null;
      this.target = null;
      this.anchor = null;
      this.anchorSlot = -1;
      this.charged = 0;
      this.explodeTries = 0;
      this.switchedSlot = -1;
      this.resolvedPos = null;
      this.resolvedFace = null;
      this.yawJitter = this.pitchJitter = 0.0F;
      this.yawRemainder = this.pitchRemainder = 0.0F;
   }

   private void stop(String reason) {
      if (reason != null) {
         this.log("stop: " + reason);
      }
  // every way out restores the slot: a fail path used to leave the player holding the shield block or glowstone
      if (this.step != null) {
         this.restoreSlot();
      }
      this.clear();
   }

   private void log(String message) {
      if (Boolean.getBoolean("edmoonlight.anchorDebug")) {
         LOGGER.info("[Anchor] t={} {}", this.tick, message);
      }
   }
}
