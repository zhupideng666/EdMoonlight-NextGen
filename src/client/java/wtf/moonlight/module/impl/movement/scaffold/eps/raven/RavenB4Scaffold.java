package wtf.moonlight.module.impl.movement.scaffold.eps.raven;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NetherFungusBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.component.GrimPlaceComponent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.player.ScaffoldUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * eps-plus Raven B4 搭路引擎移植（eps {@code scaffold/ravenb4/RavenB4Scaffold} + {@code Scaffold.java} 的 sgRaven 胶水）。
 *
 * <p>事件对应：eps {@code PlayerTickEvent.Pre} → {@link PlayerTickEvent} PRE（{@link #onPreTick()}）；
 * {@code KeyboardInputEvent} → {@link MoveInputEvent}；{@code SendPositionEvent} → {@link MotionEvent} PRE；
 * {@code StartUseItemEvent} → {@link RightClickEvent}；{@code LevelUpdateEvent} → {@link WorldEvent}。</p>
 *
 * <p>托管角：eps {@code RotationManager.setRotationsDirect}（直通、不平滑）→ {@code RotationUtil.setRotation(rot, corr, 1, false)}
 * （keepLength 1：本刻不再提交则下一刻 UpdateEvent 自动释放，与 eps stop() 的释放时机一致）。
 * 放置前的旋转包走 {@code sendPacketNoEvent}，否则会被 RotationUtil 的出包钩子改写成上一刻的托管角。</p>
 *
 * <p>状态与 eps 一样是 static（嵌套枚举直接读写外层状态；Scaffold 是单例，只有一个实例）。</p>
 */
public class RavenB4Scaffold extends Mode<Scaffold> {

   // ===== 枚举（照抄 eps / Raven B4 的嵌套枚举）=====

   /** 原 {@code ScaffoldModule.Rotation}。 */
   public enum RavenRotation {
      None, Strict, Smooth, Simple, Lazy, Offset;

      public float side;
      public float sideJitter;
      public float groundSide;

      public void onDisable() {
         this.groundSide = 0.0F;
         this.sideJitter = 0.0F;
         this.side = 0.0F;
      }
   }

   /** 原 {@code ScaffoldModule.FastScaffold}（13 档）。 */
   public enum RavenFastScaffold {
      Disabled(false, false, false),
      Vanilla(true, false, false),
      Constant_A(true, false, false),
      Constant_B(false, false, false),
      Float_A(true, false, false),
      Float_B(true, false, false),
      Jump_A(false, true, false),
      Jump_B(false, true, false),
      Jump_C(true, true, false),
      Jump_D(true, true, false),
      Keep_Y_A(false, false, true),
      Keep_Y_B(false, false, true),
      Side(true, false, false);

      public final boolean sprint;
      public final boolean jump;
      public final boolean keepY;
      public int state;
      public int ticks;
      public double height;

      RavenFastScaffold(boolean sprint, boolean jump, boolean keepY) {
         this.sprint = sprint;
         this.jump = jump;
         this.keepY = keepY;
      }
      /** 原 {@code canSprint()}（eps 里同样没有调用方，保留以对齐）。 */
      public boolean canSprint() {
         if (!this.canFastScaffold()) {
            if (mc.player.tickCount == startTick && jumpState == 2) {
               return false;
            }
            return self.movementFix.get();
         }
         if (legitMotion() && (this.jump || this.keepY)) {
            return legitTicks > 0;
         }
         if (!this.sprint) {
            return false;
         }
         return this != Side || this.ticks != -1;
      }

      public void onEnable() {
         enableTick = mc.player.tickCount;
         this.state = 0;
         if (this == Float_A) {
            if (mc.player.onGround()) {
               this.ticks = 1;
               delay = 1;
               if (isFallMotion()) {
                  jump();
               }
               keptY = (int) Math.floor(mc.player.getY()) - 1;
            }
         } else if (this == Jump_B || this == Jump_C) {
            this.height = 2.2;
         } else if (this == Jump_D) {
            this.height = 2.5;
         } else if (this == Side) {
            this.ticks = 4;
         }
      }

      /** 原 {@code canFastScaffold()}。 */
      public boolean canFastScaffold() {
         if (!active || this == Disabled) {
            return false;
         }
         if (towerActive() || jumpKeyDown()) {
            return false;
         }
         if (this != Float_A) {
            if (!isMoving() || mc.player.isShiftKeyDown()) {
               return false;
            }
            if (this.sprint && !this.jump && !direction().forward()) {
               return false;
            }
         }
         if (this == Side) {
            return !isDiagonal();
         }
         return true;
      }

      /** 原 {@code onDisable(boolean)}。 */
      public void onDisable(boolean disabling) {
         if (this.jump || this.keepY) {
            keptY = -1;
         }
         if (this.jump && !disabling && !towerActive() && self.towerSlowedTicks.getValue() > 0.0F) {
            setSpeedRaw(0.05);
         }
         if (this == Float_A) {
            if (disablingModule) {
               if (mc.player.onGround() && isAirBelow()) {
                  jump();
               }
               if (rotation != RavenRotation.Offset) {
                  multiplyMotion(0.58, false);
               }
            }
         } else if (this == Float_B && disablingModule) {
            multiplyMotion(0.85, false);
         }
         this.ticks = 0;
      }
   }
   /** 原 {@code ScaffoldModule.MultiPlace}。 */
   public enum RavenMultiPlace {
      Disabled, Extra1, Extra2
   }

   /** 原 {@code RotationUtils.Precision}。 */
   public enum RavenPrecision {
      Low(40.0F), Medium(20.0F), High(5.0F), VeryHigh(1.5F);

      public final float offsetYaw;

      RavenPrecision(float offsetYaw) {
         this.offsetYaw = offsetYaw;
      }

      public float offsetPitch(float pitch) {
         if (pitch > 75.0F) {
            return 1.0F;
         }
         if (pitch > 60.0F) {
            return 2.0F;
         }
         return 5.0F;
      }
   }

   private static final String[] ROTATION_NAMES = {"None", "Strict", "Smooth", "Simple", "Lazy", "Offset"};
   private static final String[] FAST_NAMES = {
      "Disabled", "Vanilla", "Constant A", "Constant B", "Float A", "Float B",
      "Jump A", "Jump B", "Jump C", "Jump D", "Keep Y A", "Keep Y B", "Side"
   };
   private static final String[] MULTI_NAMES = {"Disabled", "Extra1", "Extra2"};
   private static final String[] PRECISION_NAMES = {"Low", "Medium", "High", "VeryHigh"};
   private static final String[] TOWER_NAMES = {"Vanilla", "Normal", "Fly", "2 tick", "2.3 tick", "2.5 tick", "4 tick", "5 tick", "6 tick"};

   // ===== 静态状态（原 ScaffoldModule 的 static 字段）=====

   private static RavenB4Scaffold self;
   public static boolean active;
   public static boolean disablingModule;
   public static RavenRotation rotation = RavenRotation.Strict;
   public static RavenFastScaffold fastScaffold = RavenFastScaffold.Disabled;
   private static RavenFastScaffold lastFastScaffold = RavenFastScaffold.Disabled;
   public static RavenMultiPlace multiPlace = RavenMultiPlace.Disabled;
   public static RavenPrecision precision = RavenPrecision.High;
   public static int keptY = -1;
   public static int legitTicks;
   public static int delay;
   public static int enableTick;
   public static int jumpState;
   public static int startTick;
   public static long startedAt;
   public static float startPitch;

   private static boolean fastEnabled;
   private static boolean rightHeld;
   private static int searchMode;
   private static int jumpTick;
   private static int airBelowTicks;
   private static int placedCount;
   public static int pausedTicks;
   private static boolean sneakQueued;
   private static boolean smoothSnap;
   private static BlockPos lastPlaced;
   private static float aimYaw;
   private static float aimPitch = 100.0F;
   private static float smoothLimit;
   private static float legitYaw;
   private static float restPitch;
   private static double yawOffset;
   private static long placedAt;
   private static long stoppedAt;
   private static long smoothAt;
   private static final HashMap<BlockPos, Long> placed = new HashMap<>();
   /** 原 {@code PlayerUtils.groundTicks}。 */
   private static int groundTicks;
   /** 上一次发出放置前旋转包的 tick（每刻最多一次）。 */
   private static int lastRotationPacketTick = -1;
   /** eps 宿主的共享放置节流计数（Place Delay + Place Delay Random）。 */
   private static int placeDelayCounter;
   private static final Random placeRandom = new Random();

   private static final Direction[] SIDES = {Direction.EAST, Direction.SOUTH, Direction.NORTH, Direction.WEST};
   private static final long PLACED_TTL_MS = 500L;
   private static final BlockPos.MutableBlockPos SCRATCH = new BlockPos.MutableBlockPos();

   /** 原 1.8.9 {@code movementInput.jump/sneak}（每刻瞬时，经 MoveInputEvent 落地后清零）。 */
   private static boolean jumpInput;
   private static boolean sneakInput;

   /** 原 {@code RotationManager.lastYaw/lastPitch}：上一次真正生效的托管角，本刻解算基准。 */
   private static float lastSentYaw;
   /** ACA Scaffold 放置速率的客户端记录（照 ACA ScaffoldBatch：连续搭路 6 块一批，批内平均间隔不低于 238ms，相邻面互相垂直那对 138ms）。 */
   private static BlockPos acaLast;
   private static Direction acaLastFace;
   private static int acaBatch;
   private static long acaBatchStart;
   private static double acaExpected;
   private static int acaPace;
   private static int acaLastPaceTick;
   private static float lastSentPitch;

   private int savedSlot = -1;
   /** eps 在每次 LevelUpdateEvent 都复位（不论是否选中 Raven）；本模式只在选中时注册，故启用时补一次。 */
   private Object lastLevel;
   // ===== 设置（eps sgRaven，名字/默认值/范围照抄；Place Delay 两项来自 eps 宿主的共享节流）=====

   private final ListValue rotationMode = this.list("Raven Rotation Mode", ROTATION_NAMES, "Strict");
   private final ListValue fastScaffoldMode = this.list("Raven Fast Scaffold", FAST_NAMES, "Disabled");
   private final ListValue fastScaffoldRmbMode = this.list("Raven Fast Scaffold RMB", FAST_NAMES, "Disabled");
   private final ListValue multiPlaceMode = this.list("Raven Multi Place", MULTI_NAMES, "Disabled");
   private final ListValue precisionMode = this.list("Raven Precision", PRECISION_NAMES, "High");
   private final SliderValue motion = this.number("Raven Motion", 0.95, 0.1, 1.2, 0.01);
   private final SliderValue fastScaffoldMotion = this.number("Raven Fast Scaffold Motion", 0.95, 0.1, 1.2, 0.01);
   private final SliderValue sneakEvery = this.number("Raven Sneak Every", 0.0, 0.0, 20.0, 1.0);
   private final SliderValue speedBoost = this.number("Raven Speed Boost", 0.0, 0.0, 1.0, 0.05);
   private final BoolValue legitMotionValue = this.bool("Raven Legit Motion", false);
   private final BoolValue safeWalk = this.bool("Raven Safe Walk", false);
   private final BoolValue jumpFacingForward = this.bool("Raven Jump Facing Forward", false);
   private final BoolValue autoSwap = this.bool("Raven Auto Swap", true);
   private final BoolValue silentSwing = this.bool("Raven Silent Swing", false);
   private final BoolValue slowOnEnable = this.bool("Raven Slow On Enable", false);
   private final BoolValue slowSpeedPotion = this.bool("Raven Slow Speed Potion", false);
   private final BoolValue highlightBlocks = this.bool("Raven Highlight Blocks", false);
   /** 原 {@code tower}：开着时由 Scaffold 驱动 NeoRaven {@code TowerModule}（下面这些 Tower 选项）。 */
   private final BoolValue tower = this.bool("Raven Tower", false);
   /** NeoRaven Tower 设置（名字/默认值/范围照抄）。Vanilla 只按跳跃键；其它模式直接改速度/位置（Grim 会标记）。 */
   private final ListValue towerMode = this.list("Raven Tower Mode", TOWER_NAMES, "Vanilla", () -> !this.tower.get());
   private final SliderValue towerSpeed = this.number("Raven Tower Speed", 1.2, 0.5, 7.0, 0.1, () -> !this.tower.get());
   /** 0.4 = Disabled（斜着走不塔）。 */
   private final SliderValue towerDiagonalSpeed = this.number("Raven Tower Diagonal Speed", 1.2, 0.4, 7.0, 0.1, () -> !this.tower.get());
   private final SliderValue towerSpeedBoost = this.number("Raven Tower Speed Boost", 1.3, 0.0, 2.0, 0.05, () -> !this.tower.get());
   private final SliderValue towerSlowedSpeed = this.number("Raven Tower Slowed Speed", 1.0, 0.0, 1.0, 0.02, () -> !this.tower.get());
   private final SliderValue towerSlowedTicks = this.number("Raven Tower Slowed Ticks", 0.0, 0.0, 20.0, 1.0, () -> !this.tower.get());
   private final BoolValue towerDisableInLiquid = this.bool("Raven Tower Disable In Liquid", true, () -> !this.tower.get());
   private final BoolValue towerDisableWhileCollided = this.bool("Raven Tower Disable While Collided", false, () -> !this.tower.get());
   private final BoolValue towerDisableSafewalk = this.bool("Raven Tower Disable Safewalk", false, () -> !this.tower.get());
   private final BoolValue towerDisableWhileHurt = this.bool("Raven Tower Disable While Hurt", false, () -> !this.tower.get());
   private final BoolValue towerOnlyWhileRightClicking = this.bool("Raven Tower Only While Right Clicking", false, () -> !this.tower.get());
   private final BoolValue towerSetbackRecovery = this.bool("Raven Tower Setback Recovery", false, () -> !this.tower.get());
   private final BoolValue towerSkipSlowWithFastScaffold = this.bool("Raven Tower Skip Slow With Fast Scaffold", false, () -> !this.tower.get());
   /** eps 只在 canSprint() 读；这里同时决定托管角的移动修正（开 = SILENT，关 = OFF）。 */
   private final BoolValue movementFix = this.bool("Raven Movement Fix", true);
   /**
    * Grim（1.21.2+ 服务端/ViaVersion）下 Raven 原版的几处手法每 tick 都会被标记：
    * 直接改水平速度（Motion 0.95 / Fast Scaffold 速度）= Simulation；直接写 motionY 0.42 起跳 = 不带 PlayerInput 跳跃键；
    * 放块前单独发一个转头包 = 一个 tick 两个飞行包（TickTimer）+ 放块包跟在飞行包后面（Post）。
    * 开着：不改速度，起跳走跳跃键，放块转头放进本 tick 自己的移动包（只有这个转头从服务端已知位置射得中才放）。
    */
   private final BoolValue grimSafe = this.bool("Raven Grim Safe", true);
   private final SliderValue placeDelay = this.getParent().placeDelay;
   private final SliderValue placeDelayRandom = this.getParent().placeDelayRandom;
   /** 共用 Scaffold 的 Mark。 */
   private final BoolValue render = this.getParent().mark;

   public RavenB4Scaffold(String name, Scaffold parent) {
      super(name, parent);
      self = this;
   }

   // ===== 设置读取 =====

   private static int index(ListValue value) {
      int i = Arrays.asList(value.getModes()).indexOf(value.getValue());
      return Math.max(i, 0);
   }

   /** SliderValue 存 float：转回十进制写法的 double，保证 0.95 与 eps 的 double 设置逐位一致。 */
   private static double dbl(SliderValue value) {
      return Double.parseDouble(Float.toString(value.getValue()));
   }

   private static boolean legitMotion() {
      return self.legitMotionValue.get();
   }

   private static RavenFastScaffold fastSetting(ListValue value) {
      return RavenFastScaffold.values()[Math.min(index(value), RavenFastScaffold.values().length - 1)];
   }

   private static MovementCorrection correction() {
      return self.movementFix.get() ? MovementCorrection.SILENT : MovementCorrection.OFF;
   }

   /** 原 {@code guiUpdate()}：每刻把设置读进静态模式字段。 */
   private static void syncSettings() {
      rotation = RavenRotation.values()[Math.min(index(self.rotationMode), RavenRotation.values().length - 1)];
      multiPlace = RavenMultiPlace.values()[Math.min(index(self.multiPlaceMode), RavenMultiPlace.values().length - 1)];
      precision = RavenPrecision.values()[Math.min(index(self.precisionMode), RavenPrecision.values().length - 1)];
      towerSel = TowerMode.values()[Math.min(index(self.towerMode), TowerMode.values().length - 1)];
      // TowerModule.setFromScaffold(tower)
      if (self.tower.get()) {
         towerEnabled = true;
      } else if (towerEnabled) {
         towerReset();
      }
   }

   // ===== 共享放置节流（eps Scaffold.isPlaceOnCooldown / tickPlaceCooldown / markPlaceCooldown）=====

   private static int nextPlaceDelayTicks() {
      int base = Math.round(self.placeDelay.getValue());
      int random = Math.round(self.placeDelayRandom.getValue());
      return base + (random > 0 ? placeRandom.nextInt(random + 1) : 0);
   }

   private static boolean isPlaceOnCooldown() {
      return placeDelayCounter > 0;
   }

   private static void tickPlaceCooldown() {
      if (placeDelayCounter > 0) {
         placeDelayCounter--;
      }
   }

   private static void markPlaceCooldown(int minTicks) {
      placeDelayCounter = Math.max(minTicks, nextPlaceDelayTicks());
   }
   // ===== 方块筛选（eps Scaffold.isValidStack / getBlockCount）=====

   /** eps {@code isValidStack}：黑名单换成 NextGen 的 {@link ScaffoldUtil#isBlacklisted}（本仓库没有方块列表设置）。 */
   private static boolean isValidStack(ItemStack stack) {
      if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) {
         return false;
      }
      String name = stack.getDisplayName().getString();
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
      return !(block instanceof SlabBlock) && !ScaffoldUtil.isBlacklisted(block);
   }

   /** eps {@code getBlockCount}：副手 + 热键栏 0..8。 */
   private static int getBlockCount() {
      if (mc.player == null) {
         return 91;
      }
      int total = 0;
      if (isValidStack(mc.player.getOffhandItem())) {
         total += mc.player.getOffhandItem().getCount();
      }
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (isValidStack(stack)) {
            total += stack.getCount();
         }
      }
      return total;
   }

   // ===== 生命周期 =====

   @Override
   public void onEnable() {
      if (mc.player == null) {
         return;
      }
      if (this.lastLevel != mc.level) {
         this.lastLevel = mc.level;
         resetState();
      }
      this.savedSlot = mc.player.getInventory().getSelectedSlot();
      restPitch = randomFloat(84.5F, 87.5F);
      yawOffset = randomOffset();
      float[] current = RotationUtil.currentRotation;
      if (current != null && current.length >= 2) {
         lastSentYaw = current[0];
         lastSentPitch = current[1];
      } else {
         lastSentYaw = mc.player.getYRot();
         lastSentPitch = mc.player.getXRot();
      }
      jumpInput = false;
      sneakInput = false;
      legitTicks = 0;
      jumpState = 0;
      if (!safeWalkActive()) {
         if (!mc.player.onGround()) {
            delay = 3;
         } else if (potionLevel(MobEffects.JUMP_BOOST) <= 3 && nearEdge(0.2) && getBlockCount() > 0) {
            jumpState = 2;
            jumpTick = mc.player.tickCount;
            delay = 4;
         }
      } else {
         delay = 1;
      }
   }

   @Override
   public void onDisable() {
      jumpInput = false;
      sneakInput = false;
      if (mc.player == null) {
         return;
      }
      disablingModule = true;
      stop();
      legitTicks = 0;
      delay = 0;
      airBelowTicks = 0;
      pausedTicks = 0;
      placedCount = 0;
      placedAt = 0L;
      double d = speed();
      if (d > 0.34) {
         multiplyMotion((0.29 + 0.02 * Math.random()) / d, false);
      }
      if (this.savedSlot >= 0) {
         mc.player.getInventory().setSelectedSlot(this.savedSlot);
         this.savedSlot = -1;
      }
      disablingModule = false;
   }
   /** eps {@code resetState()}（换世界）；按 aa14d20 补上 Rotation 单例的侧偏清理。 */
   private void resetState() {
      active = false;
      keptY = -1;
      lastPlaced = null;
      placedAt = 0L;
      placed.clear();
      startTick = 0;
      enableTick = 0;
      groundTicks = 0;
      fastEnabled = false;
      lastFastScaffold = RavenFastScaffold.Disabled;
      fastScaffold = RavenFastScaffold.Disabled;
      for (RavenFastScaffold value : RavenFastScaffold.values()) {
         value.state = 0;
         value.ticks = 0;
      }
      for (RavenRotation value : RavenRotation.values()) {
         value.onDisable();
      }
      searchMode = 0;
      jumpTick = 0;
      airBelowTicks = 0;
      pausedTicks = 0;
      placedCount = 0;
      legitTicks = 0;
      delay = 0;
      jumpState = 0;
      aimYaw = 0.0F;
      aimPitch = 100.0F;
      smoothSnap = false;
      smoothLimit = 0.0F;
      sneakQueued = false;
      rightHeld = false;
      jumpInput = false;
      sneakInput = false;
      lastRotationPacketTick = -1;
      this.savedSlot = -1;
      if (mc.player != null) {
         lastSentYaw = mc.player.getYRot();
         lastSentPitch = mc.player.getXRot();
      } else {
         lastSentYaw = 0.0F;
         lastSentPitch = 0.0F;
      }
   }

   // ===== 事件接线 =====

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.lastLevel = event.newWorld();
      this.resetState();
   }

   /** eps {@code Scaffold.onPlayerTick(PlayerTickEvent.Pre)} → {@code ravenScaffold.onPreTick()}。 */
   @EventTarget
   public void onPlayerTick(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE) {
         this.onPreTick();
      }
   }

   /** eps {@code onRavenSendPosition(SendPositionEvent)} → {@code onPreMotion()}。 */
   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre() && mc.player != null) {
         towerPreMotion(event);
         onPreMotion();
      }
   }

   /** eps {@code onRavenKeyboardInput(KeyboardInputEvent)}：注入本刻跳跃/潜行，落地后清零。 */
   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (mc.player == null) {
         return;
      }
      postPlayerInput();
      towerPostInput();
      if (jumpSuppress) {
         event.setJumping(false);
      }
      if (jumpInput) {
         event.setJumping(true);
      }
      if (moveSuppress) {
         event.setForward(0.0F);
         event.setStrafe(0.0F);
      }
      if (self.grimSafe.get() && acaPace > 0 && mc.player.onGround() && mc.player.tickCount - acaLastPaceTick >= 2) {
         // ACA 放置速率：这一批放快了，松一 tick 移动键（不停下）
         event.setForward(0.0F);
         event.setStrafe(0.0F);
         acaPace--;
         acaLastPaceTick = mc.player.tickCount;
      }
      if (sneakInput) {
         event.setSneaking(true);
      }
      jumpInput = false;
      sneakInput = false;
      jumpSuppress = false;
      moveSuppress = false;
   }

   /** 原 Hooks.stopOnEdge：Raven Safe Walk / Float 快速搭路 / Tower Disable Safewalk 接到 SafeWalkEvent。 */
   @EventTarget
   public void onSafeWalk(wtf.moonlight.events.player.SafeWalkEvent event) {
      if (mc.player == null || !mc.player.onGround() || !isAirBelow()) {
         return;
      }
      if (towering && self.towerDisableSafewalk.get()) {
         return;
      }
      if (stopOnEdge()) {
         event.setCancelled(true);
      }
   }

   /** NoRotateModule.sinceSetback 的数据源。 */
   @EventTarget
   public void onPacket(wtf.moonlight.events.packet.PacketEvent event) {
      if (event.getState() == wtf.moonlight.events.packet.PacketEvent.State.INCOMING
         && event.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket) {
         lastSetback = System.currentTimeMillis();
      }
   }

   /** eps {@code onUseItem(StartUseItemEvent)}：只在 active 时取消右键。 */
   @EventTarget
   public void onRightClick(RightClickEvent event) {
      if (!active) {
         return;
      }
      event.setCancelled(true);
      rightHeld = true;
   }

   /** eps 宿主 Render3D 的 Raven 分支：当前放置目标描边 + 最近放置 500ms 渐隐高亮。 */
   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (mc.player == null || !this.render.get()) {
         return;
      }
      Color line = new Color(255, 105, 180);
      BlockPos target = lastPlaced;
      if (target != null) {
         RenderUtil.drawOutlineBoundingBox(new AABB(target).inflate(0.002), line);
      }
      if (this.highlightBlocks.get() && !placed.isEmpty()) {
         long now = System.currentTimeMillis();
         placed.entrySet().removeIf(entry -> now - Math.abs(entry.getValue()) >= PLACED_TTL_MS);
         for (Map.Entry<BlockPos, Long> entry : placed.entrySet()) {
            float progress = Math.min((now - Math.abs(entry.getValue())) / 500.0F, 1.0F);
            int alpha = (int) (255.0F - progress * 255.0F);
            if (alpha <= 0) {
               continue;
            }
            RenderUtil.drawOutlineBoundingBox(new AABB(entry.getKey()).inflate(0.002),
               new Color(line.getRed(), line.getGreen(), line.getBlue(), alpha));
         }
      }
   }

   // ===== 每刻（原 onPreUpdate → update() → getRotations）=====

   private void onPreTick() {
      if (mc.player == null || mc.level == null) {
         return;
      }
      // 上一刻最终生效的托管角（含同刻晚于本引擎提交的其它模块），对应 eps 的 RotationManager.getRotation()。
      float[] current = RotationUtil.currentRotation;
      if (current != null && current.length >= 2) {
         lastSentYaw = current[0];
         lastSentPitch = current[1];
      }
      groundTicks = mc.player.onGround() ? groundTicks + 1 : 0;
      airTicks = mc.player.onGround() ? 0 : airTicks + 1;
      syncSettings();
      tickPlaceCooldown();
      long now = System.currentTimeMillis();
      placed.entrySet().removeIf(entry -> now - Math.abs(entry.getValue()) > PLACED_TTL_MS);
      update();
      commitScriptedRotation();
   }

   /** 原 {@code getRotations(yaw, pitch)}：None / 未激活返回 null ⇒ 不接管（keepLength 到期自动释放）。 */
   private static void commitScriptedRotation() {
      if (self.grimSafe.get() && mc.player.tickCount == lastRotationPacketTick) {
         return;
      }
      float[] rot = computeRotations(lastSentYaw, lastSentPitch);
      if (rot == null || !Float.isFinite(rot[0]) || !Float.isFinite(rot[1])) {
         return;
      }
      float[] committed = new float[]{rot[0], Mth.clamp(rot[1], -90.0F, 90.0F)};
      // 直通：不再做 GCD（computeRotations 已按 lastSent 做过 fixSensitivity，与 eps setRotationsDirect 一致）。
      RotationUtil.setRotation(committed, correction(), 1, false);
      lastSentYaw = committed[0];
      lastSentPitch = committed[1];
   }

   /** 原 {@code update()}。 */
   private static void update() {
      if (pausedTicks > 0 && --pausedTicks != 0) {
         stop();
         return;
      }
      if (mc.gui.screen() != null || isAdventure()) {
         stop();
         return;
      }
      // 原 AutoSwapModule.swap(SwapSlot.Scaffold)：可见切槽（与 eps 一致，非静默）。
      if (self.autoSwap.get()) {
         autoSelectBlock();
      }
      ItemStack itemStack = mc.player.getMainHandItem();
      if (!isValidStack(itemStack)) {
         boolean offhandPlaceable = isValidStack(mc.player.getOffhandItem());
         if (!offhandPlaceable) {
            // 5c1c76f：主手/副手都没方块时 stop()，避免 active 残留劫持右键与视角。
            if (!self.autoSwap.get() || getBlockCount() == 0) {
               stop();
            }
            return;
         }
         itemStack = mc.player.getOffhandItem();
      }
      long l = System.currentTimeMillis();
      if (!active) {
         startTick = mc.player.tickCount;
         startedAt = l;
         startPitch = mc.player.getXRot();
         if (self.slowOnEnable.get()) {
            multiplyMotion(0.2, true);
         }
      }
      active = true;
      fastScaffoldTick();
      if (delay > 0) {
         if (Scaffold.liveTrace) {
            wtf.moonlight.Client.LOGGER.info("[RavenTrace] t={} y={} skip delay={} ky={}", mc.player.tickCount, String.format("%.3f", mc.player.getY()), delay, keptY);
         }
         --delay;
         return;
      }
      if (!noUseOrDig()) {
         return;
      }
      BlockPos below = below(1.0);
      airBelowTicks = isReplaceable(below) ? ++airBelowTicks : 0;
      // NeoRaven 没有放置节流：脚下是空气就每 tick 尝试。eps 加的 Place Delay（最少 2 tick）让斜搭拐角那一块
      // 来不及放，人已经走出边缘、开始下落，下一 tick 就够不到同一层了（"找不到地方放" 然后掉下去）。
      skipTargets.clear();
      BlockPos pos = place(null, itemStack);
      if (pos != null) {
         ++placedCount;
         int every = Math.round(self.sneakEvery.getValue());
         if (every > 0 && placedCount % every == 0) {
            sneakQueued = true;
         }
         if (itemStack.getCount() > 0) {
            afterPlace(pos, itemStack);
         }
      }
   }

   /** AutoSwap 等价：把第一个可放置方块切到选中槽（可见切槽）。 */
   private static void autoSelectBlock() {
      if (mc.player == null || isValidStack(mc.player.getMainHandItem())) {
         return;
      }
      for (int slot = 0; slot < 9; ++slot) {
         if (isValidStack(mc.player.getInventory().getItem(slot))) {
            mc.player.getInventory().setSelectedSlot(slot);
            return;
         }
      }
   }

   // ===== 放置流水线（原 place / search / candidates / firstPlaceable）=====

   /** 本 tick 瞄不到、已跳过的候选目标（每 tick 清空）。 */
   private static final java.util.HashSet<BlockPos> skipTargets = new java.util.HashSet<>();

   private static BlockPos place(BlockPos last, ItemStack itemStack) {
      long now = System.currentTimeMillis();
      placed.entrySet().removeIf(entry -> now - Math.abs(entry.getValue()) > PLACED_TTL_MS);
      BlockPos target = search(last);
      if (target == null) {
         if (Scaffold.liveTrace) {
            wtf.moonlight.Client.LOGGER.info("[RavenTrace] t={} y={} no target air={} sm={} ky={} can={} mv={} fast={}", mc.player.tickCount, String.format("%.3f", mc.player.getY()), airBelowTicks, searchMode, keptY, fastScaffold.canFastScaffold(), isMoving(), fastScaffold);
         }
         return null;
      }
      Direction facing = faceFor(target, null);
      if (facing == null) {
         if (Scaffold.liveTrace) {
            wtf.moonlight.Client.LOGGER.info("[RavenTrace] t={} y={} no face tgt={}", mc.player.tickCount, String.format("%.3f", mc.player.getY()), target.toShortString());
         }
         return null;
      }
      BlockPos against = target.relative(facing.getOpposite());
      if (airBelowTicks == 0 && Scaffold.liveTrace) {
         wtf.moonlight.Client.LOGGER.info("[RavenTrace] t={} y={} solid below tgt={}", mc.player.tickCount, String.format("%.3f", mc.player.getY()), target.toShortString());
      }
      if (airBelowTicks > 0) {
         float yaw = aimYaw;
         float pitch = aimPitch;
         BlockHitResult hit = aim(against, facing, -170.0F, lastYaw());
         if (hit == null) {
            if (Scaffold.liveTrace) {
               wtf.moonlight.Client.LOGGER.info("[RavenTrace] t={} y={} aim fail tgt={} f={}", mc.player.tickCount, String.format("%.3f", mc.player.getY()), target.toShortString(), facing);
            }
            if (last != null) {
               return place(null, itemStack);
            }
            // 候选按到脚下的距离排序，桥正前方和桥侧面常常距离相同；侧面那格要转 90° 被 Smooth 限速拒掉，
            // 原逻辑就整 tick 不放，连着几 tick 卡在同一个侧面目标上，人走出桥头掉下去（Keep Y 点空格后偶发）。
            // 瞄不到就跳过这个目标，试下一个候选。
            if (skipTargets.size() < 4 && skipTargets.add(target.immutable())) {
               return place(null, itemStack);
            }
            return null;
         }
         switch (rotation) {
            case Simple: {
               float f3 = movementAngle();
               if (Math.abs(f3 - aimYaw) < 100.0F) {
                  float f4 = aimYaw - f3;
                  f4 = (f4 + 540.0F) % 360.0F - 180.0F;
                  float f6 = 0.0F;
                  if (Math.abs(f4) >= 10.0F) {
                     f6 = Math.max(-10.0F, Math.min(f4, 10.0F));
                  }
                  aimYaw = f3 + f6;
                  if (mc.player.onGround()) {
                     aimPitch = 82.5F;
                  }
               }
               break;
            }
            case Lazy: {
               if (pitch != 100.0F && raycastAnyFace(against, yaw, pitch) != null) {
                  aimYaw = yaw;
                  aimPitch = pitch;
               }
               break;
            }
            default:
               break;
         }
         // eps 8150e66：放置包必须跟在本刻瞄准角的旋转包之后（否则联机被吞）。
         sendPlacementRotation(aimYaw, aimPitch);
         if (Scaffold.liveTrace) {
            wtf.moonlight.Client.LOGGER.info("[RavenTrace] t={} y={} tgt={} f={} aim={}/{} post={} pre={} air={}", mc.player.tickCount, String.format("%.3f", mc.player.getY()),
               target.toShortString(), facing, String.format("%.1f", aimYaw), String.format("%.1f", aimPitch),
               GrimPlaceComponent.postFlyingHits(against, lastSentYaw, lastSentPitch), GrimPlaceComponent.preFlyingOk(against), airBelowTicks);
         }
         boolean placedOk = grimPlaceOk(against) && placeAtBlock(against, facing, faceConsistentLocation(against, facing, hit), itemStack);
         if (placedOk) {
            acaOnPlaced(against, facing);
            if (searchMode == 1 || searchMode == 2 && fastScaffold.keepY) {
               fastScaffold.ticks = mc.player.tickCount;
            }
            lastPlaced = target;
            placedAt = System.currentTimeMillis();
            placed.put(target, placedAt);
            airBelowTicks = 0;
            return target;
         }
      }
      // 原 else 分支（移动中 20% 概率发空 C08 伪造右键节奏）：eps 注释保留不执行，此处同样不发。
      return null;
   }
   /** 原 {@code search(BlockPos)}。 */
   private static BlockPos search(BlockPos last) {
      ArrayList<Vec3> list = new ArrayList<>();
      searchMode = 0;
      if (keptY != -1 && fastScaffold.canFastScaffold()) {
         int decimals = posYDecimals();
         if (fastScaffold == RavenFastScaffold.Jump_A) {
            if (decimals == 1661 || decimals == 2492 && mc.player.getDeltaMovement().y > 0.0) {
               searchMode = 1;
            } else {
               searchMode = 2;
            }
         } else if (fastScaffold == RavenFastScaffold.Jump_B || fastScaffold == RavenFastScaffold.Jump_C
            || fastScaffold == RavenFastScaffold.Jump_D) {
            if (mc.player.tickCount - fastScaffold.ticks > 4 && mc.player.getY() - (double) keptY < fastScaffold.height
               && mc.player.getDeltaMovement().y < -0.1) {
               searchMode = 1;
               if (fastScaffold.ticks == 0) {
                  multiplyMotion(0.4, false);
               }
            } else {
               searchMode = 2;
            }
         } else if (fastScaffold.keepY) {
            searchMode = 2;
         } else if (fastScaffold == RavenFastScaffold.Float_A) {
            if (mc.player.onGround() && mc.player.tickCount - enableTick > 0) {
               keptY = -1;
            } else {
               searchMode = 2;
            }
         }
      }
      return candidates(list, searchMode, keptY) ? firstPlaceable(list, last) : null;
   }

   /** 原 {@code candidates(List, int, int)}。 */
   private static boolean candidates(List<Vec3> list, int mode, int y) {
      for (int i = -5; i <= 5; ++i) {
         for (int j = -5; j <= 5; ++j) {
            for (int k = -3; k <= -1; ++k) {
               int n4 = Mth.floor(mc.player.getY()) + k;
               if (mode > 0 && n4 != y) {
                  continue;
               }
               double d2 = mc.player.getX() + (double) i;
               double d = mc.player.getZ() + (double) j;
               SCRATCH.set(Mth.floor(d2), n4, Mth.floor(d));
               if (isReplaceable(SCRATCH)) {
                  continue;
               }
               for (int n3 = -1; n3 <= 1; n3 += 2) {
                  switch (mode) {
                     case 0:
                        // 原 case 0 贯穿到 case 1：水平邻格 + 竖直邻格全加。
                        list.add(new Vec3(d2 + (double) n3, (double) n4, d));
                        list.add(new Vec3(d2, (double) n4, d + (double) n3));
                        list.add(new Vec3(d2, (double) (n4 + n3), d));
                        break;
                     case 1:
                        list.add(new Vec3(d2, (double) (n4 + n3), d));
                        break;
                     case 2:
                        list.add(new Vec3(d2 + (double) n3, (double) n4, d));
                        list.add(new Vec3(d2, (double) n4, d + (double) n3));
                        break;
                     default:
                        break;
                  }
               }
            }
         }
      }
      if (list.isEmpty()) {
         return false;
      }
      HashSet<Long> seen = new HashSet<>(list.size() * 2);
      ArrayList<Vec3> unique = new ArrayList<>(list.size());
      for (Vec3 vec3 : list) {
         long l = Double.doubleToLongBits(vec3.x) ^ Double.doubleToLongBits(vec3.y) * 31L
            ^ Double.doubleToLongBits(vec3.z) * 31L * 31L;
         if (!seen.add(l)) {
            continue;
         }
         unique.add(vec3);
      }
      list.clear();
      list.addAll(unique);
      final double x = mc.player.getX();
      double y2 = mc.player.getY() - 1.0;
      final double z = mc.player.getZ();
      if (!mc.player.onGround() && !jumpKeyDown() && !fastScaffold.canFastScaffold()) {
         y2 -= 1.0;
      }
      final double fy = y2;
      Comparator<Vec3> comparator = Comparator.comparingDouble(p -> distanceSq(x, fy, z, p));
      if (mc.player.tickCount - startTick <= 3) {
         double yaw = Math.toRadians(mc.player.getYRot());
         final double dirX = -Math.sin(yaw);
         final double dirZ = Math.cos(yaw);
         comparator = comparator.thenComparingDouble(p -> behind(x, z, dirX, dirZ, p));
      }
      list.sort(comparator);
      return true;
   }

   /** 原 {@code firstPlaceable(List, BlockPos)}。 */
   private static BlockPos firstPlaceable(List<Vec3> list, BlockPos last) {
      for (Vec3 vec3 : list) {
         SCRATCH.set(Mth.floor(vec3.x), Mth.floor(vec3.y), Mth.floor(vec3.z));
         if (!isReplaceable(SCRATCH) || skipTargets.contains(SCRATCH) || faceFor(SCRATCH, last) == null) {
            continue;
         }
         return SCRATCH.immutable();
      }
      return null;
   }

   // ===== 旋转（原 rotations(f, f2)）=====

   private static float[] computeRotations(float f, float f2) {
      if (!active || rotation == RavenRotation.None) {
         return null;
      }
      long l = sincePlace();
      float yaw;
      float pitch;
      if (rotation == RavenRotation.Offset) {
         float f6 = (float) inputAngleSigned();
         float f7 = mc.player.getYRot() + f6;
         float f8 = (f7 % 360.0F + 360.0F) % 360.0F;
         float f9 = f8 % 90.0F;
         float f10;
         if (!(f9 >= 80.0F) && !(f9 < 10.0F)) {
            f10 = f9 >= 10.0F && f9 < 45.0F ? 45.0F : -45.0F;
         } else {
            f10 = -45.0F;
         }
         if (!mc.player.onGround() && rotation.groundSide != 0.0F) {
            f10 = rotation.groundSide;
         } else {
            rotation.groundSide = f10;
         }
         if (f10 != rotation.side) {
            rotation.side = f10;
            rotation.sideJitter = (float) ((double) Math.signum(f10) * randomBetween(0.02, 0.08));
         }
         aimYaw = movementAngle() + (f10 + rotation.sideJitter);
      }
      boolean jumpRotation = false;
      if (legitTicks <= 0) {
         if (fastScaffold == RavenFastScaffold.Float_A && fastScaffold.ticks == 1 && mc.player.tickCount == enableTick) {
            jumpRotation = true;
         }
      } else {
         --legitTicks;
         jumpRotation = true;
      }
      if (jumpRotation) {
         float f7 = -180.0F;
         float f8 = aimPitch == 100.0F ? mc.player.getXRot() : aimPitch;
         if (legitMotion()) {
            if (legitTicks == 4) {
               if ((double) (mc.player.getYRot() - lastYaw()) < -0.7) {
                  f7 = -f7;
               }
               legitYaw = f7;
               --delay;
               jumpRotation = false;
            } else if (legitTicks == 3) {
               if (legitYaw > 0.0F) {
                  f7 = -f7;
               }
               if (rotation == RavenRotation.Smooth) {
                  legitTicks = Math.min(legitTicks, 1);
                  if (delay > legitTicks) {
                     delay = legitTicks;
                  }
                  smoothSnap = true;
               }
               f8 = randomFloat(20.0F, 25.0F);
            } else if (legitTicks == 2) {
               legitYaw += randomFloat(105.0F, 120.0F) * -Math.signum(legitYaw);
               f7 = legitYaw;
               f8 = randomFloat(40.0F, 45.0F);
            } else if (legitTicks == 1) {
               legitYaw += randomFloat(33.0F, 35.0F) * -Math.signum(legitYaw);
               f7 = legitYaw;
               if (aimPitch == 100.0F || rotation == RavenRotation.Simple) {
                  f8 = randomFloat(50.0F, 55.0F);
               }
            } else if (legitTicks == 0) {
               legitYaw += randomFloat(29.0F, 33.0F) * -Math.signum(legitYaw);
               f7 = legitYaw;
               if (aimPitch == 100.0F || rotation == RavenRotation.Simple) {
                  f8 = randomFloat(65.0F, 70.0F);
               }
            }
         }
         if (rotation == RavenRotation.Offset && rotation.side > 0.0F) {
            f7 = -f7;
         }
         if (jumpRotation) {
            return fixSensitivity(movementAngle() + f7 + randomOffset(), f8, f, f2);
         }
      }
      if (rotation == RavenRotation.Smooth && lastPlaced != null && groundTicks <= 3) {
         yaw = aimYaw;
         pitch = aimPitch;
         float f7 = smoothLimit;
         if (smoothSnap) {
            smoothSnap = false;
            f7 = 81.0F;
            f7 += randomFloat(-2.0F, 2.0F);
         }
         float f8 = Mth.wrapDegrees(yaw - f);
         if (Math.abs(f8) > f7) {
            yaw = f + (f8 > 0.0F ? f7 : -f7);
         }
         return fixSensitivity(yaw, pitch, f, f2);
      }
      if (aimPitch != 100.0F && l < holdTime()) {
         yaw = aimYaw;
         pitch = aimPitch;
         if (l > 5L && isMoving() && Math.random() > 0.3) {
            yaw = (float) ((double) yaw + randomBetween(0.05, 0.5) * (Math.random() < 0.5 ? 1 : -1));
            pitch += randomOffset();
         }
         float[] r = fixSensitivity(yaw, pitch, f, f2);
         yaw = r[0];
         pitch = r[1];
      } else {
         if (aimPitch != 100.0F) {
            aimPitch = 100.0F;
         }
         int n = mc.player.tickCount - startTick;
         float f8 = !safeWalkActive() ? movementAngle() : mc.player.getYRot();
         float f9 = rotation != RavenRotation.Simple ? restPitch : 82.5F;
         f8 += (float) yawOffset;
         f9 += randomOffset();
         if (n <= 2 && !mc.player.onGround() && mc.player.tickCount - jumpTick > 3) {
            BlockPos target = search(null);
            if (target != null) {
               Direction facing = faceFor(target, null);
               if (facing != null && facing != Direction.UP) {
                  BlockPos against = target.relative(facing.getOpposite());
                  float[] r = searchBlockRotation(against, facing, -170.0F, precision, f, safeWalkActive());
                  if (r != null) {
                     f8 = r[0];
                     f9 = r[1];
                  }
               }
            }
         } else if (rotation == RavenRotation.Offset) {
            f8 = aimYaw;
         }
         yaw = f8;
         pitch = f9;
         if (n <= 2) {
            float f10 = n != 0 ? (n != 2 ? 0.8F : 0.55F) : 0.3F;
            f10 = (float) ((double) f10 + randomBetween(-0.02, 0.02));
            yaw = f + f10 * (f8 - f);
            pitch = f2 + f10 * (f9 - f2);
            if (Math.abs(yaw - f8) < 5.0F) {
               delay = 0;
            }
         }
         float[] r = fixSensitivity(yaw, pitch, f, f2);
         yaw = r[0];
         if (yaw != f) {
            pitch = r[1];
            yawOffset = randomOffset();
         } else {
            pitch = f2;
         }
      }
      return new float[]{yaw, pitch};
   }

   // ===== FastScaffold 状态机（原 fastScaffoldTick）=====

   private static void fastScaffoldTick() {
      // 5c1c76f：GLFW 物理右键（MouseHandler 的布尔量会被其它模块取消右键的事件冻结）。
      rightHeld = physicalRightMouseDown();
      fastScaffold = rightHeld ? fastSetting(self.fastScaffoldRmbMode) : fastSetting(self.fastScaffoldMode);
      boolean moving = isMoving();
      boolean groundMoving = mc.player.onGround() && moving;
      boolean can = fastScaffold.canFastScaffold();
      boolean sprintForward = fastScaffold.sprint && direction().forward();
      boolean applied = false;
      if (fastScaffold == lastFastScaffold) {
         if (!can) {
            if (fastEnabled) {
               fastEnabled = false;
               fastScaffold.onDisable(false);
            }
         } else if (!fastEnabled) {
            fastEnabled = true;
            fastScaffold.onEnable();
         }
      } else {
         if (fastEnabled) {
            lastFastScaffold.onDisable(false);
         }
         if (can) {
            fastScaffold.onEnable();
         }
         fastEnabled = can;
         lastFastScaffold = fastScaffold;
      }
      double d;
      if (!can) {
         if (!towerActive() && legitTicks > 0 && mc.player.onGround()) {
            delay = 0;
            legitTicks = 0;
         }
      } else {
         boolean newY;
         double speed;
         switch (fastScaffold) {
            case Constant_A:
               if (groundMoving) {
                  d = 0.153 + perSpeedLevel(0.034);
                  if (speedLevel() == 0 && isDiagonal()) {
                     d *= 0.87;
                  }
                  strafe(d);
               }
               break;
            case Constant_B:
               if (groundMoving) {
                  strafe(0.181);
               }
               break;
            case Jump_A:
            case Jump_B:
            case Jump_C:
            case Jump_D:
               if (!groundMoving) {
                  if (moving && self.jumpFacingForward.get() && mc.player.getDeltaMovement().y < 0.0) {
                     d = Math.floor(mc.player.getY());
                     if (d - 2.0 == (double) keptY && mc.player.getY() + mc.player.getDeltaMovement().y < d) {
                        legitTicks = !legitMotion() ? 1 : 5;
                     }
                  }
                  break;
               }
               if (fastScaffold.state != 2) {
                  newY = false;
                  if (mc.player.tickCount - fastScaffold.ticks > 10) {
                     keptY = (int) Math.floor(mc.player.getY()) - 1;
                     newY = true;
                  }
                  if ((self.jumpFacingForward.get()
                     || RavenFastScaffold.Float_A.state == 1 || RavenFastScaffold.Float_B.state == 1) && newY) {
                     if (self.jumpFacingForward.get()) {
                        legitTicks = !legitMotion() ? 1 : 5;
                     }
                     fastScaffold.state = 1;
                  }
                  if (fastScaffold.state == 0) {
                     if (fastScaffold != RavenFastScaffold.Jump_A) {
                        speed = !newY ? 0.545 : 0.4;
                        if (sprintForward) {
                           speed = !newY ? 0.3 : 0.25;
                        }
                     } else {
                        speed = !isDiagonal() ? 0.53 : 0.37;
                     }
                     jumpWith(speed);
                  }
               } else {
                  fastScaffold.state = 0;
               }
               multiplyMotion(0.95, false);
               break;
            case Keep_Y_A:
            case Keep_Y_B:
               if (!groundMoving) {
                  if (moving && self.jumpFacingForward.get() && mc.player.getDeltaMovement().y < 0.0) {
                     d = Math.floor(mc.player.getY());
                     if (d - 1.0 == (double) keptY && mc.player.getY() + mc.player.getDeltaMovement().y < d) {
                        legitTicks = !legitMotion() ? 1 : 5;
                     }
                  }
               } else {
                  if (fastScaffold.state != 2) {
                     newY = false;
                     if (mc.player.tickCount - fastScaffold.ticks > 10) {
                        keptY = (int) Math.floor(mc.player.getY()) - 1;
                        newY = true;
                     }
                     if ((self.jumpFacingForward.get()
                        || RavenFastScaffold.Float_A.state == 1 || RavenFastScaffold.Float_B.state == 1) && newY) {
                        if (self.jumpFacingForward.get() && legitTicks == 0) {
                           legitTicks = !legitMotion() ? 1 : 5;
                        }
                        fastScaffold.state = 1;
                        multiplyMotion(speedLevel() <= 0 ? 0.8 : 0.4, false);
                     }
                     if (fastScaffold.state == 0) {
                        speed = !newY ? 0.545 : 0.54;
                        if (sprintForward) {
                           speed = !newY ? 0.3 : 0.25;
                        }
                        jumpWith(speed);
                     }
                  } else {
                     fastScaffold.state = 0;
                  }
                  multiplyMotion(0.95, false);
               }
               break;
            default:
               break;
         }
         if (!self.grimSafe.get() && !mc.player.onGround() && (fastScaffold == RavenFastScaffold.Jump_D
            || fastScaffold == RavenFastScaffold.Keep_Y_B) && motionYDecimals() == 30) {
            Vec3 v = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(v.x, v.y - 0.14, v.z);
         }
         if (groundMoving) {
            d = dbl(self.fastScaffoldMotion);
            if (!legitMotion() && direction().diagonal()) {
               d -= 0.02;
            }
            multiplyMotion(d, true);
            applied = true;
         }
      }
      if (!applied && groundMoving) {
         d = dbl(self.motion);
         if (!legitMotion()) {
            if (self.slowSpeedPotion.get()) {
               d -= perSpeedLevel(0.17);
            }
            if (direction().diagonal()) {
               d -= 0.02;
            }
            if (mc.player.tickCount - startTick <= 2) {
               d -= 0.05;
            }
         }
         multiplyMotion(d, true);
      }
   }
   /** 原 {@code preMotion(MotionEvent)}（位置包发出前调整运动）。 */
   private static void onPreMotion() {
      boolean floatWasSet = RavenFastScaffold.Float_A.state == 1 || RavenFastScaffold.Float_B.state == 1;
      RavenFastScaffold.Float_A.state = 0;
      RavenFastScaffold.Float_B.state = 0;
      if (!fastScaffold.canFastScaffold()) {
         return;
      }
      if (fastScaffold == RavenFastScaffold.Float_A) {
         if (mc.player.getY() % 1.0 == 0.0 && isFallMotion()) {
            fastScaffold.state = 1;
            if (isMoving() && !mc.player.isShiftKeyDown()) {
               double d = fastScaffold.sprint ? 0.2 + perSpeedLevel(isDiagonal() ? 0.035 : 0.043)
                  : 0.23 + perSpeedLevel(isDiagonal() ? 0.042 : 0.05);
               if (speedLevel() == 0 && isDiagonal()) {
                  d *= 0.87;
               }
               strafe(d);
               if (!fastScaffold.sprint) {
                  mc.player.setSprinting(true);
               }
            }
         }
      } else if (fastScaffold == RavenFastScaffold.Float_B) {
         if (mc.player.getY() % 1.0 == 0.0 && isFallMotion() && isMoving() && !mc.player.isShiftKeyDown()) {
            double d;
            if (!floatWasSet && (isDiagonal() || !isAirBelow())) {
               fastScaffold.state = 1;
               d = 0.153;
            } else {
               d = 0.245 + perSpeedLevel(0.025);
            }
            strafe(d);
         }
      } else if ((fastScaffold.jump || fastScaffold.keepY) && mc.player.onGround()
         && (self.jumpFacingForward.get() || floatWasSet)) {
         if (fastScaffold.state == 1) {
            fastScaffold.state = 2;
            double d = fastScaffold.sprint && direction().forward() ? 0.25 : (fastScaffold.keepY ? 0.54 : 0.4);
            jumpWith(d);
         }
         delay = legitTicks;
      }
   }

   /** 原 {@code postPlayerInput()}（onPostPlayerInputAlways）。 */
   private static void postPlayerInput() {
      if (sneakQueued && sincePlace() > 90L) {
         sneakQueued = false;
         setSneak(true);
      }
      if (jumpState == 1) {
         if (jumpKeyDown()) {
            // eps：setJump(false) 只是不注入（不会压掉玩家自己的跳跃键），照搬。
            setJump(false);
            jumpState = 2;
         } else {
            jumpState = 0;
         }
      } else if (jumpState == 2) {
         setJump(true);
         jumpState = 0;
      }
      if (fastScaffold == RavenFastScaffold.Float_A || fastScaffold == RavenFastScaffold.Float_B) {
         if (!fastScaffold.canFastScaffold() && fastScaffold.state == 1) {
            fastScaffold.state = 0;
         }
      } else if ((fastScaffold.jump || fastScaffold.keepY) && legitMotion()
         && fastScaffold.canFastScaffold() && mc.player.onGround() && fastScaffold.state == 0) {
         setJump(true);
      }
   }

   /** 原 {@code stopOnEdge()}（由 {@link #onSafeWalk} 接线）。 */
   public static boolean stopOnEdge() {
      if (active) {
         if (self.safeWalk.get()) {
            if (fastScaffold.jump || fastScaffold.keepY) {
               return !fastScaffold.canFastScaffold();
            }
            return true;
         }
         if ((fastScaffold == RavenFastScaffold.Float_A || fastScaffold == RavenFastScaffold.Float_B)
            && fastScaffold.canFastScaffold()) {
            return true;
         }
      }
      return false;
   }
   // ===== 放置辅助（原 faceFor / afterPlace / placeExtra / canPlaceAgainst / aim）=====

   /** 原 {@code faceFor(BlockPos, BlockPos)}。 */
   private static Direction faceFor(BlockPos pos, BlockPos only) {
      BlockPos down = pos.below();
      if (canPlaceAgainst(down) && (only == null || down.equals(only))) {
         return Direction.UP;
      }
      double d = mc.player.getX() - ((double) pos.getX() + 0.5);
      double d2 = mc.player.getZ() - ((double) pos.getZ() + 0.5);
      Direction facing = Math.abs(d) > Math.abs(d2) ? (d > 0.0 ? Direction.EAST : Direction.WEST)
         : (d2 > 0.0 ? Direction.SOUTH : Direction.NORTH);
      BlockPos toward = pos.relative(facing);
      if (canPlaceAgainst(toward) && (only == null || toward.equals(only))) {
         return facing.getOpposite();
      }
      for (Direction side : SIDES) {
         if (side == facing) {
            continue;
         }
         BlockPos other = pos.relative(side);
         if (!canPlaceAgainst(other)) {
            continue;
         }
         if (only != null && !other.equals(only)) {
            continue;
         }
         return side.getOpposite();
      }
      return null;
   }

   /** 原 {@code canPlaceAgainst(BlockPos)}。 */
   private static boolean canPlaceAgainst(BlockPos pos) {
      if (!placed.isEmpty() && !placed.containsKey(pos) && sincePlace() < 250L) {
         boolean near = false;
         for (Map.Entry<BlockPos, Long> entry : placed.entrySet()) {
            if (mc.player.distanceToSqr(Vec3.atCenterOf(entry.getKey())) < 12.0) {
               near = true;
               break;
            }
         }
         if (near) {
            return false;
         }
      }
      BlockState state = mc.level.getBlockState(pos);
      return !isReplaceable(pos) && !isInteractable(state);
   }
   /** 原 {@code afterPlace(BlockPos, ItemStack)}。 */
   private static void afterPlace(BlockPos pos, ItemStack itemStack) {
      if (fastScaffold == RavenFastScaffold.Side && fastScaffold.canFastScaffold()
         && (fastScaffold.ticks == -1 || ++fastScaffold.ticks == 2 || fastScaffold.ticks >= 5)) {
         if (fastScaffold.ticks >= 5) {
            fastScaffold.ticks = 0;
         }
         double cx = (double) pos.getX() + 0.5;
         double cz = (double) pos.getZ() + 0.5;
         Direction facing = null;
         switch (mc.player.getDirection()) {
            case NORTH:
            case SOUTH:
               facing = mc.player.getX() > cx ? Direction.EAST : Direction.WEST;
               break;
            case WEST:
            case EAST:
               facing = mc.player.getZ() > cz ? Direction.SOUTH : Direction.NORTH;
               break;
            default:
               break;
         }
         if (facing != null) {
            Vec3 vec3 = hitVec(pos, facing);
            BlockHitResult hit = new BlockHitResult(vec3, facing, pos, false);
            if (isReplaceable(hit.getBlockPos().relative(hit.getDirection()))) {
               // 追加放置用它自己的命中点算朝向（不是主放置的 aimYaw/aimPitch）。
               float[] look = calculate(vec3);
               sendRotationNow(look[0], look[1]);
               if (placeAt(hit, itemStack)) {
                  placedAt = System.currentTimeMillis();
                  // 743406b：按实际落块位置记账。
                  placed.put(pos.relative(facing), placedAt);
                  if (fastScaffold.ticks == -1) {
                     fastScaffold.ticks = 0;
                  }
                  return;
               }
            }
         }
         fastScaffold.ticks = -1;
      }
      if (multiPlace != RavenMultiPlace.Disabled && itemStack.getCount() > 0
         && (towerActive() || fastScaffold.canFastScaffold()) && placeExtra(itemStack)
         && multiPlace == RavenMultiPlace.Extra2 && itemStack.getCount() > 0) {
         placeExtra(itemStack);
      }
   }

   /** 原 {@code placeExtra(ItemStack)}。 */
   private static boolean placeExtra(ItemStack itemStack) {
      BlockPos target = search(lastPlaced);
      if (target == null) {
         return false;
      }
      Direction facing = faceFor(target, lastPlaced);
      if (facing == null) {
         return false;
      }
      BlockPos against = target.relative(facing.getOpposite());
      float[] r = searchBlockRotation(against, facing, -170.0F, precision, lastYaw(), safeWalkActive());
      if (r == null) {
         return false;
      }
      BlockHitResult hit = raycastAnyFace(against, r[0], r[1]);
      if (hit == null) {
         return false;
      }
      // 743406b：用解算出的 facing 落块（与 lastPlaced/placed 同源）。
      if (self.grimSafe.get()) {
         // 同一 tick 只有一个转头：本 tick 已定的转头也射得中才追加放
         BlockHitResult same = raycastAnyFace(against, lastSentYaw, lastSentPitch);
         if (same == null || !grimPlaceOk(against)) {
            return false;
         }
         hit = same;
      } else {
         sendRotationNow(r[0], r[1]);
      }
      if (!placeAtBlock(against, facing, faceConsistentLocation(against, facing, hit), itemStack)) {
         return false;
      }
      lastPlaced = target;
      placedAt = System.currentTimeMillis();
      placed.put(target, placedAt);
      return true;
   }
   /** 原 {@code aim(BlockPos, EnumFacing, float, float)}。 */
   private static BlockHitResult aim(BlockPos pos, Direction facing, float offset, float lastYaw) {
      float[] r = searchBlockRotation(pos, facing, offset, precision, lastYaw, safeWalkActive());
      if (r == null) {
         return null;
      }
      aimYaw = r[0];
      aimPitch = r[1];
      if (rotation == RavenRotation.Smooth && lastPlaced != null && groundTicks <= 3) {
         smoothLimit = 35.0F + (float) (1.0 * Math.random());
         smoothAt = System.currentTimeMillis();
         float f3 = Mth.wrapDegrees(aimYaw - lastYaw);
         if (Math.abs(f3) > smoothLimit) {
            return null;
         }
      }
      // 参考此处 facing = null（任意面）。
      return raycastAnyFace(pos, aimYaw, aimPitch);
   }

   /** 每刻最多一次的放置前旋转包。 */
   private static void sendPlacementRotation(float yaw, float pitch) {
      if (mc.player == null || mc.getConnection() == null) {
         return;
      }
      if (mc.player.tickCount == lastRotationPacketTick) {
         return;
      }
      if (self.grimSafe.get()) {
         // 不另发转头包：交给本 tick 的移动包（Grim post-flying 用的就是它），本 tick commitScriptedRotation 不再覆盖
         lastRotationPacketTick = mc.player.tickCount;
         // GCD：Simple 的 movementAngle±10 / pitch 82.5 是整数角，差值落在 0.1/0.25 整数倍上会被 ACA PerfectRotation 踢
         float[] rot = fixSensitivity(yaw, Mth.clamp(pitch, -90.0F, 90.0F), lastSentYaw, lastSentPitch);
         RotationUtil.setRotation(rot, correction(), 1, false);
         lastSentYaw = rot[0];
         lastSentPitch = rot[1];
         return;
      }
      sendRotationNow(yaw, pitch);
   }

   private static void acaOnPlaced(BlockPos against, Direction facing) {
      if (!self.grimSafe.get() || !facing.getAxis().isHorizontal()) {
         return;
      }
      BlockPos placedPos = against.relative(facing);
      int around = 0;
      for (Direction dir : Direction.values()) {
         BlockPos n = placedPos.relative(dir);
         if (!mc.level.getBlockState(n).isAir() && mc.level.getFluidState(n).isEmpty()) {
            around++;
         }
      }
      if (around != 1) {
         return;
      }
      long now = System.currentTimeMillis();
      Direction face = facing.getOpposite();
      if (acaLast == null || !acaLast.equals(against) || acaBatch == 0) {
         acaBatch = 1;
         acaBatchStart = now;
         acaExpected = 0.0;
         acaPace = 0;
      } else {
         boolean orthogonal = acaLastFace != null && acaLastFace != face && acaLastFace != face.getOpposite();
         acaExpected += orthogonal ? 138.0 : 238.0;
         double ahead = acaExpected * 1.05 + 15.0 - (now - acaBatchStart);
         acaPace = ahead > 0.0 ? Math.min(4, (int) Math.ceil(ahead / 35.0)) : 0;
         if (++acaBatch >= 6) {
            acaBatch = 0;
         }
      }
      acaLast = placedPos;
      acaLastFace = face;
   }

   /** Grim Safe：本 tick 要发的转头从服务端已知位置射得中这一块，Grim 才不会取消放置。 */
   private static boolean grimPlaceOk(BlockPos against) {
      if (!self.grimSafe.get()) {
         return true;
      }
      return GrimPlaceComponent.postFlyingHits(against, lastSentYaw, lastSentPitch) && GrimPlaceComponent.preFlyingOk(against);
   }

   /**
    * 强制发一次旋转包（eps {@code connection.send(new Rot(...))}）。
    * 走 NoEvent：RotationUtil 的出包钩子会把任何移动包的角改写成当前托管角（上一刻的），那样等于没发。
    * 发出后 RotationUtil.serverRotation 随之更新，本刻 sendPosition 若角度相同不会重复发（AimDuplicateLook）。
    */
   private static void sendRotationNow(float yaw, float pitch) {
      if (mc.player == null || mc.getConnection() == null) {
         return;
      }
      lastRotationPacketTick = mc.player.tickCount;
      PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Rot(yaw, pitch, mc.player.onGround(), mc.player.horizontalCollision));
   }

   /** 原 {@code holdTime()}。 */
   private static long holdTime() {
      if (!safeWalkActive()) {
         if (mc.player.isSprinting()) {
            return 710L;
         }
         if (!isMoving()) {
            return 460L;
         }
      }
      return 110L;
   }

   /** 原 {@code stop()}。托管角不必手动释放：本刻不提交 ⇒ keepLength 到期，本刻 UpdateEvent 即复位。 */
   private static void stop() {
      if (active) {
         stoppedAt = System.currentTimeMillis();
         rotation.onDisable();
         if (fastEnabled) {
            fastScaffold.onDisable(true);
            fastEnabled = false;
         }
         towerStop();
         sneakQueued = false;
         smoothSnap = false;
         rightHeld = false;
         active = false;
         jumpState = 1;
         if (mc.player.onGround() && rotation != RavenRotation.Offset) {
            multiplyMotion(0.75, false);
         }
      }
      jumpInput = false;
      sneakInput = false;
      keptY = -1;
      lastPlaced = null;
      aimPitch = 100.0F;
   }

   /** 原 {@code pauseForKillAura()}（eps 无联动，恒 true）。 */
   public static boolean pauseForKillAura() {
      return true;
   }

   /** 原 {@code resetKeepY()}。 */
   public static void resetKeepY() {
      keptY = -1;
   }
   // ===== 旋转求解（原 RotationUtils.searchBlockRotation 等）=====

   /**
    * 原 {@code RotationUtils.searchBlockRotation}：在 {@code [base+offset, base+170°]} 按精度扫 yaw、每个 yaw 自上而下扫 pitch，
    * 取打到 pos 指定面、命中点不贴边、yaw 离基准最近的那组角。
    */
   private static float[] searchBlockRotation(BlockPos pos, Direction facing, float offset, RavenPrecision precision,
                                              float lastYaw, boolean playerYaw) {
      float bestYaw = 0.0F;
      float bestPitch = 0.0F;
      float base = playerYaw ? mc.player.getYRot() : (mc.player.onGround() ? movementAngle() : lastYaw);
      double reach = mc.player.blockInteractionRange();
      // 防滑：移动修正把走路方向吸到托管 yaw 的 8 个方向之一，yaw 和"正后方"差几度就会一路斜着滑出桥。
      // 先试与移动方向成 45° 整数倍的 yaw（只扫 pitch），能打中就用它（走路方向不偏）。
      if (self.movementFix.get() && isMoving() && !playerYaw) {
         float back = movementAngle();
         for (int k : new int[]{0, -1, 1, -2, 2}) {
            float y = back + k * 45.0F;
            if (Math.abs(Mth.wrapDegrees(y - base)) > 100.0F) {
               continue;
            }
            for (float pitch = 90.0F; pitch > 30.0F; pitch -= precision.offsetPitch(pitch)) {
               float p = Mth.clamp((float) ((double) pitch + (Math.random() - 0.5) * 0.5), -90.0F, 90.0F);
               // 整 45° 的 yaw（如 180.0）和视角 yaw 之差正好是 0.1/0.25 的整数倍，ACA PerfectRotation 会踢；
               // 加点抖动再按上次发出的角做 GCD（移动修正吸附 8 方向，几分之一度不影响走向）。
               float[] r = fixSensitivity(y + (float) ((Math.random() - 0.5) * 0.6), p, lastSentYaw, lastSentPitch);
               if (validAim(pos, facing, r[0], r[1], reach)) {
                  return r;
               }
            }
         }
      }
      float from = base + offset;
      float to = base + 170.0F;
      float best = 360.0F;
      for (float yaw = from; yaw <= to; yaw += precision.offsetYaw) {
         float y = (float) ((double) yaw + (Math.random() - 0.5));
         for (float pitch = 90.0F; pitch > 30.0F; pitch -= precision.offsetPitch(pitch)) {
            float p = Mth.clamp((float) ((double) pitch + (Math.random() - 0.5)), -90.0F, 90.0F);
            if (!validAim(pos, facing, y, p, reach)) {
               continue;
            }
            float diff = Math.abs(base - y);
            if (diff < best) {
               best = diff;
               bestYaw = y;
               bestPitch = p;
            }
         }
      }
      if (best == 360.0F) {
         return null;
      }
      if (playerYaw && best > 70.0F) {
         return null;
      }
      return new float[]{bestYaw, bestPitch};
   }

   /**
    * One candidate aim: the client ray hits {@code pos} on {@code facing} away from the face edges, and with Grim Safe on
    * the same rotation also passes Grim's post-flying RotationPlace ray from the server-side eye. Without the second
    * check the search returned the steepest pitch first, which only grazes the bottom edge of the face; the Grim gate
    * then refused that placement for several ticks in a row and the player walked off the bridge (diagonal falls).
    */
   private static boolean validAim(BlockPos pos, Direction facing, float yaw, float pitch, double reach) {
      BlockHitResult hit = raycastFree(yaw, pitch, reach);
      if (hit == null || hit.getDirection() != facing || !hit.getBlockPos().equals(pos)) {
         return false;
      }
      Vec3 v = hit.getLocation();
      BlockPos hp = hit.getBlockPos();
      if (!awayFromEdge((float) (v.y - (double) hp.getY()))
         || !awayFromEdge((float) (v.x - (double) hp.getX()))
         || !awayFromEdge((float) (v.z - (double) hp.getZ()))) {
         return false;
      }
      return !self.grimSafe.get() || GrimPlaceComponent.postFlyingHits(pos, yaw, pitch);
   }

   private static boolean awayFromEdge(float f) {
      return f == 0.0F || f == 1.0F || (f > 0.06 && f < 0.94);
   }

   private static BlockHitResult raycastFree(float yaw, float pitch, double reach) {
      Vec3 eye = mc.player.getEyePosition();
      Vec3 dir = Vec3.directionFromRotation(pitch, yaw);
      Vec3 end = eye.add(dir.x * reach, dir.y * reach, dir.z * reach);
      HitResult hit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
      return hit != null && hit.getType() == HitResult.Type.BLOCK ? (BlockHitResult) hit : null;
   }

   /** 射线必须命中指定方块（任意面），对应参考 {@code rayTraceBlock(pos, null, reach, yaw, pitch)}。 */
   private static BlockHitResult raycastAnyFace(BlockPos pos, float yaw, float pitch) {
      if (pos == null) {
         return null;
      }
      BlockHitResult hit = raycastFree(yaw, pitch, mc.player.blockInteractionRange());
      if (hit == null || !hit.getBlockPos().equals(pos)) {
         return null;
      }
      return hit;
   }

   /** eps {@code RotationUtils.calculate(Vec3)}：眼睛 → 目标点。 */
   private static float[] calculate(Vec3 to) {
      Vec3 diff = to.subtract(mc.player.getEyePosition());
      double distance = Math.hypot(diff.x, diff.z);
      float yaw = Mth.wrapDegrees((float) Math.toDegrees(Mth.atan2(diff.z, diff.x)) - 90.0F);
      float pitch = (float) -Math.toDegrees(Mth.atan2(diff.y, distance));
      return new float[]{yaw, pitch};
   }
   // ===== 运动注入（原 PlayerUtils / MoveUtils）=====

   private static void multiplyMotion(double d, boolean always) {
      if (self.grimSafe.get() || !always && legitMotion()) {
         return;
      }
      Vec3 v = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(v.x * d, v.y, v.z * d);
   }

   private static void strafe(double speed) {
      if (self.grimSafe.get()) {
         return;
      }
      strafeRaw(speed);
   }

   /** MoveUtils.strafe 本体（不看 Grim Safe；Tower 非 Vanilla 模式本来就是改速度的）。 */
   private static void strafeRaw(double speed) {
      if (speed == 0.0) {
         Vec3 v = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(0.0, v.y, 0.0);
         return;
      }
      float yaw = movementYaw();
      double rad = Math.toRadians(yaw);
      Vec3 v = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(-Math.sin(rad) * speed, v.y, Math.cos(rad) * speed);
   }

   /** 原 {@code PlayerUtils.jump()}：直接写 motionY = 0.42（eps 同样不走跳跃键）。 */
   private static void jump() {
      if (self.grimSafe.get()) {
         // 原版起跳：本 tick（或下一 tick）的输入带跳跃键
         if (mc.player.onGround()) {
            jumpInput = true;
         }
         return;
      }
      Vec3 v = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(v.x, 0.42, v.z);
   }

   private static void jumpWith(double d) {
      if (legitMotion()) {
         return;
      }
      strafe(boosted(d));
      jump();
   }

   private static double boosted(double d) {
      d += speedBonus();
      d += 1.0E-4 * Math.random();
      return d;
   }

   private static double speedBonus() {
      int n = speedLevel();
      return switch (n) {
         case 0 -> 0.0;
         case 1 -> 0.05;
         case 2 -> dbl(self.speedBoost) / 10.0;
         default -> 0.06 * (double) n;
      };
   }

   private static void setJump(boolean jump) {
      jumpInput = jump;
   }

   private static void setSneak(boolean sneak) {
      sneakInput = sneak;
   }

   // ===== 输入/状态读取 =====

   /**
    * 玩家想不想走（按键意图）。原版读处理后的 movementInput，但这里 Grim Safe 的 ACA 限速会把某一 tick 的输入清零，
    * 读处理后的输入 = 那一 tick "没在走" → Keep Y / Fast Scaffold 被关、keptY 清掉 → 下一块往头顶上放（斜搭抬高一格后掉下去）。
    */
   private static boolean isMoving() {
      return forwardInput() != 0.0F || strafeInput() != 0.0F;
   }

   private static boolean jumpKeyDown() {
      return mc.options.keyJump.isDown();
   }

   /** 原始按键（不读被移动修正重算过的输入，避免托管角 → 输入 → 托管角的正反馈）。 */
   private static float forwardInput() {
      float f = 0.0F;
      if (mc.options.keyUp.isDown()) {
         f += 1.0F;
      }
      if (mc.options.keyDown.isDown()) {
         f -= 1.0F;
      }
      return f;
   }

   private static float strafeInput() {
      float f = 0.0F;
      if (mc.options.keyLeft.isDown()) {
         f += 1.0F;
      }
      if (mc.options.keyRight.isDown()) {
         f -= 1.0F;
      }
      return f;
   }

   private static double inputAngleSigned() {
      double d = Math.toDegrees(Math.atan2(-strafeInput(), forwardInput()));
      return d == 0.0 ? 0.0 : d;
   }

   private static float movementAngle() {
      double d = Math.toDegrees(Math.atan2(strafeInput(), -forwardInput()));
      d = (d + 360.0) % 360.0;
      return mc.player.getYRot() + (float) d;
   }
   /** 原 {@code RotationManager.movementYaw()}：处理后的输入方向合入视角 yaw。 */
   private static float movementYaw() {
      float yaw = mc.player.getYRot();
      var mv = mc.player.input.getMoveVector();
      float forward = mv.y;
      float strafe = mv.x;
      float f4 = 1.0F;
      if (forward < 0.0F) {
         yaw += 180.0F;
         f4 = -0.5F;
      } else if (forward > 0.0F) {
         f4 = 0.5F;
      }
      if (strafe > 0.0F) {
         yaw -= 90.0F * f4;
      } else if (strafe < 0.0F) {
         yaw += 90.0F * f4;
      }
      return yaw;
   }

   private record MoveDirection(boolean forward, boolean diagonal) {
   }

   private static MoveDirection direction() {
      float forward = forwardInput();
      float strafe = strafeInput();
      return new MoveDirection(forward > 0.0F && strafe == 0.0F, forward != 0.0F && strafe != 0.0F);
   }

   /** NeoRaven PlayerUtils.isDiagonal：斜按键，或视角本身斜着（yaw % 90 在 10..80）。 */
   private static boolean isDiagonal() {
      float f = Math.abs(mc.player.getYRot() % 90.0F);
      return f > 10.0F && f < 80.0F || direction().diagonal();
   }

   private static int speedLevel() {
      return potionLevel(MobEffects.SPEED);
   }

   private static int potionLevel(net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect) {
      var inst = mc.player.getEffect(effect);
      return inst == null ? 0 : inst.getAmplifier() + 1;
   }

   private static double perSpeedLevel(double d) {
      return (double) speedLevel() * d;
   }

   private static double speed() {
      Vec3 v = mc.player.getDeltaMovement();
      return Math.sqrt(v.x * v.x + v.z * v.z);
   }

   private static int posYDecimals() {
      return decimals(mc.player.getY());
   }

   private static int motionYDecimals() {
      return (int) Math.round(mc.player.getDeltaMovement().y % 10.0 * 10000.0);
   }

   private static int decimals(double v) {
      return (int) Math.round((v - Math.floor(v)) * 10000.0);
   }

   private static boolean isAirBelow() {
      return mc.level.getBlockState(BlockPos.containing(mc.player.getX(),
         mc.player.getY() - (mc.player.getY() % 1.0 == 0.0 ? 1 : 0), mc.player.getZ())).isAir();
   }

   private static boolean nearEdge(double margin) {
      int x = Mth.floor(mc.player.getX());
      int y = Mth.floor(mc.player.getY() - 0.01);
      int z = Mth.floor(mc.player.getZ());
      BlockPos pos = new BlockPos(x, y, z);
      return mc.level.getBlockState(pos.below()).isAir()
         || mc.level.getBlockState(pos.below().north()).isAir()
         || mc.level.getBlockState(pos.below().south()).isAir()
         || mc.level.getBlockState(pos.below().east()).isAir()
         || mc.level.getBlockState(pos.below().west()).isAir();
   }

   private static boolean isAdventure() {
      return !mc.player.getAbilities().mayBuild;
   }

   private static boolean noUseOrDig() {
      return mc.gui.screen() == null;
   }

   /**
    * NeoRaven {@code SafeWalkModule.scaffoldActive}：Scaffold 是被 SafeWalk 模块（Scaffold 模式）开起来的。
    * 这里没有那个模块，恒 false。旧移植把它接到了 "Raven Safe Walk" 开关上，开关一开转头就改成跟随视角 yaw（不是背身）。
    */
   private static boolean safeWalkActive() {
      return false;
   }

   /** NeoRaven {@code TowerModule.towering}。 */
   private static boolean towerActive() {
      return towering;
   }

   /** 1.8.9 FALL_MOTION 的现代 double 等价区间。 */
   private static final double FALL_MOTION = -0.0784000015258789;

   private static boolean isFallMotion() {
      double vy = mc.player.getDeltaMovement().y;
      return vy > FALL_MOTION - 5.0E-4 && vy < FALL_MOTION + 5.0E-4;
   }

   private static boolean physicalRightMouseDown() {
      return mc.gui.screen() == null
         && org.lwjgl.glfw.GLFW.glfwGetMouseButton(mc.getWindow().handle(),
         org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
   }

   private static float lastYaw() {
      return lastSentYaw;
   }

   private static long sincePlace() {
      return Math.abs(System.currentTimeMillis() - placedAt);
   }
   /** eps {@code RotationUtils.applySensitivityPatch(rot, prev)}（含其 1e-7 级灵敏度抖动）。 */
   private static float[] fixSensitivity(float yaw, float pitch, float lastYaw, float lastPitch) {
      float mouseSensitivity = (float) (mc.options.sensitivity().get() * (1 + Math.random() / 10000000) * 0.6F + 0.2F);
      double multiplier = mouseSensitivity * mouseSensitivity * mouseSensitivity * 8.0F * 0.15D;
      float y = lastYaw + (float) (Math.round((yaw - lastYaw) / multiplier) * multiplier);
      float p = lastPitch + (float) (Math.round((pitch - lastPitch) / multiplier) * multiplier);
      return new float[]{y, Mth.clamp(p, -90.0F, 90.0F)};
   }

   private static float randomOffset() {
      return (float) (Math.random() - 0.5);
   }

   private static float randomFloat(float a, float b) {
      return (float) ((double) a + (double) (b - a) * Math.random());
   }

   private static double randomBetween(double a, double b) {
      return a + (b - a) * Math.random();
   }

   // ===== 方块/几何（原 BlockUtils）=====

   private static boolean isReplaceable(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      return state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty();
   }

   private static boolean isInteractable(BlockState state) {
      var block = state.getBlock();
      return block instanceof LeverBlock || block instanceof ButtonBlock
         || block instanceof DoorBlock || block instanceof TrapDoorBlock
         || block instanceof FenceGateBlock
         || state.hasBlockEntity();
   }

   private static BlockPos below(double d) {
      return BlockPos.containing(mc.player.getX(), mc.player.getY() - d, mc.player.getZ());
   }

   /** 原 {@code BlockUtils.hitVec(pos, facing)}：面上随机点。 */
   private static Vec3 hitVec(BlockPos pos, Direction facing) {
      double lo = 0.1, hi = 0.9, ylo = 0.05, yhi = 0.95;
      double x = (double) pos.getX() + randomBetween(lo, hi);
      double y = (double) pos.getY() + randomBetween(ylo, yhi);
      double z = (double) pos.getZ() + randomBetween(lo, hi);
      return switch (facing) {
         case UP -> new Vec3(x, (double) pos.getY() + 1.0, z);
         case DOWN -> new Vec3(x, (double) pos.getY(), z);
         case NORTH -> new Vec3(x, y, (double) pos.getZ());
         case SOUTH -> new Vec3(x, y, (double) pos.getZ() + 1.0);
         case WEST -> new Vec3((double) pos.getX(), y, z);
         case EAST -> new Vec3((double) pos.getX() + 1.0, y, z);
      };
   }

   private static double distanceSq(double x, double y, double z, Vec3 p) {
      double dx = p.x - x;
      double dy = p.y - y;
      double dz = p.z - z;
      return dx * dx + dy * dy + dz * dz;
   }

   private static double behind(double x, double z, double dirX, double dirZ, Vec3 p) {
      return (x - p.x) * dirX + (z - p.z) * dirZ;
   }

   private static InteractionHand getPlacementHand() {
      if (mc.player == null) {
         return null;
      }
      if (isValidStack(mc.player.getMainHandItem())) {
         return InteractionHand.MAIN_HAND;
      }
      if (isValidStack(mc.player.getOffhandItem())) {
         return InteractionHand.OFF_HAND;
      }
      return null;
   }
   /** 实际放置一次：{@code gameMode.useItemOn} + 挥手（Silent Swing = 只发挥手包）。 */
   private static boolean placeAtBlock(BlockPos pos, Direction face, Vec3 location, ItemStack itemStack) {
      if (pos == null || face == null || location == null) {
         return false;
      }
      InteractionHand hand = getPlacementHand();
      if (hand == null) {
         return false;
      }
      BlockHitResult hit = new BlockHitResult(location, face, pos, false);
      InteractionResult result = mc.gameMode.useItemOn(mc.player, hand, hit);
      if (!result.consumesAction()) {
         return false;
      }
      if (self.silentSwing.get()) {
         PacketUtils.sendPacket(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      } else {
         mc.player.swing(InteractionHand.MAIN_HAND);
      }
      return true;
   }

   /** f4b7614：命中点必须落在要点击的面上，否则用该面中心。 */
   private static Vec3 faceConsistentLocation(BlockPos against, Direction face, BlockHitResult hit) {
      if (hit.getDirection() == face) {
         return hit.getLocation();
      }
      return new Vec3(
         against.getX() + 0.5 + face.getStepX() * 0.5,
         against.getY() + 0.5 + face.getStepY() * 0.5,
         against.getZ() + 0.5 + face.getStepZ() * 0.5);
   }

   /** 原 {@code PlayerUtils.place(hit, stack)}：方块与面都取命中结果自身的。 */
   private static boolean placeAt(BlockHitResult hit, ItemStack itemStack) {
      if (hit == null) {
         return false;
      }
      return placeAtBlock(hit.getBlockPos(), hit.getDirection(), hit.getLocation(), itemStack);
   }

   // ===== Tower（NeoRaven TowerModule 1:1，由 "Raven Tower" 驱动）=====

   public enum TowerMode {
      Vanilla, Normal, Fly, Tick2, Tick2_3, Tick2_5, Tick4, Tick5, Tick6
   }

   private static TowerMode towerSel = TowerMode.Vanilla;
   public static boolean towering;
   private static boolean towerEnabled;
   private static int towerTicks;
   private static int towerDiagonalTicks;
   private static int towerSlowedLeft;
   private static boolean towerDiagonal;
   private static int towerStage;
   private static int airTicks;
   private static long lastSetback;
   /** 原 setJump(false)：压掉本 tick 的跳跃键（Tower 自己管起跳）。 */
   private static boolean jumpSuppress;
   /** 原 setForward(0)/setStrafe(0)。 */
   private static boolean moveSuppress;

   private static boolean sinceSetback(long ms) {
      return System.currentTimeMillis() - lastSetback < ms;
   }

   /** 原 ScaffoldModule.towerAllowed()。 */
   private static boolean towerAllowed() {
      long l;
      return self.tower.get() && active && ((l = sincePlace()) < 400L || l > 700L);
   }

   private static boolean canTower() {
      if (mc.player.getAbilities().flying || mc.gui.screen() != null) {
         return false;
      }
      if (!towerAllowed()) {
         return false;
      }
      if (self.towerOnlyWhileRightClicking.get() && !physicalRightMouseDown()) {
         return false;
      }
      if (!(mc.player.getMainHandItem().getItem() instanceof BlockItem)) {
         return false;
      }
      if (!isMoving() || mc.player.isShiftKeyDown()) {
         return false;
      }
      if (!(jumpKeyDown() || towerStage != 0 && legitTicks != 0)) {
         return false;
      }
      if (self.towerDisableInLiquid.get() && (mc.player.isInWater() || mc.player.isInLava())) {
         return false;
      }
      if (self.towerDisableWhileCollided.get() && mc.player.horizontalCollision) {
         return false;
      }
      if (self.towerDisableWhileHurt.get() && mc.player.hurtTime > 0) {
         return false;
      }
      if (self.towerDiagonalSpeed.getValue() <= 0.4F + 1.0E-4F && isDiagonal()) {
         return false;
      }
      if (self.towerSetbackRecovery.get() && sinceSetback(2000L)) {
         jumpSuppress = true;
         return false;
      }
      return true;
   }

   private static void setMotionY(double y) {
      Vec3 v = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(v.x, y, v.z);
   }

   /** 原 PlayerUtils.jump(speed)：strafe + 原版起跳（直接改速度）。 */
   private static void towerJump(double speed) {
      strafeRaw(speed);
      mc.player.jumpFromGround();
   }

   private static double towerSpeedBonus() {
      int n = speedLevel();
      return switch (n) {
         case 0 -> 0.0;
         case 1 -> 0.05;
         case 2 -> dbl(self.towerSpeedBoost) / 10.0;
         default -> 0.06 * (double) n;
      };
   }

   private static double towerSpeed(boolean diagonal) {
      double d2 = (diagonal ? dbl(self.towerDiagonalSpeed) : dbl(self.towerSpeed)) / 10.0 + 1.0E-4 * Math.random();
      return (d2 += towerSpeedBonus()) > 0.0 ? d2 : 0.0;
   }

   /** 原 TowerModule.preMotion（在 Scaffold.preMotion 之前）。 */
   private static void towerPreMotion(MotionEvent e) {
      if (!towerEnabled) {
         return;
      }
      if (!towering) {
         towerTicks = 0;
         return;
      }
      ++towerTicks;
      towerDiagonal = isDiagonal();
      if (towerDiagonal) {
         towerDiagonalTicks = 1;
      } else if (towerDiagonalTicks > 0 && ++towerDiagonalTicks < 8) {
         towerDiagonal = true;
      }
      if (towerSel == TowerMode.Vanilla) {
         if (self.jumpFacingForward.get()) {
            if (towerStage == 0) {
               if (mc.player.onGround()) {
                  if (legitTicks == 0) {
                     towerStage = 1;
                     legitTicks = legitMotion() ? 5 : 1;
                  } else {
                     towerStage = 2;
                  }
               }
            } else if (towerStage == 1) {
               delay = legitTicks;
               towerStage = 2;
            }
         }
         return;
      }
      boolean faceBack = false;
      mc.player.setSprinting(false);
      switch (towerSel) {
         case Normal -> {
            if (mc.player.onGround()) {
               double d = towerSpeed(towerDiagonal);
               towerJump(d);
               faceBack = d > 0.17;
            }
         }
         case Fly -> {
            if (mc.player.tickCount % 2 == 0) {
               setMotionY(0.21 + dbl(self.towerSpeed) * 0.0525);
               strafeRaw(Math.min(0.17 + dbl(self.towerSpeed) * 0.015, 0.27) + towerSpeedBonus() + 1.0E-4 * Math.random());
            }
         }
         case Tick2, Tick2_3, Tick2_5 -> faceBack = towerTwoTick(e);
         case Tick4, Tick5 -> {
            int dec = posYDecimals();
            if (dec == 0) {
               towerJump(towerSpeed(towerDiagonal));
            } else if (dec == 13 || dec == 1661 || dec == 2492) {
               e.setY(Math.floor(e.getY()));
               e.setOnGround(true);
               if (dec == (towerSel == TowerMode.Tick4 ? 1661 : 2492)) {
                  setMotionY(mc.player.getDeltaMovement().y - 1.0);
               }
            }
         }
         case Tick6 -> {
            if (mc.player.onGround()) {
               double d = towerSpeed(towerDiagonal);
               towerJump(d);
               faceBack = d > 0.17;
               towerStage = 1;
            } else if (towerStage == 1) {
               int n = posYDecimals();
               if (n == 4191) {
                  setMotionY(0.3275);
               } else if (n > 2200 && n < 2500) {
                  towerStage = 2;
               }
            } else if (towerStage == 2) {
               setMotionY(mc.player.getDeltaMovement().y - 1.0);
               towerStage = 0;
            }
         }
         default -> {
         }
      }
      if (faceBack && self.jumpFacingForward.get()) {
         // 原 e.yaw = movementAngle - 180：托管角会覆盖 MotionEvent 的 yaw，所以写进托管角
         float[] rot = fixSensitivity(movementAngle() - 180.0F + randomOffset(), lastSentPitch, lastSentYaw, lastSentPitch);
         RotationUtil.setRotation(rot, correction(), 1, false);
         lastSentYaw = rot[0];
         delay = 2;
      }
   }

   /** 2 / 2.3 / 2.5 tick 分支；返回 faceBack。 */
   private static boolean towerTwoTick(MotionEvent e) {
      boolean faceBack = false;
      int dec = posYDecimals();
      if (dec == 0) {
         if (towerStage <= 2) {
            double d;
            if (towerTicks == 1) {
               d = 0.124;
            } else if (towerSel == TowerMode.Tick2_5) {
               if (towerStage == 0) {
                  d = towerSpeed(towerDiagonal);
                  faceBack = d > 0.17;
               } else {
                  d = towerTicks == 4 ? 0.14 : speed();
               }
            } else {
               d = 0.14;
            }
            if (d != speed()) {
               mc.player.setOnGround(true);
            }
            e.setOnGround(true);
            towerJump(d);
            if (towerSel == TowerMode.Tick2_3) {
               ++towerStage;
            } else if (towerSel == TowerMode.Tick2_5) {
               towerStage += 2;
            }
         } else {
            e.setOnGround(true);
            setMotionY(0.0);
            towerStage = 0;
         }
      } else if (dec == 4200) {
         setMotionY(0.33F);
         if (towerSel != TowerMode.Tick2_5) {
            strafeRaw(towerSpeed(towerDiagonal));
         } else if (towerTicks == 2 || towerTicks == 5) {
            strafeRaw(0.28 + towerSpeedBonus());
         }
      } else if (dec == 7500) {
         setMotionY(1.0 - mc.player.getY() % 1.0);
      }
      return faceBack;
   }

   /** 原 TowerModule.postPlayerInput（在 Scaffold 的之后）。 */
   private static void towerPostInput() {
      if (!towerEnabled) {
         return;
      }
      if (canTower()) {
         towering = true;
         towerSlowedLeft = 0;
         if (towerSel == TowerMode.Vanilla) {
            if (self.jumpFacingForward.get()) {
               if (towerStage == 2) {
                  towerStage = 0;
                  jumpInput = true;
               } else {
                  jumpInput = false;
                  jumpSuppress = true;
               }
               if (legitMotion() && towerDiagonal && airTicks == 1) {
                  moveSuppress = true;
               }
            }
         } else {
            jumpInput = false;
            jumpSuppress = true;
         }
      } else if (towering) {
         towering = false;
         if (towerSlowedLeft == 0) {
            towerSlowedLeft = Math.round(self.towerSlowedTicks.getValue());
         }
         towerStage = 0;
         resetKeepY();
      }
      if (towerSlowedLeft > 0) {
         --towerSlowedLeft;
         if (isMoving()) {
            boolean slow = false;
            if (fastScaffold.jump) {
               if (speedLevel() == 0 && fastScaffold.canFastScaffold()) {
                  Vec3 v = mc.player.getDeltaMovement();
                  mc.player.setDeltaMovement(v.x * 0.4, v.y, v.z * 0.4);
               } else {
                  slow = true;
               }
            } else if (!self.towerSkipSlowWithFastScaffold.get() || !fastScaffold.canFastScaffold()) {
               slow = true;
            }
            if (slow) {
               setSpeedRaw(dbl(self.towerSlowedSpeed) / 10.0);
            }
         }
      }
   }

   /** 原 MoveUtils.setSpeed(speed)：视角方向（后退键 +180）。 */
   private static void setSpeedRaw(double speed) {
      Vec3 v = mc.player.getDeltaMovement();
      if (speed == 0.0) {
         mc.player.setDeltaMovement(0.0, v.y, 0.0);
         return;
      }
      float yaw = mc.player.getYRot();
      if (forwardInput() < 0.0F) {
         yaw += 180.0F;
      }
      double rad = Math.toRadians(yaw);
      mc.player.setDeltaMovement(-Math.sin(rad) * speed, v.y, Math.cos(rad) * speed);
   }

   /** 原 TowerModule.stop()。 */
   private static void towerStop() {
      towering = false;
      if (towerTicks > 1 && (towerSel == TowerMode.Tick2_3 || towerSel == TowerMode.Tick2_5) && towerStage >= 2
         && Math.abs(mc.player.getDeltaMovement().y - 0.42F) < 1.0E-6) {
         setMotionY(0.16659951058455766);
      }
      towerDiagonalTicks = 0;
      towerStage = 0;
   }

   /** 原 TowerModule.reset()。 */
   private static void towerReset() {
      towerDiagonal = false;
      towering = false;
      towerEnabled = false;
      towerStage = 0;
      towerSlowedLeft = 0;
      towerDiagonalTicks = 0;
      towerTicks = 0;
   }

   public static BlockPos getRenderBlock() {
      return lastPlaced;
   }

   public static Map<BlockPos, Long> getPlacedBlocks() {
      return placed;
   }

   public boolean isActive() {
      return active;
   }
}
