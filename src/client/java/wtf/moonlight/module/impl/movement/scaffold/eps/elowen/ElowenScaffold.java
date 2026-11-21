package wtf.moonlight.module.impl.movement.scaffold.eps.elowen;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.NetherFungusBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place.KeepYMode;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place.NormalMode;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place.PlaceModeHandler;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place.SnapMode;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place.TellyBridgeMode;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation.AcaRotation;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation.CurveRotation;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation.HeypixelRotation;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation.LinearRotation;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation.NoneRotation;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation.RotationHandler;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.RotationUtil;

/**
 * eps-plus Elowen Scaffold engine ({@code modules/impl/movement/scaffold/elowen/ElowenScaffold}) plus its glue in eps
 * {@code Scaffold.java} (sgElowen settings, event forwarding, SkipTick, shared place throttle).
 *
 * <p>Framework mapping (eps -> NextGen):</p>
 * <ul>
 *   <li>{@code PlayerTickEvent.Pre} -> {@link PlayerTickEvent} PRE (both fire in {@code LocalPlayer.tick} before
 *       {@code super.tick()}, cancel = skip the player tick).</li>
 *   <li>{@code SkipTickUtility} + LOWEST-priority cancel -> {@link #skipTicks} + {@link #onSkipTick} at a late priority.</li>
 *   <li>{@code KeyboardInputEvent} -> {@link MoveInputEvent} (per-tick jump/sneak intent, cleared after use).</li>
 *   <li>{@code StartUseItemEvent} (inside {@code startUseItem}, after {@code rightClickDelay = 4}, only when not destroying
 *       and hands not busy) -> {@link RightClickEvent} (HEAD of {@code startUseItem}); the guards and
 *       {@code rightClickDelay = 4} are repeated here so the hold-right-click cadence stays the same.</li>
 *   <li>{@code RotationManager.setRotationsDirect(rot, Medium)} -> {@code RotationUtil.setRotation(rot, SILENT, 1, false)}
 *       (no smoothing, no GCD, movement fix on, like eps' default-on MovementFix).</li>
 *   <li>{@code RotationManager.getRotation()} -> {@link #managedRotation()} (managed rotation, or the camera once the
 *       managed rotation came within 1 degree of it at send time, which is when eps releases it).</li>
 * </ul>
 */
public class ElowenScaffold extends Mode<Scaffold> {
   // ===== settings (eps sgElowen; names/defaults/visibility as in eps Scaffold.java) =====
   public final ListValue placeModeSetting = this.list("Elowen Mode", new String[]{"Normal", "Snap", "TellyBridge", "KeepY"}, "Normal");
   public final ListValue rotationModeSetting = this.list("Elowen Rotation Mode", new String[]{"Linear", "ACA", "None", "Curve", "Heypixel"}, "Linear");
   /** 和其他引擎共用 Scaffold 的 Eagle（只在 Normal / Snap 放置模式下生效，同 eps）。 */
   public final BoolValue elowenEagle = this.getParent().eagle;
   public final BoolValue elowenSneak = this.bool("Elowen Sneak", true);
   public final BoolValue elowenJumpSprint = this.bool("Elowen Jump Sprint", false, () -> !this.placeModeSetting.is("Normal"));
   public final SliderValue elowenRotationSpeed = this.number("Elowen Rotation Speed", 50, 30, 180, 1, () -> !this.rotationSpeedVisible());
   public final SliderValue elowenBackRotationSpeed = this.number("Elowen Back Rotation Speed", 180, 30, 180, 1, () -> !this.backSpeedVisible());
   public final SliderValue elowenPlaceDelay = this.number("Elowen Place Delay", 0, 0, 2, 1);
   public final BoolValue elowenSwing = this.bool("Elowen Swing", false);
   public final BoolValue elowenPacketOrderN = this.bool("Elowen Packet Order N", false);
   public final BoolValue elowenSidewayRotation = this.bool("Elowen Sideway Rotation", false, () -> !this.backSpeedVisible());
   /** eps Scaffold shared place throttle (used by the Elowen engine): cooldown = Place Delay + [0, Place Delay Random]. */
   public final SliderValue placeDelay = this.getParent().placeDelay;
   public final SliderValue placeDelayRandom = this.getParent().placeDelayRandom;

   public ElowenScaffold(String name, Scaffold parent) {
      super(name, parent);
   }

   private boolean backSpeedVisible() {
      return this.placeModeSetting.is("Normal") || this.placeModeSetting.is("TellyBridge") || this.placeModeSetting.is("KeepY");
   }

   private boolean rotationSpeedVisible() {
      return !this.rotationModeSetting.is("Heypixel")
         && (this.placeModeSetting.is("Normal") || this.placeModeSetting.is("TellyBridge") || this.placeModeSetting.is("KeepY")
         || this.rotationModeSetting.is("Curve"));
   }

   // ===== shared place throttle (eps Scaffold isPlaceOnCooldown / tickPlaceCooldown / markPlaceCooldown) =====
   private final Random placeRandom = new Random();
   private int placeDelayCounter;

   private int nextPlaceDelayTicks() {
      int delay = this.placeDelay.getValue().intValue();
      int random = this.placeDelayRandom.getValue().intValue();
      return delay + (random > 0 ? this.placeRandom.nextInt(random + 1) : 0);
   }

   public boolean isPlaceOnCooldown() {
      return this.placeDelayCounter > 0;
   }

   public void tickPlaceCooldown() {
      if (this.placeDelayCounter > 0) {
         this.placeDelayCounter--;
      }
   }

   public void markPlaceCooldown(int minTicks) {
      this.placeDelayCounter = Math.max(minTicks, this.nextPlaceDelayTicks());
   }

   // ===== SkipTick (eps SkipTickUtility, global counter consumed once per player tick) =====
   private static int skipTicks;

   private static void addSkipTicks(int ticks) {
      if (ticks > 0) {
         skipTicks += ticks;
      }
   }

   private static boolean consumeSkipTick() {
      if (skipTicks > 0) {
         skipTicks--;
         return true;
      }
      return false;
   }

   // ===== state (elowen o/Y/Z/Scaffold.java:115-142) =====
   /** Current script rotation (elowen {@code j}). */
   public Rot2f currentRotation = new Rot2f(0.0F, 0.0F);
   private BlockPos targetBlock;
   private BlockPos renderBlock;
   private long tickCounter;
   private long lastPlacedTick = -1L;
   private long lastRotationPacketTick = -1L;
   private int sneakCounter;
   private int airTicksSinceGround;
   private int stuckCounter;
   private int skipAttempts;
   private int motionCooldown;
   private int postPlaceGate;
   private int nudgeDirection = 1;
   private boolean pendingSkipPlace;
   private boolean canPlaceFlag = true;
   private boolean jumpKeyPhysicallyDown;
   private int hotbarBlockCount;
   private int savedSlot = -1;
   /** {@code SKIP_TICKS != 0} inside this tick's module logic; reset at the start of {@link #onPreTick()}. */
   private boolean skipTickArmed;
   /** Per-tick input intents, applied by {@link #onMoveInput} and cleared. */
   private boolean sneakIntent;
   private boolean jumpIntent;
   /** eps RotationManager released its managed rotation (came within 1 degree of the camera at send time). */
   private boolean managedReleased;

   private final NormalMode normalMode = new NormalMode();
   private final SnapMode snapMode = new SnapMode();
   private final TellyBridgeMode tellyBridgeMode = new TellyBridgeMode();
   private final KeepYMode keepYMode = new KeepYMode();
   private PlaceModeHandler placeModeHandler = this.normalMode;
   private RotationHandler rotationHandler = new LinearRotation();

   // ===== accessors used by place / rotation modes =====

   public void requestSneak(boolean value) {
      this.sneakIntent = value;
   }

   public void requestJump(boolean value) {
      this.jumpIntent = value;
   }

   public boolean sneakRequested() {
      return this.sneakIntent;
   }

   public Minecraft minecraft() {
      return mc;
   }

   public boolean eagle() {
      return this.elowenEagle.get() && (this.placeModeSetting.is("Normal") || this.placeModeSetting.is("Snap"));
   }

   public boolean jumpSprint() {
      return this.elowenJumpSprint.get();
   }

   public float rotationSpeed() {
      return this.elowenRotationSpeed.getValue().intValue();
   }

   public float backRotationSpeed() {
      return this.elowenBackRotationSpeed.getValue().intValue();
   }

   public float cameraYaw() {
      return mc.player != null ? mc.player.getYRot() : this.serverYaw();
   }

   public float cameraPitch() {
      return mc.player != null ? mc.player.getXRot() : this.serverPitch();
   }

   public RotationHandler rotationHandler() {
      return this.rotationHandler;
   }

   public BlockPos getRenderBlock() {
      return this.renderBlock;
   }

   public int airTicksSinceGround() {
      return this.airTicksSinceGround;
   }

   /** eps {@code RotationManager.getRotation()}: managed rotation while active, else the camera. */
   private float[] managedRotation() {
      float[] rotation = RotationUtil.currentRotation;
      if (rotation != null && rotation.length >= 2 && !this.managedReleased) {
         return rotation;
      }
      if (mc.player == null) {
         return rotation != null && rotation.length >= 2 ? rotation : new float[]{0.0F, 0.0F};
      }
      return new float[]{mc.player.getYRot(), mc.player.getXRot()};
   }

   public float serverYaw() {
      return Mth.wrapDegrees(this.managedRotation()[0]);
   }

   public float serverPitch() {
      return Mth.clamp(this.managedRotation()[1], -90.0F, 90.0F);
   }

   /** {@code from + clamp(wrapDegrees(to - from), -maxStep, maxStep)}; result not wrapped. */
   public static float stepTo(float from, float to, float maxStep) {
      return from + Mth.clamp(Mth.wrapDegrees(to - from), -maxStep, maxStep);
   }

   /** Offset from the base rotation quantized to the mouse grid ({@code f - f % q}, toward zero). */
   public static Rot2f getQuantizedRotation(float yaw, float pitch, float baseYaw, float basePitch) {
      float quantum = (float)mouseQuantum();
      float yawDelta = yaw - baseYaw;
      float pitchDelta = pitch - basePitch;
      float quantizedYaw = yawDelta - yawDelta % quantum;
      float quantizedPitch = pitchDelta - pitchDelta % quantum;
      return new Rot2f(baseYaw + quantizedYaw, basePitch + quantizedPitch);
   }

   /** eps {@code RotationUtils.mouseQuantum()}. */
   private static double mouseQuantum() {
      float mouseSensitivity = (float)(mc.options.sensitivity().get() * 0.6F + 0.2F);
      return mouseSensitivity * mouseSensitivity * mouseSensitivity * 8.0F * 0.15D;
   }

   private static float random(float min, float max) {
      return min >= max ? min : ThreadLocalRandom.current().nextFloat(min, Math.nextUp(max));
   }

   private static boolean physicalKeyDown(KeyMapping mapping) {
      if (mapping.key.getType() == InputConstants.Type.MOUSE) {
         return GLFW.glfwGetMouseButton(mc.getWindow().handle(), mapping.key.getValue()) == GLFW.GLFW_PRESS;
      }
      int code = mapping.key.getValue();
      return code >= 0 && InputConstants.isKeyDown(mc.getWindow(), code);
   }

   public boolean jumpKeyPhysicallyDown() {
      return physicalKeyDown(mc.options.keyJump);
   }

   public boolean isMoving() {
      if (mc.player == null) {
         return false;
      }
      var move = mc.player.input.getMoveVector();
      return move.y != 0.0F || move.x != 0.0F;
   }

   public boolean noCollisionBelow(float shrink) {
      return !mc.level.getBlockCollisions(mc.player,
         mc.player.getBoundingBox().move(0.0, -0.5, 0.0).inflate(-shrink, 0.0, -shrink)).iterator().hasNext();
   }

   public boolean isJumpingWithoutMoving() {
      if (this.jumpKeyPhysicallyDown()) {
         return !this.isMoving();
      }
      return false;
   }

   // ===== lifecycle =====

   /** elowen onEnable (o/Y/Z/Scaffold.java:948-975); eps Scaffold onEnable also resets SkipTick. */
   @Override
   public void onEnable() {
      skipTicks = 0;
      this.placeDelayCounter = 0;
      this.managedReleased = false;
      this.sneakIntent = false;
      this.jumpIntent = false;
      if (mc.player == null) {
         return;
      }
      this.savedSlot = mc.player.getInventory().getSelectedSlot();
      this.currentRotation.set(this.serverYaw(), this.serverPitch());
      this.targetBlock = null;
      this.renderBlock = null;
      this.motionCooldown = 0;
      this.stuckCounter = 0;
      this.skipAttempts = 0;
      this.canPlaceFlag = true;
      this.jumpKeyPhysicallyDown = false;
      this.sneakCounter = 0;
      this.lastPlacedTick = -1L;
      this.lastRotationPacketTick = -1L;
      this.tickCounter = 0L;
      this.postPlaceGate = 0;
      this.airTicksSinceGround = 0;
      this.pendingSkipPlace = false;
      this.skipTickArmed = false;
      this.autoSelectBlock();
      this.selectPlaceMode();
      this.selectRotationMode();
      this.placeModeHandler.onEnable();
      this.commitRotation();
   }

   /** World change: drop targets and timers (eps resetState on LevelUpdateEvent). */
   public void resetState() {
      this.targetBlock = null;
      this.renderBlock = null;
      this.pendingSkipPlace = false;
      this.skipTickArmed = false;
      this.sneakIntent = false;
      this.jumpIntent = false;
      this.stuckCounter = 0;
      this.skipAttempts = 0;
      this.postPlaceGate = 0;
      this.airTicksSinceGround = 0;
      this.motionCooldown = 0;
      this.lastPlacedTick = -1L;
      this.lastRotationPacketTick = -1L;
      this.tickCounter = 0L;
      this.sneakCounter = 0;
      this.canPlaceFlag = true;
   }

   /** elowen onDisable (o/Y/Z/Scaffold.java:977-990). The managed rotation is released by no longer committing it. */
   @Override
   public void onDisable() {
      if (mc.player != null) {
         if (this.savedSlot >= 0) {
            mc.player.getInventory().setSelectedSlot(this.savedSlot);
         }
         mc.options.keyJump.setDown(physicalKeyDown(mc.options.keyJump));
         mc.options.keyShift.setDown(physicalKeyDown(mc.options.keyShift));
         mc.options.keySprint.setDown(physicalKeyDown(mc.options.keySprint));
         mc.options.keyUse.setDown(mc.mouseHandler.isRightPressed());
      }
      skipTicks = 0;
      this.placeModeHandler.onDisable();
      this.sneakIntent = false;
      this.jumpIntent = false;
   }

   // ===== events =====

   /** eps Scaffold.onPlayerTick -> elowenScaffold.onPreTick(). */
   @EventTarget
   public void onPlayerTick(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE) {
         this.onPreTick();
      }
   }

   /** eps onUitemsSkipTick (LOWEST): module logic first, then cancel this player tick. */
   @EventTarget
   @EventPriority(1000)
   public void onSkipTick(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE && consumeSkipTick()) {
         event.setCancelled(true);
      }
   }

   /** eps onElowenKeyboardInput: write this tick's intents into the transient input and clear them. */
   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.sneakIntent) {
         event.setSneaking(true);
      }
      if (this.jumpIntent) {
         event.setJumping(true);
      }
      this.sneakIntent = false;
      this.jumpIntent = false;
   }

   /** eps onElowenUseItem: take over right click only with a placeable block in hand. */
   @EventTarget
   @EventPriority(5)
   public void onRightClick(RightClickEvent event) {
      if (event.isCancelled() || mc.player == null || mc.gameMode == null) {
         return;
      }
      // eps' StartUseItemEvent fires inside startUseItem after these vanilla guards and after rightClickDelay = 4
      if (mc.gameMode.isDestroying()) {
         return;
      }
      if (mc.player.isHandsBusy()) {
         return;
      }
      if (!this.isValidStack(mc.player.getMainHandItem()) && !this.isValidStack(mc.player.getOffhandItem())) {
         return;
      }
      mc.rightClickDelay = 4;
      event.setCancelled(true);
      this.selectPlaceMode();
      this.placeModeHandler.onUseItem(this, this.targetBlock, event);
   }

   /** elowen onPacket -> module.E(z2): own velocity packet with horizontal speed^2 >= 1.5 gives a 60 tick cooldown. */
   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING) {
         return;
      }
      Packet<?> packet = event.getPacket();
      if (!(packet instanceof ClientboundSetEntityMotionPacket motionPacket)) {
         return;
      }
      if (mc.player == null || motionPacket.id() != mc.player.getId()) {
         return;
      }
      double horizontalSpeedSq = new Vec3(motionPacket.movement().x, 0.0, motionPacket.movement().z).lengthSqr();
      if (horizontalSpeedSq >= 1.5) {
         this.motionCooldown = 60;
      }
   }

   /**
    * Deviation from eps (see the report): the rotation is solved in {@link #onPreTick()} from the eye before this tick's
    * movement, but the next right click ray-traces it from the eye after the movement (the position sent with it). At a
    * block edge the valid pitch band is a fraction of a degree wide, so the solved pitch misses after a 0.2 block step.
    * Here, after travel and before the movement packet, the pitch alone is re-picked with the same eps pitch scan from the
    * final eye if the current rotation no longer reaches the target. Yaw is never touched (movement already used it).
    */
   @EventTarget
   @EventPriority(1000)
   public void onMotionPre(MotionEvent event) {
      if (!event.isPre() || event.isCancelled() || mc.player == null || mc.level == null || mc.gui.screen() != null) {
         return;
      }
      if (this.targetBlock == null || this.getPlacementHand() == null || this.canReachBlock(this.currentRotation, this.targetBlock)) {
         return;
      }
      float yaw = this.currentRotation.getYaw();
      ArrayList<Float> pitches = this.pitchCandidates(yaw);
      pitches.removeIf(pitch -> !this.canReachBlock(new Rot2f(yaw, pitch), this.targetBlock));
      if (pitches.isEmpty()) {
         return;
      }
      pitches.sort(Comparator.comparingDouble(this::pitchDistance));
      this.currentRotation.setPitch(pitches.get(0));
      this.commitRotation();
   }

   /** eps RotationManager.onSendPosition: release the managed rotation once it is within 1 degree of the camera. */
   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPost() || mc.player == null) {
         return;
      }
      float[] rotation = RotationUtil.currentRotation;
      if (rotation != null && rotation.length >= 2
         && Math.abs(Mth.wrapDegrees(rotation[0] - mc.player.getYRot())) < 1.0F
         && Math.abs(rotation[1] - mc.player.getXRot()) < 1.0F) {
         this.managedReleased = true;
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.resetState();
   }

   // ===== per tick =====

   /** elowen onTick (o/Y/Z/Scaffold.java:1124-1190), eps version. */
   public void onPreTick() {
      this.tickCounter++;
      this.skipTickArmed = false;
      this.sneakIntent = false;
      this.jumpIntent = false;
      this.tickPlaceCooldown();
      if (mc.gui.screen() != null || mc.player == null) {
         if (mc.player != null) {
            this.currentRotation.set(this.serverYaw(), this.serverPitch());
            this.commitRotation();
         }
         return;
      }
      this.updateGroundState();
      this.selectRotationMode();
      this.autoSelectBlock();
      this.selectPlaceMode();
      this.renderBlock = this.targetBlock = this.findPlacementTarget();
      if (this.pendingSkipPlace) {
         this.doPendingSkipPlace();
      }
      if (this.pendingSkipPlace) {
         this.sendPlacementRotation();
         addSkipTicks(1);
         this.skipTickArmed = true;
      }
      if (this.elowenSneak.get()) {
         int sneakTicks = ++this.sneakCounter;
         if (sneakTicks == 18 && mc.player.isSprinting()) {
            mc.player.setSprinting(false);
         }
         if (sneakTicks >= 18 && sneakTicks < 21) {
            this.requestSneak(true);
         }
         if (this.sneakCounter >= 21) {
            this.sneakCounter = 0;
         }
      }
      this.jumpKeyPhysicallyDown = physicalKeyDown(mc.options.keyJump);
      if (this.targetBlock != null) {
         this.placeModeHandler.onTick(this, this.targetBlock);
      } else if (!this.isMoving()) {
         this.currentRotation.setYaw(stepTo(this.currentRotation.getYaw(), this.cameraYaw(), this.backRotationSpeed()));
         this.currentRotation.setPitch(stepTo(this.currentRotation.getPitch(), this.cameraPitch(), this.backRotationSpeed()));
      }
      if (this.motionCooldown > 0) {
         this.motionCooldown--;
      }
      if (this.postPlaceGate > 0) {
         this.postPlaceGate--;
      }
      this.commitRotation();
   }

   /** Silent commit (eps setRotationsDirect): the script rotation is this tick's sent rotation, camera untouched. */
   private void commitRotation() {
      float yaw = this.currentRotation.getYaw();
      float pitch = this.currentRotation.getPitch();
      if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
         return;
      }
      RotationUtil.setRotation(new float[]{yaw, Mth.clamp(pitch, -90.0F, 90.0F)}, MovementCorrection.SILENT, 1, false);
      this.managedReleased = false;
   }

   private void updateGroundState() {
      if (mc.player.onGround()) {
         this.airTicksSinceGround = 0;
      } else {
         ++this.airTicksSinceGround;
      }
      this.countHotbarBlocks();
   }

   private void selectRotationMode() {
      RotationHandler handler = switch (this.rotationModeSetting.getValue()) {
         case "ACA" -> new AcaRotation();
         case "None" -> new NoneRotation();
         case "Curve" -> new CurveRotation();
         case "Heypixel" -> new HeypixelRotation();
         default -> new LinearRotation();
      };
      if (this.rotationHandler == null || this.rotationHandler.getClass() != handler.getClass()) {
         this.rotationHandler = handler;
      }
   }

   private void selectPlaceMode() {
      PlaceModeHandler handler = switch (this.placeModeSetting.getValue()) {
         case "Snap" -> this.snapMode;
         case "TellyBridge" -> this.tellyBridgeMode;
         case "KeepY" -> this.keepYMode;
         default -> this.normalMode;
      };
      if (this.placeModeHandler != handler) {
         this.placeModeHandler.onDisable();
         this.placeModeHandler = handler;
         this.placeModeHandler.onEnable();
      }
   }

   // ===== target search =====

   /** elowen findPlacementTarget (o/Y/Z/Scaffold.java:506-543). */
   public BlockPos findPlacementTarget() {
      BlockPos playerBlock = BlockPos.containing(mc.player.getX(), mc.player.getY() - 1.0, mc.player.getZ());
      ArrayList<Vec3> candidates = new ArrayList<>();
      HashMap<Vec3, BlockPos> candidateBlocks = new HashMap<>();
      int dropDistance = 0;
      double fallSpeed = Math.abs(mc.player.getDeltaMovement().y);
      if (fallSpeed - 0.6 > 0.0) {
         dropDistance = Math.min(6, (int)Math.ceil((fallSpeed - 0.6) / 0.2));
      }
      int minY = Math.max(playerBlock.getY() - 1 - dropDistance, (int)Math.floor(mc.player.getEyeY() - 5.0));
      for (int x = playerBlock.getX() - 5; x <= playerBlock.getX() + 5; ++x) {
         for (int y = minY; y <= playerBlock.getY(); ++y) {
            for (int z = playerBlock.getZ() - 5; z <= playerBlock.getZ() + 5; ++z) {
               BlockPos candidateBlock = new BlockPos(x, y, z);
               if (!this.isValidTargetBlock(candidateBlock)) {
                  continue;
               }
               BlockState blockState = mc.level.getBlockState(candidateBlock);
               Vec3 target = this.nearestPointInShape(candidateBlock, blockState);
               if (target == null) {
                  continue;
               }
               candidates.add(target);
               candidateBlocks.put(target, candidateBlock);
            }
         }
      }
      if (candidates.isEmpty()) {
         return null;
      }
      candidates.sort(Comparator.comparingDouble(this::distanceToEye));
      BlockPos nearest = candidateBlocks.get(candidates.get(0));
      if (!this.isJumpingWithoutMoving()) {
         return nearest;
      }
      if ((double)nearest.getY() == mc.player.getY() - 1.5) {
         return nearest;
      }
      return BlockPos.containing(mc.player.getX(), mc.player.getY() - 1.5, mc.player.getZ());
   }

   private double distanceToEye(Vec3 vec3) {
      return mc.player.getEyePosition().distanceToSqr(vec3.x, vec3.y, vec3.z);
   }

   public boolean isValidTargetBlock(BlockPos pos) {
      Block block = mc.level.getBlockState(pos).getBlock();
      return !(block instanceof LiquidBlock
         || block instanceof AirBlock
         || block instanceof ChestBlock
         || block instanceof FurnaceBlock
         || block instanceof EnderChestBlock
         || block instanceof TallGrassBlock
         || block instanceof SnowLayerBlock
         || block instanceof EnchantingTableBlock
         || block instanceof AnvilBlock
         || block instanceof CraftingTableBlock);
   }

   private Vec3 nearestPointInShape(BlockPos pos, BlockState state) {
      VoxelShape shape = state.getShape(mc.level, pos);
      if (shape.isEmpty()) {
         return null;
      }
      Vec3 eyePos = mc.player.getEyePosition();
      double x = Math.max(pos.getX(), Math.min(eyePos.x, pos.getX() + shape.max(Direction.Axis.X)));
      double y = Math.max(pos.getY(), Math.min(eyePos.y, pos.getY() + shape.max(Direction.Axis.Y)));
      double z = Math.max(pos.getZ(), Math.min(eyePos.z, pos.getZ() + shape.max(Direction.Axis.Z)));
      return new Vec3(x, y, z);
   }

   public boolean isStandingOnRenderableBlock() {
      if (mc.player == null || mc.level == null) {
         return false;
      }
      BlockPos pos = mc.player.blockPosition().below();
      BlockState blockState = mc.level.getBlockState(pos);
      return blockState.isSolidRender();
   }

   // ===== block selection (eps Scaffold.isValidStack + Blacklisted Blocks defaults) =====

   private static final List<Block> BLACKLISTED_BLOCKS = List.of(
      Blocks.AIR, Blocks.WATER, Blocks.LAVA, Blocks.ENCHANTING_TABLE, Blocks.GLASS_PANE, Blocks.IRON_BARS, Blocks.SNOW,
      Blocks.COAL_ORE, Blocks.DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.TORCH, Blocks.ANVIL,
      Blocks.NOTE_BLOCK, Blocks.JUKEBOX, Blocks.TNT, Blocks.GOLD_ORE, Blocks.IRON_ORE, Blocks.LAPIS_ORE,
      Blocks.STONE_PRESSURE_PLATE, Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE, Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE,
      Blocks.STONE_BUTTON, Blocks.LEVER, Blocks.TALL_GRASS, Blocks.TRIPWIRE, Blocks.TRIPWIRE_HOOK, Blocks.RAIL,
      Blocks.CORNFLOWER, Blocks.RED_MUSHROOM, Blocks.BROWN_MUSHROOM, Blocks.VINE, Blocks.SUNFLOWER, Blocks.LADDER,
      Blocks.FURNACE, Blocks.SAND, Blocks.CACTUS, Blocks.DISPENSER, Blocks.DROPPER, Blocks.CRAFTING_TABLE, Blocks.COBWEB,
      Blocks.PUMPKIN, Blocks.COBBLESTONE_WALL, Blocks.OAK_FENCE, Blocks.REDSTONE_TORCH, Blocks.FLOWER_POT, Blocks.SCAFFOLDING
   );

   /** eps Scaffold.isValidStack (elowen {@code Scaffold.s(ItemStack)}). */
   public boolean isValidStack(ItemStack stack) {
      if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem)) {
         return false;
      }
      String name = stack.getDisplayName().getString();
      if (name.contains("Click") || name.contains("点击")) {
         return false;
      }
      if (stack.getItem() instanceof StandingAndWallBlockItem) {
         return false;
      }
      Block block = ((BlockItem)stack.getItem()).getBlock();
      if (block instanceof FlowerBlock || block instanceof BushBlock || block instanceof NetherFungusBlock || block instanceof CropBlock) {
         return false;
      }
      return !(block instanceof SlabBlock) && !BLACKLISTED_BLOCKS.contains(block);
   }

   /** elowen I() (o/Y/Z/Scaffold.java:610-632), with the eps first-valid-slot break. */
   private void autoSelectBlock() {
      if (mc.player == null) {
         return;
      }
      boolean mainHandPlaceable = this.isValidStack(mc.player.getMainHandItem());
      boolean offHandPlaceable = this.isValidStack(mc.player.getOffhandItem());
      if (!mainHandPlaceable && !offHandPlaceable) {
         return;
      }
      if (mc.player.getInventory().getSelectedSlot() >= 0) {
         ItemStack current = mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot());
         if (current != null && current.getItem() instanceof BlockItem && this.isValidStack(current)) {
            return;
         }
      }
      for (int slot = 0; slot < 9; ++slot) {
         ItemStack slotStack = mc.player.getInventory().getItem(slot);
         if (!(slotStack.getItem() instanceof BlockItem)) {
            continue;
         }
         if (!this.isValidStack(slotStack)) {
            continue;
         }
         mc.player.getInventory().setSelectedSlot(slot);
         return;
      }
   }

   private void countHotbarBlocks() {
      this.hotbarBlockCount = 0;
      if (mc.player == null) {
         return;
      }
      for (int slot = 0; slot < 9; ++slot) {
         ItemStack slotStack = mc.player.getInventory().getItem(slot);
         if (slotStack.getItem() instanceof BlockItem && this.isValidStack(slotStack)) {
            this.hotbarBlockCount += slotStack.getCount();
         }
      }
      ItemStack offHandStack = mc.player.getOffhandItem();
      if (offHandStack.getItem() instanceof BlockItem && this.isValidStack(offHandStack)) {
         this.hotbarBlockCount += offHandStack.getCount();
      }
   }

   public InteractionHand getPlacementHand() {
      if (mc.player == null) {
         return null;
      }
      if (this.isValidStack(mc.player.getMainHandItem())) {
         return InteractionHand.MAIN_HAND;
      }
      if (this.isValidStack(mc.player.getOffhandItem())) {
         return InteractionHand.OFF_HAND;
      }
      return null;
   }

   // ===== ray traces =====

   /** elowen i(h_0, BlockPos): hit only counts if it lands on {@code pos}. */
   public BlockHitResult raycastTargetBlock(Rot2f rotation, BlockPos pos) {
      if (mc.player == null || mc.level == null || pos == null || rotation == null) {
         return null;
      }
      BlockState blockState = mc.level.getBlockState(pos);
      if (blockState.getShape(mc.level, pos).isEmpty()) {
         return null;
      }
      Vec3 eyePos = mc.player.getEyePosition();
      Vec3 lookVec = Vec3.directionFromRotation(rotation.getPitch(), rotation.getYaw());
      double range = mc.player.blockInteractionRange();
      Vec3 target = eyePos.add(lookVec.x * range, lookVec.y * range, lookVec.z * range);
      HitResult hitResult = mc.level.clip(new ClipContext(eyePos, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
      if (hitResult == null || hitResult.getType() != HitResult.Type.BLOCK) {
         return null;
      }
      BlockHitResult blockHitResult = (BlockHitResult)hitResult;
      if (!blockHitResult.getBlockPos().equals(pos)) {
         return null;
      }
      return blockHitResult;
   }

   public boolean canReachBlock(Rot2f rotation, BlockPos pos) {
      return this.raycastTargetBlock(rotation, pos) != null;
   }

   /** Block-only probe (level.clip, OUTLINE, Fluid.ANY). */
   public HitResult raycastRotation(Rot2f rotation) {
      if (mc.player == null || mc.level == null || rotation == null) {
         return null;
      }
      Vec3 eye = mc.player.getEyePosition();
      Vec3 look = Vec3.directionFromRotation(rotation.getPitch(), rotation.getYaw());
      double range = mc.player.blockInteractionRange();
      Vec3 end = eye.add(look.x * range, look.y * range, look.z * range);
      return mc.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, mc.player));
   }

   // ===== rotation solving =====

   /** elowen getTargetRotation (o/Y/Z/Scaffold.java:638-643). */
   public Rot2f getTargetRotation() {
      if (this.isJumpingWithoutMoving() && mc.hitResult != null) {
         return new Rot2f(this.cameraYaw() - 180.0F, 90.0F);
      }
      return this.computeTargetRotation();
   }

   /** elowen computeTargetRotation (o/Y/Z/Scaffold.java:646-698). */
   public Rot2f computeTargetRotation() {
      Rot2f rotation = new Rot2f(this.cameraYaw() - 180.0F, 82.0F);
      float yaw = this.cameraYaw();
      float jitter = random(0.0F, 0.5F) - 0.25F;
      if (!mc.options.keyDown.isDown()) {
         yaw += 180.0F;
      }
      if (!mc.options.keyLeft.isDown()) {
         yaw += 45.0F;
      }
      if (mc.options.keyRight.isDown()) {
         yaw -= 45.0F;
      }
      if (!mc.options.keyUp.isDown()) {
         yaw -= 45.0F;
      }
      if (mc.options.keyRight.isDown()) {
         yaw += 45.0F;
      }
      if (!mc.options.keyRight.isDown()) {
         yaw += 90.0F;
      }
      if (mc.options.keyLeft.isDown()) {
         yaw -= 90.0F;
      }
      float target = yaw - 180.0F + jitter;
      if (this.elowenSidewayRotation.get()) {
         float currentYaw = this.currentRotation.getYaw();
         float lowerBound = target - 45.0F;
         float upperBound = target + 45.0F;
         target = Math.abs(Mth.wrapDegrees(lowerBound - currentYaw)) <= Math.abs(Mth.wrapDegrees(upperBound - currentYaw))
            ? lowerBound
            : upperBound;
      }
      rotation.setYaw(target);
      if (this.canPlaceAtPlayer()) {
         HitResult directHit = this.raycastRotation(rotation);
         if (this.isValidFace(directHit)) {
            return rotation;
         }
         ArrayList<Float> pitchCandidates = this.pitchCandidates(target);
         if (!pitchCandidates.isEmpty()) {
            pitchCandidates.sort(Comparator.comparingDouble(this::pitchDistance));
            rotation.setPitch(pitchCandidates.get(0));
            return rotation;
         }
         Rot2f searched = this.searchRotation(target);
         if (searched != null) {
            return searched;
         }
      }
      return rotation;
   }

   private boolean canPlaceAtPlayer() {
      BlockPos belowPlayer = BlockPos.containing(mc.player.getX(), mc.player.getY() - 0.5, mc.player.getZ());
      return mc.level.isEmptyBlock(belowPlayer) && this.getPlacementHand() != null;
   }

   private ArrayList<Float> pitchCandidates(float yaw) {
      ArrayList<Float> pitches = new ArrayList<>();
      for (float pitch = Math.max(this.currentRotation.getPitch() - 30.0F, -90.0F);
         pitch < Math.min(this.currentRotation.getPitch() + 20.0F, 90.0F);
         pitch += 0.3F) {
         Rot2f candidate = getQuantizedRotation(yaw, pitch, this.currentRotation.getYaw(), this.currentRotation.getPitch());
         HitResult hitResult = this.raycastRotation(new Rot2f(yaw, candidate.getPitch()));
         if (this.isValidFace(hitResult)) {
            pitches.add(candidate.getPitch());
         }
      }
      return pitches;
   }

   private boolean isValidFace(HitResult hitResult) {
      if (hitResult == null || hitResult.getType() != HitResult.Type.BLOCK) {
         return false;
      }
      BlockHitResult blockHitResult = (BlockHitResult)hitResult;
      if (!this.isValidTargetBlock(blockHitResult.getBlockPos())) {
         return false;
      }
      if (!this.isNearCurrentTarget(blockHitResult.getBlockPos())) {
         return false;
      }
      if (blockHitResult.getDirection() == Direction.DOWN) {
         return false;
      }
      return blockHitResult.getDirection() != Direction.UP;
   }

   private boolean isNearCurrentTarget(BlockPos pos) {
      if (this.targetBlock == null) {
         return false;
      }
      if (mc.player.onGround()) {
         return pos.equals(this.targetBlock);
      }
      for (int x = this.targetBlock.getX() - 1; x <= this.targetBlock.getX() + 1; ++x) {
         for (int z = this.targetBlock.getZ() - 1; z <= this.targetBlock.getZ() + 1; ++z) {
            if (pos.equals(new BlockPos(x, this.targetBlock.getY(), z))) {
               return true;
            }
         }
      }
      return false;
   }

   private double pitchDistance(float pitch) {
      return Math.abs(pitch - this.currentRotation.getPitch());
   }

   private Rot2f searchRotation(float yaw) {
      for (float yawOffset = 0.0F; yawOffset - 180.0F < 0.0F; yawOffset += 1.0F) {
         for (float pitch = 0.0F; pitch < 25.0F; pitch += 1.0F) {
            for (int directionIndex = 0; directionIndex < 2; ++directionIndex) {
               float pitchCandidate = this.currentRotation.getPitch() - pitch * (directionIndex == 0 ? 1.0F : -1);
               float[][] candidates = new float[][]{{yaw + yawOffset, pitchCandidate}, {yaw - yawOffset, pitchCandidate}};
               for (float[] candidate : candidates) {
                  float clampedPitch = Mth.clamp(candidate[1], -90.0F, 90.0F);
                  Rot2f rotation = getQuantizedRotation(candidate[0], clampedPitch, this.currentRotation.getYaw(), this.currentRotation.getPitch());
                  HitResult hitResult = this.raycastRotation(rotation);
                  if (this.isValidFace(hitResult)) {
                     return rotation;
                  }
               }
            }
         }
      }
      return null;
   }

   // ===== placing =====

   /** elowen placeBlock(h_0) (o/Y/Z/Scaffold.java:378-403) with the eps shared throttle. */
   public boolean placeBlock(Rot2f rotation) {
      InteractionHand hand = this.getPlacementHand();
      if (this.targetBlock == null) {
         return false;
      }
      if (hand == null) {
         return false;
      }
      if (rotation == null) {
         return false;
      }
      if (this.skipTickArmed) {
         return false;
      }
      if (this.isPlaceOnCooldown()) {
         return false;
      }
      BlockHitResult hitResult = this.raycastTargetBlock(rotation, this.targetBlock);
      if (hitResult == null) {
         return false;
      }
      boolean packetOrderNormal;
      if (hitResult.getDirection() != Direction.UP) {
         packetOrderNormal = this.elowenPacketOrderN.get();
      } else if (mc.player.onGround() || this.isMoving() || this.jumpKeyPhysicallyDown) {
         packetOrderNormal = this.elowenPacketOrderN.get();
      } else {
         return false;
      }
      if (packetOrderNormal) {
         mc.gameMode.useItem(mc.player, hand);
      }
      InteractionResult interactionResult = mc.gameMode.useItemOn(mc.player, hand, hitResult);
      if (!interactionResult.consumesAction()) {
         return false;
      }
      if (this.elowenSwing.get()) {
         mc.player.swing(hand, false);
         mc.getConnection().send(new ServerboundSwingPacket(hand));
      }
      this.markPlaceCooldown(2);
      return true;
   }

   /**
    * elowen sendPlacementRotation (o/Y/Z/Scaffold.java:436-457): one extra Rot packet per tick with the script rotation.
    * The script rotation is committed first: NextGen's RotationUtil rewrites outgoing look packets to its current rotation.
    */
   private void sendPlacementRotation() {
      if (mc.player == null || mc.level == null) {
         return;
      }
      if (mc.getConnection() == null) {
         return;
      }
      long currentTick = this.tickCounter;
      if (currentTick == this.lastRotationPacketTick) {
         return;
      }
      this.lastRotationPacketTick = currentTick;
      Rot2f rotation = this.currentRotation;
      this.commitRotation();
      mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(rotation.getYaw(), rotation.getPitch(), mc.player.onGround(), false));
   }

   /** elowen t() (o/Y/Z/Scaffold.java:459-489): pending skip-tick placement. */
   private void doPendingSkipPlace() {
      if (this.targetBlock == null || mc.player == null || mc.level == null) {
         this.pendingSkipPlace = false;
         return;
      }
      if (this.isStandingOnRenderableBlock()) {
         this.pendingSkipPlace = false;
         this.canPlaceFlag = true;
         this.stuckCounter = 0;
         this.skipAttempts = 0;
         return;
      }
      Rot2f rotation = this.currentRotation;
      Rot2f nudged = new Rot2f(rotation.getYaw() + 1.0E-4F * this.nudgeDirection, rotation.getPitch());
      boolean placed = false;
      if (this.canReachBlock(nudged, this.targetBlock)) {
         placed = this.placeBlock(nudged);
      }
      if (!placed && this.canReachBlock(rotation, this.targetBlock)) {
         placed = this.placeBlock(rotation);
      }
      if (placed) {
         this.lastPlacedTick = this.tickCounter;
         this.postPlaceGate = 0;
         this.nudgeDirection *= -1;
         addSkipTicks(1);
         this.skipTickArmed = true;
      }
      this.postPlaceGate = 3;
      this.pendingSkipPlace = false;
      this.stuckCounter = 0;
      this.skipAttempts = 0;
      this.canPlaceFlag = true;
   }

   /** elowen w(BlockPos) (o/Y/Z/Scaffold.java:790-815): place gate (eps delay-direction fix kept). */
   public void placeOrGuard(BlockPos blockPos) {
      if (!mc.options.keyUse.isDown() || blockPos == null || mc.level == null) {
         return;
      }
      long currentTick = this.tickCounter;
      int placeDelay = this.elowenPlaceDelay.getValue().intValue();
      if (placeDelay > 0 && this.lastPlacedTick >= 0L && currentTick - this.lastPlacedTick < placeDelay) {
         return;
      }
      if (this.canReachBlock(this.currentRotation, blockPos)) {
         return;
      }
      if (this.getParent().getKeyBind() <= 0) {
         return;
      }
      this.lastPlacedTick = currentTick;
      this.stuckCounter = 0;
      this.skipAttempts = 0;
      this.canPlaceFlag = true;
   }

   /** elowen R(BlockPos) (o/Y/Z/Scaffold.java:817-825). */
   public void onUseItemPlace(BlockPos blockPos) {
      if (mc.player == null) {
         return;
      }
      if (mc.gui.screen() != null || blockPos == null) {
         return;
      }
      if (this.tickCounter == this.lastPlacedTick) {
         return;
      }
      this.placeAtTarget(blockPos);
   }

   /** elowen c(BlockPos) (o/Y/Z/Scaffold.java:827-894), with the eps reach/delay direction fixes. */
   private void placeAtTarget(BlockPos target) {
      if (target == null) {
         return;
      }
      if (mc.player.getDeltaMovement().y < -0.1) {
         double simX = mc.player.getX();
         double simY = mc.player.getY();
         double simZ = mc.player.getZ();
         double simVelX = mc.player.getDeltaMovement().x;
         double simVelY = mc.player.getDeltaMovement().y;
         double simVelZ = mc.player.getDeltaMovement().z;
         for (int step = 0; step < 2; ++step) {
            simVelY -= 0.08;
            simX += simVelX;
            simVelY *= 0.98;
            simY += simVelY;
            simZ += simVelZ;
            if (simVelY < 0.0) {
               continue;
            }
            if (!mc.level.isEmptyBlock(BlockPos.containing(simX, simY - 0.5, simZ))) {
               continue;
            }
            simY = Math.floor(simY) + 0.5;
            simVelY = 0.0;
            break;
         }
         if ((double)target.getY() - simY > 0.0) {
            this.canPlaceFlag = false;
         }
      }
      BlockState targetState = mc.level.getBlockState(target);
      Vec3 targetCenter = this.nearestPointInShape(target, targetState);
      if (targetCenter == null) {
         return;
      }
      if (targetCenter.subtract(mc.player.getEyePosition()).lengthSqr() - 20.25 > 0.0) {
         return;
      }
      int placeDelay = this.elowenPlaceDelay.getValue().intValue();
      if (placeDelay > 0 && this.lastPlacedTick >= 0L && this.tickCounter - this.lastPlacedTick < (long)placeDelay) {
         return;
      }
      Rot2f current = this.currentRotation;
      if (!this.canReachBlock(current, target)) {
         return;
      }
      if (this.postPlaceGate <= 0 && this.canPlaceFlag && this.motionCooldown <= 0 && this.stuckCounter >= 8) {
         if (this.skipAttempts >= 7) {
            this.canPlaceFlag = true;
            this.stuckCounter = 0;
            return;
         }
         if (this.isStandingOnRenderableBlock()) {
            this.canPlaceFlag = true;
            this.stuckCounter = 0;
            return;
         }
         if (!this.pendingSkipPlace && !this.skipTickArmed) {
            return;
         }
         addSkipTicks(1);
         this.skipTickArmed = true;
         ++this.skipAttempts;
         ++this.stuckCounter;
         this.pendingSkipPlace = true;
         this.sendPlacementRotation();
      }
      if (this.placeBlock(current)) {
         this.lastPlacedTick = this.tickCounter;
         this.stuckCounter = 0;
         this.skipAttempts = 0;
      }
   }
}
