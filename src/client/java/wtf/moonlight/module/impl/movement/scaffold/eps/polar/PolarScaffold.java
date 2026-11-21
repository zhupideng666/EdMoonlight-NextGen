package wtf.moonlight.module.impl.movement.scaffold.eps.polar;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.NetherFungusBlock;
import net.minecraft.world.level.block.SlabBlock;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.polar.clicking.Clicker;
import wtf.moonlight.module.impl.movement.scaffold.eps.polar.rotation.MovementCorrection;
import wtf.moonlight.module.impl.movement.scaffold.eps.polar.simulation.PlayerSimulationCache;
import wtf.moonlight.module.impl.movement.scaffold.eps.polar.util.EntityUtils;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * eps-plus Scaffold "GodBridge / Polar" engine: a line-by-line port of LiquidBounce nextgen 0.40.1 ModuleScaffold +
 * ScaffoldGodBridgeTechnique (see {@link ScaffoldPolarCoordinator}).
 * <p>
 * This class is the host glue the Epsilon {@code Scaffold.java} provided for Polar: the Polar settings
 * (groups God Bridge / Fake Click / Rotation / Eagle), the shared settings the Polar path reads (Swap Mode, Swap Back,
 * Place Delay, Place Delay Random), block selection, swapping, swing modes and the event forwarding.
 */
public class PolarScaffold extends Mode<Scaffold> {
   // ---- shared Scaffold settings read by the Polar path (eps Scaffold.java) ----
   public final ListValue swapMode = this.list("Swap Mode", new String[]{"None", "Normal", "Silent", "InvSwitch"}, "Normal");
   public final BoolValue swapBack = this.bool("Swap Back", true, () -> !this.swapMode.is("Normal"));
   /** eps: placement cooldown ticks (Place Delay + [0, Place Delay Random]); Polar uses it as an upper bound of Delay. */
   public final SliderValue placeDelay = this.getParent().placeDelay;
   public final SliderValue placeDelayRandom = this.getParent().placeDelayRandom;

   /** LB ModuleScaffold "SafeWalk" (modes of ModuleSafeWalk, default Safe); OnEdge is not ported. */
   public final ListValue safeWalk = this.list("SafeWalk", new String[]{"None", "Safe"}, "Safe");

   // ---- God Bridge ----
   public final BoolValue polarModesJump = this.bool("Modes Jump", true);
   public final BoolValue polarModesSneak = this.bool("Modes Sneak", false);
   public final BoolValue polarModesStopInput = this.bool("Modes Stop Input", false);
   public final BoolValue polarModesStepBack = this.bool("Modes Step Back", false);
   public final SliderValue polarForceSneakBelow = this.number("Force Sneak Below Count", 5, 0, 10, 1);
   public final SliderValue polarSneakTimeMin = this.number("Sneak Time Min", 1, 1, 10, 1);
   public final SliderValue polarSneakTimeMax = this.number("Sneak Time Max", 1, 1, 10, 1);
   public final ListValue polarRotationTiming = this.list("Rotation Timing", new String[]{"Normal", "OnTick", "OnTickSnap"}, "Normal");
   public final BoolValue polarConsiderInventory = this.bool("Consider Inventory", false);
   public final SliderValue polarDelayMin = this.number("Delay Min", 1, 0, 40, 1);
   public final SliderValue polarDelayMax = this.number("Delay Max", 1, 0, 40, 1);
   public final SliderValue polarMinDist = this.number("Min Dist", 0.0, 0.0, 0.25, 0.01);
   public final BoolValue polarLedge = this.bool("Ledge", true);
   public final BoolValue polarSneakWhileBridging = this.bool("Sneak While Bridging", true);
   /** eps default is true; off here (diagnostics only, writes up to 300 lines to latest.log per enable). */
   /** 共用 Scaffold 的 Debug。 */
   public final BoolValue polarDebug = this.getParent().dbgV;
   public final ListValue polarSwing = this.list("Swing", new String[]{"DoNotHide", "HideForBoth", "HideForClient", "HideForServer"}, "HideForClient");

   // ---- Fake Click ----
   public final BoolValue polarSimulatePlacements = this.bool("Simulate Placement Attempts", true);
   public final SliderValue polarClickCpsMin = this.number("Click CPS Min", 11, 1, 60, 1);
   public final SliderValue polarClickCpsMax = this.number("Click CPS Max", 12, 1, 60, 1);
   public final ListValue polarClickTechnique = this.list("Click Technique", clickPatternNames(), Clicker.ClickPatterns.STABILIZED.getTag());
   public final BoolValue polarFailedAttemptsOnly = this.bool("Failed Attempts Only", false);

   // ---- Rotation ----
   public final ListValue polarAngleSmooth = this.list("Angle Smooth", new String[]{"Linear", "Sigmoid"}, "Sigmoid");
   public final SliderValue polarHorizontalTurnSpeedMin = this.number("Horizontal Turn Speed Min", 19.8, 0.0, 180.0, 0.1);
   public final SliderValue polarHorizontalTurnSpeedMax = this.number("Horizontal Turn Speed Max", 40.5, 0.0, 180.0, 0.1);
   public final SliderValue polarVerticalTurnSpeedMin = this.number("Vertical Turn Speed Min", 8.1, 0.0, 180.0, 0.1);
   public final SliderValue polarVerticalTurnSpeedMax = this.number("Vertical Turn Speed Max", 30.6, 0.0, 180.0, 0.1);
   public final SliderValue polarSteepness = this.number("Steepness", 10.0, 0.0, 20.0, 0.1);
   public final SliderValue polarMidpoint = this.number("Midpoint", 0.3, 0.0, 1.0, 0.01);
   public final SliderValue polarResetThreshold = this.number("Reset Threshold", 1.0, 1.0, 180.0, 0.1);
   public final SliderValue polarTicksUntilReset = this.number("Ticks Until Reset", 20, 1, 30, 1);
   public final ListValue polarMovementCorrectionValue = this.list("Movement Correction", movementCorrectionNames(), MovementCorrection.SILENT.getTag());

   // ---- Eagle ----
   /** 共用 Scaffold 的 Eagle。 */
   public final BoolValue polarEagleEnabled = this.getParent().eagle;
   public final SliderValue polarBlocksToEagleMin = this.number("Blocks To Eagle Min", 0, 0, 10, 1);
   public final SliderValue polarBlocksToEagleMax = this.number("Blocks To Eagle Max", 0, 0, 10, 1);
   public final SliderValue polarEdgeDistanceMin = this.number("Edge Distance Min", 0.01, 0.01, 1.3, 0.01);
   public final SliderValue polarEdgeDistanceMax = this.number("Edge Distance Max", 0.05, 0.01, 1.3, 0.01);
   public final BoolValue polarOnlyOnGround = this.bool("Only On Ground", true);

   /** eps {@code blacklistedBlocks} default list (the eps setting is a registry list; here it is fixed). */
   private static final Set<Block> BLACKLISTED_BLOCKS = Set.of(
      Blocks.AIR, Blocks.WATER, Blocks.LAVA, Blocks.ENCHANTING_TABLE, Blocks.GLASS_PANE, Blocks.IRON_BARS, Blocks.SNOW,
      Blocks.COAL_ORE, Blocks.DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.TORCH,
      Blocks.ANVIL, Blocks.NOTE_BLOCK, Blocks.JUKEBOX, Blocks.TNT, Blocks.GOLD_ORE, Blocks.IRON_ORE, Blocks.LAPIS_ORE,
      Blocks.STONE_PRESSURE_PLATE, Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE, Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE,
      Blocks.STONE_BUTTON, Blocks.LEVER, Blocks.TALL_GRASS, Blocks.TRIPWIRE, Blocks.TRIPWIRE_HOOK, Blocks.RAIL,
      Blocks.CORNFLOWER, Blocks.RED_MUSHROOM, Blocks.BROWN_MUSHROOM, Blocks.VINE, Blocks.SUNFLOWER, Blocks.LADDER,
      Blocks.FURNACE, Blocks.SAND, Blocks.CACTUS, Blocks.DISPENSER, Blocks.DROPPER, Blocks.CRAFTING_TABLE, Blocks.COBWEB,
      Blocks.PUMPKIN, Blocks.COBBLESTONE_WALL, Blocks.OAK_FENCE, Blocks.REDSTONE_TORCH, Blocks.FLOWER_POT, Blocks.SCAFFOLDING
   );

   private final ScaffoldPolarCoordinator coordinator;
   private BlockResult blockResult;
   /** eps {@code shouldSwapBack}: Normal swap changed the held slot; restore it on disable when Swap Back is on. */
   private int normalSwapPrevSlot = -1;
   /** eps InvUtils.invSwap bookkeeping: {container slot, hotbar button} of the last InvSwitch swap. */
   private int[] invSwapSlots;

   public PolarScaffold(String name, Scaffold parent) {
      super(name, parent);
      this.coordinator = new ScaffoldPolarCoordinator(this);
   }

   private static String[] clickPatternNames() {
      Clicker.ClickPatterns[] values = Clicker.ClickPatterns.values();
      String[] names = new String[values.length];
      for (int i = 0; i < values.length; i++) {
         names[i] = values[i].getTag();
      }
      return names;
   }

   private static String[] movementCorrectionNames() {
      MovementCorrection[] values = MovementCorrection.values();
      String[] names = new String[values.length];
      for (int i = 0; i < values.length; i++) {
         names[i] = values[i].getTag();
      }
      return names;
   }

   /** Integer view of an integer slider. */
   static int i(SliderValue value) {
      return Math.round(value.getValue());
   }

   // ===================== lifecycle (eps Scaffold onEnable / onDisable) =====================

   @Override
   public void onEnable() {
      this.blockResult = null;
      this.normalSwapPrevSlot = -1;
      this.invSwapSlots = null;
      PlayerSimulationCache.reset();
      // LB ModuleScaffold.onEnabled()（404–412）
      this.coordinator.onEnabled();
   }

   @Override
   public void onDisable() {
      // LB ModuleScaffold.onDisabled() → reset()（417–427）
      this.coordinator.reset();
      SpoofSlotComponent.stopSpoofing(this);
      if (this.normalSwapPrevSlot != -1 && mc.player != null) {
         mc.player.getInventory().setSelectedSlot(this.normalSwapPrevSlot);
      }
      this.normalSwapPrevSlot = -1;
      PlayerSimulationCache.reset();
   }

   /** Polar（LB 神桥链路）是否生效。 */
   public boolean isPolarActive() {
      return this.isSelected() && this.getParent().isEnabled() && mc.player != null && mc.level != null;
   }

   // ===================== event forwarding (eps Scaffold onPolar* handlers) =====================

   /** LB GameTickEvent FIRST_PRIORITY: PlayerSimulationCache.otherPlayerCache.clear() and Clicker.gameHandler. */
   @EventTarget
   @EventPriority(-1000)
   public void onTick(TickEvent event) {
      if (!this.isPolarActive()) {
         return;
      }
      PlayerSimulationCache.onClientTickPre();
      this.coordinator.clickerTick();
   }

   @EventTarget
   public void onPlayerTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || event.isCancelled() || !this.isPolarActive()) {
         return;
      }

      // LB 的 airTicks / onGroundTicks 由 mixin 维护；Epsilon 侧由这里每刻推进。
      EntityUtils.tickGroundState(mc.player);
      this.blockResult = this.findBlockResult();
      if (!this.blockResult.found()) {
         SpoofSlotComponent.stopSpoofing(this);
      }
      // eps: Emergency Placement runs here before tickPolar; not ported (see report).
      this.coordinator.tickPolar();
   }

   /** Raw WASD before any rewrite (eps HIGHEST, before MovementFix). RotationUtil's movement fix runs at 10. */
   @EventTarget
   @EventPriority(-300)
   public void onMoveInputRaw(MoveInputEvent event) {
      if (!this.isPolarActive()) {
         return;
      }
      this.coordinator.handleMovementInput(event);
   }

   /** LB PlayerSimulationCache CRITICAL_MODIFICATION: rebuild the local simulation from the unmodified input. */
   @EventTarget
   @EventPriority(-250)
   public void onMoveInputSimulationCritical(MoveInputEvent event) {
      if (!this.isPolarActive()) {
         return;
      }
      PlayerSimulationCache.onKeyboardInputCritical(event);
   }

   /** LB PlayerSimulationCache default priority (verify). */
   @EventTarget
   @EventPriority(0)
   public void onMoveInputSimulation(MoveInputEvent event) {
      if (!this.isPolarActive()) {
         return;
      }
      PlayerSimulationCache.onKeyboardInput(event);
   }

   /** LB movementInputHandler (SAFETY_FEATURE): after the movement fix, like eps (LOW after MovementFix HIGH). */
   @EventTarget
   @EventPriority(50)
   public void onMoveInputSafety(MoveInputEvent event) {
      if (!this.isPolarActive()) {
         return;
      }
      this.coordinator.handleMovementInputSafety(event);
   }

   /** LB PlayerSimulationCache MODEL_STATE (verify), with the yaw the real move uses. */
   @EventTarget
   @EventPriority(60)
   public void onMoveInputSimulationModelState(MoveInputEvent event) {
      if (!this.isPolarActive()) {
         return;
      }
      float[] rotation = wtf.moonlight.util.player.RotationUtil.currentRotation;
      boolean corrected = rotation != null && rotation.length >= 2
         && wtf.moonlight.util.player.RotationUtil.currentCorrection != wtf.moonlight.util.MovementCorrection.OFF;
      PlayerSimulationCache.onKeyboardInputModelState(event, corrected ? rotation[0] : mc.player.getYRot());
   }

   /** LB RotationManager.packetHandler (READ_FINAL_STATE): runs last so it sees the final packet and cancel state. */
   @EventTarget
   @EventPriority(Integer.MAX_VALUE)
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING) {
         this.coordinator.onPacketSend(event);
      } else {
         this.coordinator.onPacketReceive(event);
      }
   }

   /**
    * Vanilla right click is cancelled while the engine runs and a block is held (like eps Elowen/Raven and NextGen's
    * Southside Scaffold). NextGen's crosshair follows the silent rotation, so a held use key placed blocks with the
    * managed god-bridge rotation on top of the block below the player (stair-climbing). LB places only through the
    * engine; the use key is only the Clicker's key identity.
    */
   @EventTarget
   public void onRightClick(wtf.moonlight.events.player.RightClickEvent event) {
      if (this.isPolarActive() && (this.isValidStack(mc.player.getMainHandItem()) || this.isValidStack(mc.player.getOffhandItem()))) {
         event.setCancelled(true);
      }
   }

   /** LB ModuleScaffold.SafeWalk → ModuleSafeWalk Safe: {@code event.isSafeWalk = true}. */
   @EventTarget
   public void onSafeWalk(wtf.moonlight.events.player.SafeWalkEvent event) {
      if (this.isPolarActive() && this.safeWalk.is("Safe")) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      PlayerSimulationCache.reset();
      this.coordinator.resetWorldState();
   }

   // ===================== settings views =====================

   public MovementCorrection polarMovementCorrection() {
      for (MovementCorrection correction : MovementCorrection.values()) {
         if (this.polarMovementCorrectionValue.is(correction.getTag())) {
            return correction;
         }
      }
      return MovementCorrection.SILENT;
   }

   /**
    * NextGen movement fix for the managed rotation. CHANGE_LOOK has no NextGen equivalent (the eps port did not port
    * LB applyChangeLookRotation either and kept the rotation silent), so it maps to SILENT.
    */
   public wtf.moonlight.util.MovementCorrection nextGenCorrection() {
      return switch (this.polarMovementCorrection()) {
         case OFF -> wtf.moonlight.util.MovementCorrection.OFF;
         case STRICT -> wtf.moonlight.util.MovementCorrection.STRICT;
         case SILENT, CHANGE_LOOK -> wtf.moonlight.util.MovementCorrection.SILENT;
      };
   }

   public Clicker.ClickPatterns clickPattern() {
      for (Clicker.ClickPatterns pattern : Clicker.ClickPatterns.values()) {
         if (this.polarClickTechnique.is(pattern.getTag())) {
            return pattern;
         }
      }
      return Clicker.ClickPatterns.STABILIZED;
   }

   // ===================== block selection / swapping (eps Scaffold contact points) =====================

   /** eps findItemResult: slot 0-8 hotbar, 9-35 main inventory (InvSwitch), 40 offhand. */
   public record BlockResult(int slot) {
      static final BlockResult NONE = new BlockResult(-1);

      public boolean found() {
         return this.slot >= 0;
      }

      public boolean isOffhand() {
         return this.slot == 40;
      }

      public InteractionHand getHand() {
         return this.isOffhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
      }
   }

   public BlockResult getBlockResult() {
      return this.blockResult;
   }

   private BlockResult findBlockResult() {
      if (this.isValidStack(mc.player.getOffhandItem())) {
         return new BlockResult(40);
      }

      // eps InvUtils.find / findInHotbar: first matching slot
      int maxSlot = this.swapMode.is("InvSwitch") ? 36 : 9;
      for (int i = 0; i < maxSlot; i++) {
         if (this.isValidStack(mc.player.getInventory().getItem(i))) {
            return new BlockResult(i);
         }
      }
      return BlockResult.NONE;
   }

   /** eps isValidStack. */
   public boolean isValidStack(ItemStack stack) {
      if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) {
         return false;
      }

      String name = stack.getHoverName().getString();
      if (name.contains("Click") || name.contains("点击")) {
         return false;
      }

      if (stack.getItem() instanceof StandingAndWallBlockItem) {
         return false;
      }

      Block block = blockItem.getBlock();
      if (block instanceof FlowerBlock || block instanceof BushBlock || block instanceof NetherFungusBlock || block instanceof CropBlock) {
         return false;
      }

      return !(block instanceof SlabBlock) && !BLACKLISTED_BLOCKS.contains(block);
   }

   public int getBlockCount() {
      if (mc.player == null) {
         return 91;
      }

      int total = 0;
      if (this.isValidStack(mc.player.getOffhandItem())) {
         total += mc.player.getOffhandItem().getCount();
      }

      int maxSlot = this.swapMode.is("InvSwitch") ? 36 : 9;
      for (int i = 0; i < maxSlot; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (this.isValidStack(stack)) {
            total += stack.getCount();
         }
      }
      return total;
   }

   public ItemStack getBlockStack() {
      ItemStack offhand = mc.player.getOffhandItem();
      if (this.isValidStack(offhand)) {
         return offhand;
      }

      if (this.blockResult != null && this.blockResult.found()) {
         ItemStack stack = this.blockResult.isOffhand() ? mc.player.getOffhandItem() : mc.player.getInventory().getItem(this.blockResult.slot());
         if (this.isValidStack(stack)) {
            return stack;
         }
      }

      return ItemStack.EMPTY;
   }

   /** eps canUseBlockResult. */
   public boolean canPlaceNow() {
      if (this.blockResult == null || !this.blockResult.found()) {
         return false;
      }
      if (this.blockResult.isOffhand()) {
         return this.isValidStack(mc.player.getOffhandItem());
      }
      return !this.swapMode.is("None") || this.isValidStack(mc.player.getInventory().getSelectedItem());
   }

   /**
    * eps swap(): Normal = select the block slot (restored on disable with Swap Back); Silent = NextGen
    * SpoofSlotComponent (eps switched back right after the interaction); InvSwitch = container SWAP into the held slot.
    */
   public void swapForPlacement() {
      BlockResult result = this.blockResult;
      if (result == null || !result.found() || result.isOffhand()) {
         return;
      }

      int selected = mc.player.getInventory().getSelectedSlot();
      switch (this.swapMode.getValue()) {
         case "Normal" -> {
            if (result.slot() < 9 && result.slot() != selected) {
               if (this.swapBack.get() && this.normalSwapPrevSlot == -1) {
                  this.normalSwapPrevSlot = selected;
               }
               mc.player.getInventory().setSelectedSlot(result.slot());
            }
         }
         case "Silent" -> {
            if (result.slot() < 9) {
               SpoofSlotComponent.startSpoofing(this, result.slot());
            }
         }
         case "InvSwitch" -> {
            // eps InvUtils.invSwap: hotbar index → container slot +36, main inventory 9-35 unchanged
            int containerSlot = result.slot() < 9 ? result.slot() + 36 : result.slot();
            mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, containerSlot, selected, ContainerInput.SWAP, mc.player);
            this.invSwapSlots = new int[]{containerSlot, selected};
         }
         default -> {
         }
      }
   }

   /** eps swapBack(): Normal does nothing; Silent keeps spoofing until disable; InvSwitch swaps the item back. */
   public void swapBackAfterPlacement() {
      BlockResult result = this.blockResult;
      if (result == null || !result.found() || result.isOffhand()) {
         return;
      }

      if (this.swapMode.is("InvSwitch") && this.invSwapSlots != null) {
         mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, this.invSwapSlots[0], this.invSwapSlots[1], ContainerInput.SWAP, mc.player);
         this.invSwapSlots = null;
      }
   }

   /** eps nextPlaceDelayTicks: Place Delay + [0, Place Delay Random]. */
   public int nextPlaceDelayTicks() {
      int random = i(this.placeDelayRandom);
      return i(this.placeDelay) + (random > 0 ? ThreadLocalRandom.current().nextInt(random + 1) : 0);
   }

   /** LB {@code SwingMode.swing(hand)} 的四个分支，逐值照搬。 */
   public void swingWithMode(InteractionHand hand, String swingMode) {
      switch (swingMode) {
         case "DoNotHide" -> mc.player.swing(hand);
         case "HideForClient" -> PacketUtils.sendPacket(new ServerboundSwingPacket(hand));
         case "HideForServer" -> mc.player.swing(hand, false);
         default -> {
         }
      }
   }

   /** eps placed-block render box: not ported (render is optional in the brief). */
   public void addPlacedRenderBox(net.minecraft.core.BlockPos placed) {
   }
}
