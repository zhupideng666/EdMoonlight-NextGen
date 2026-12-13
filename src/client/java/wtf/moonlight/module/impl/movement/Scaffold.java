package wtf.moonlight.module.impl.movement;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import wtf.moonlight.component.GrimPlaceComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.misc.Debug;
import wtf.moonlight.module.impl.movement.scaffold.ScaffoldTower;
import wtf.moonlight.module.impl.movement.scaffold.speedtelly.SpeedTellyRotation;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.player.BlockUtil;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.GrimRotation;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.player.ScaffoldUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.edge.scaffold.FallingPlayer;

/**
 * EdgeNextGen Scaffold（dev.edge.module.impl.world.Scaffold）对齐到 26.2。
 * Rotations：old.jar 原版 Moonlight 的整套转头 + On Tick + Swift（见 {@link #moonlightRotation()}）。
 * 时序同 Edge：本 tick 先定转头再放块（C08 在本 tick 的移动包之前，Grim post-flying 用的就是这个转头），
 * 射线从服务端已知位置的眼睛出发（Grim 处理排队放置时用 lastClaimedPosition）。
 */
@ModuleInfo(
   name = "Scaffold",
   category = Categor.Movement
)
public class Scaffold extends Module {
   public static Scaffold INSTANCE;
  /** LocalPlayerMixin：大于 0 时跳过玩家更新。Edge 底版不定身，一直是 0（保留给其他代码/测试）。 */
   public static int playerStuckTicks = 0;
   public static int froquietTicks = 0;

  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
  /**
  * 唯一的搭路引擎（Edge 核心）。Mode 是放置风格：
  * Telly = 起跳后空中放；Snap = 脚下空了才放；Normal = 走路连续放；Keep Y = 自动跳、只补起跳那一层（不跟着上升）。
  * 其他客户端的手法都并成 Rotation Mode / Rotation Smoothing / Tower Mode 里的选项，共用同一套找方块、放置、换槽和自救。
  */
   public final ListValue mode = new ListValue("Mode", new String[]{"Telly", "Snap", "Normal", "Keep Y", "Cover"}, "Telly", this);
   public final ListValue counter = new ListValue(
      "Counter", new String[]{"None", "Basic", "Normal", "Simple", "Adjust", "Spark", "Counter", "Nova", "MD3 Wavy", "MD3 Linear", "Surge"}, "Normal", this
   );
   private final BoolValue spoofItem = new BoolValue("Spoof Item", true, this);
   private final BoolValue noSwing = new BoolValue("No Swing", false, this);
   private final BoolValue fixRotation = new BoolValue("Fix Rotation", true, this);

  // ---- Rotations ----
   private final LabelValue groupRotations = this.group("Rotations");
  /**
  * 原版 Moonlight old.jar（Scaffold.getRotations）的整套转头，算法照抄，见 {@link #moonlightRotation()}。
  * 另外保留 Heypixel（Edge 的 getBRot，走路斜搭借 ACA 背身只调 pitch，见 {@link #getBRot}）、
  * On Tick（原版的 Grim / OnTick）和 Swift。
  */
   private final ListValue rotations = new ListValue("Rotation Mode",
      new String[]{"Heypixel", "Normal", "Normal 2", "Normal 3", "Smart Center", "Back", "Strict", "God Bridge", "Reverse", "Custom",
         "Unfair Pitch", "Hypixel", "Unfair Smart Center", "Derp", "On Tick", "Speed Telly", "Swift"}, "Normal", this,
      () -> !this.tellySmooth());
  /** Speed Telly 的搭路形状：Speed = 原版（第一跳 4 格平搭，之后每跳 4 格、往上一格）；Flat = 每跳都是 4 格平搭。 */
   private final ListValue speedTellyShape = new ListValue("Speed Telly Shape", new String[]{"Speed", "Flat"}, "Speed", this,
      () -> this.speedTelly());
  /** old.jar：Mode = Telly 时可以改用 Telly 自己的平滑转头（空中背身按键方向偏 115~155°，pitch 85 往下找）。开了就不看 Rotation Mode。 */
   private final BoolValue smoothRotations = new BoolValue("Smooth Rotations", false, this, this::edgeTelly);
  /** old.jar Custom：yaw = 走路方向 + Custom Yaw，pitch 在范围里找能射到方块的；God Bridge 也用这个 pitch 范围。 */
   private final SliderValue customYaw = new SliderValue("Custom Yaw", 180.0F, 0.0F, 180.0F, 1.0F, this, () -> this.oldRotationShown("Custom"));
   private final SliderValue minPitch = new SliderValue("Min Pitch Range", 55.0F, 50.0F, 90.0F, 0.1F, this,
      () -> this.oldRotationShown("Custom") || this.oldRotationShown("God Bridge"));
   private final SliderValue maxPitch = new SliderValue("Max Pitch Range", 75.0F, 50.0F, 90.0F, 0.1F, this,
      () -> this.oldRotationShown("Custom") || this.oldRotationShown("God Bridge"));
  /** old.jar Addons → Ray Trace（默认开）：放块要求本 tick 的转头射到要贴的那一面；关掉 = 射不中也照样放（hitVec 用面中心）。 */
   private final BoolValue rayTrace = new BoolValue("Ray Trace", true, this, this::oldRotation);
  /** old.jar Custom Rotation Setting：转头按 RotationUtil 的平滑模式（Slerp / Bezier / Spring …）一 tick 一步转过去。 */
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this, this::oldRotation);
   private final ListValue smoothMode = new ListValue("Rotations Smooth", RotationUtil.smoothModes, RotationUtil.smoothModes[0], this, this::customRot);
   private final SliderValue minYawRotSpeed = new SliderValue("Min Yaw Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this::customRot);
   private final SliderValue minPitchRotSpeed = new SliderValue("Min Pitch Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this::customRot);
   private final SliderValue maxYawRotSpeed = new SliderValue("Max Yaw Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this::customRot);
   private final SliderValue maxPitchRotSpeed = new SliderValue("Max Pitch Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this::customRot);
   private final SliderValue bezierP0 = new SliderValue("Bezier P0", 0.0F, 0.0F, 1.0F, 1.0F, this, this::bezierShown);
   private final SliderValue bezierP1 = new SliderValue("Bezier P1", 0.05F, 0.0F, 1.0F, 1.0F, this, this::bezierShown);
   private final SliderValue bezierP2 = new SliderValue("Bezier P2", 0.2F, 0.0F, 1.0F, 1.0F, this, this::bezierShown);
   private final SliderValue bezierP3 = new SliderValue("Bezier P3", 0.4F, 0.0F, 1.0F, 1.0F, this, this::bezierShown);
   private final SliderValue bezierP4 = new SliderValue("Bezier P4", 0.6F, 0.0F, 1.0F, 1.0F, this, this::bezierShown);
   private final SliderValue bezierP5 = new SliderValue("Bezier P5", 0.8F, 0.0F, 1.0F, 1.0F, this, this::bezierShown);
   private final SliderValue bezierP6 = new SliderValue("Bezier P6", 0.95F, 0.0F, 1.0F, 1.0F, this, this::bezierShown);
   private final SliderValue bezierP7 = new SliderValue("Bezier P7", 0.1F, 0.0F, 1.0F, 1.0F, this, this::bezierShown);
   private final SliderValue elasticity = new SliderValue("Elasticity", 0.3F, 0.1F, 1.0F, 0.01F, this,
      () -> this.customRot() && this.smoothMode.is(RotationUtil.smoothModes[7]));
   private final SliderValue dampingFactor = new SliderValue("Damping Factor", 0.5F, 0.1F, 1.0F, 0.01F, this,
      () -> this.customRot() && this.smoothMode.is(RotationUtil.smoothModes[7]));
   private final BoolValue smoothlyResetRotation = new BoolValue("Smoothly Reset Rotation", true, this, this::customRot);
   private final BoolValue alwaysUpdateRot = new BoolValue("Always Update Rotation", false, this, this::heypixel);
   private final SliderValue rotTick = new SliderValue("RotationTick", 1.0F, 1.0F, 5.0F, 1.0F, this, this::heypixel);
   private final BoolValue snap = new BoolValue("Snap", false, this, this::heypixel);

  // ---- Timing ----
   private final LabelValue groupTiming = this.group("Timing");
   private final SliderValue placeTick = new SliderValue("PlaceTick", 1.0F, 1.0F, 5.0F, 1.0F, this, () -> this.edgeTelly() && !this.speedTelly());

  // ---- Movement ----
   private final LabelValue groupMovement = this.group("Movement");
   public final BoolValue eagle = new BoolValue("Eagle", false, this);
   private final SliderValue tellyEagleTick = new SliderValue("EagleTick", 1.0F, 1.0F, 5.0F, 1.0F, this, this.eagle::get);
   private final SliderValue keepEagleSneakTick = new SliderValue("KeepEagleTick", 1.0F, 1.0F, 5.0F, 1.0F, this, this.eagle::get);
   private final BoolValue noUptelly = new BoolValue("No Uptelly", true, this, () -> this.heypixel() && this.edgeTelly());
   private final BoolValue smoothed = new BoolValue("Heypixel UpTelly", true, this, () -> this.heypixel() && this.edgeTelly());
   private final BoolValue safeMode = new BoolValue("Safe Mode", false, this, () -> this.smoothed.canDisplay() && this.smoothed.get());
   private final BoolValue testOnGround = new BoolValue("Test OnGround", false, this, () -> this.safeMode.canDisplay() && this.safeMode.get());
   private final BoolValue randomSlow = new BoolValue("SlowUpTelly", false, this, () -> this.heypixel() && this.edgeTelly());
   private final ListValue jumpMode = new ListValue("Jump Mode", new String[]{"Normal", "Parkour", "None"}, "Normal", this, () -> this.edgeTelly() || this.keepY() || this.coverKeepYOn());
  /** Vulcan/ Vulcan (Prime)：Edge 原有；2 Tick / 3 Tick / 4 Tick / Hypixel：Retro 的塔（见 {@link ScaffoldTower}）。 */
   public final ListValue towerMode = new ListValue("Tower Mode",
      new String[]{"None", "Vulcan", "Vulcan (Prime)", "2 Tick", "3 Tick", "4 Tick", "Hypixel"}, "None", this);
   private final SliderValue towerSpeed = new SliderValue("Tower Speed", 1.0F, 0.0F, 10.0F, 0.5F, this,
      () -> this.towerMode.is("2 Tick") || this.towerMode.is("3 Tick") || this.towerMode.is("4 Tick"));
   public final BoolValue towerMoveNoSpeed = new BoolValue("Tower Move No Speed", false, this);

  // ---- Checks ----
   private final LabelValue groupChecks = this.group("Checks");
   private final ListValue blockSlotMode = new ListValue("Block Slot Mode", new String[]{"Farthest", "Most Blocks"}, "Farthest", this);
   private final BoolValue interactItem = new BoolValue("Interact Item Before Place", false, this);
   private final SliderValue safeDistance = new SliderValue("Clutch Safe Distance", 4.5F, 1.0F, 5.0F, 0.25F, this);
  /** 旧 Scaffold：定身自救（够不着脚下时冻结玩家更新，一 tick 一块接住）。 */
   private final BoolValue stuckRescue = new BoolValue("Stuck Rescue", true, this, () -> !this.speedTelly());
  /** 被打飞（水平击退 ≥1.5）后 60 tick 内，只要在下落就直接定身自救。 */
   private final BoolValue knockbackRescue = new BoolValue("Knockback Rescue", true, this, () -> this.stuckRescue.get() && !this.speedTelly());
  /** 旧 Scaffold：向下自救（掉离搭路层、附近没有可贴的面时，冻结后从够得着的方块一块块接到脚下）。 */
   private final BoolValue downRescue = new BoolValue("Down Rescue", true, this, () -> !this.speedTelly());
   private final SliderValue downMinFall = new SliderValue("Down Min Fall", 4.0F, 1.0F, 10.0F, 1.0F, this, () -> this.downRescue.get() && !this.speedTelly());
  /**  Scaffold Sprint=Vulcan：不疾跑，地面低跳（Y 0.0125）+ 加速 strafe，每 10 tick 一个 START_SNEAKING（只 ≤1.21.5 服务端）。Normal = 原来的行为。 */
   public final ListValue sprintMode = new ListValue("Sprint Mode", new String[]{"Normal", "Vulcan"}, "Normal", this);
   private final SliderValue vulcanSprintSpeed = new SliderValue("Vulcan Sprint Speed", 1.3F, 0.9F, 1.3F, 0.05F, this, () -> this.sprintMode.is("Vulcan"));

  // ---- Cover（原 Moonlight Clutch 的覆盖搭路：脚下空了就从附近方块一格格接过来）----
  // 转头走上面共用的 Rotation Mode：On Tick = 原版 Clutch 的 1.17+Snap（C06 转过去 → C08 → C06 转回），
  // 其他模式 = 原版 Clutch 的 Normal（静默转头，下一 tick 用发出去的转头放）。Spoof Item / No Swing / Counter / Mark 和其他模式共用。
   private final LabelValue groupCover = this.group("Cover");
  /** 原版 Clutch Mode：Manual = 一直工作；Predictive = 只在虚空上方且预测会掉进虚空时；Auto Disable = 落地关掉 Scaffold。 */
   private final ListValue coverTrigger = new ListValue("Cover Trigger Mode", new String[]{"Manual", "Predictive", "Auto Disable"}, "Manual", this, this::cover);
  /** 在脚下一圈多远内找可贴的方块。 */
   private final SliderValue coverSearch = new SliderValue("Cover Search Distance", 6.0F, 1.0F, 6.0F, 0.1F, this, this::cover);
   private final BoolValue coverFallCheck = new BoolValue("Cover Fall Distance Check", false, this, this::cover);
  /** 开了 Fall Distance Check：下落多少格才开始接。 */
   private final SliderValue coverFall = new SliderValue("Cover Fall Distance", 2.0F, 0.0F, 5.0F, 0.1F, this, () -> this.cover() && this.coverFallCheck.get());
  /** On Tick 下同一 tick 连续放多块（每块一组 C06/C08/C06）。 */
   private final BoolValue coverInstant = new BoolValue("Cover Place Instant", true, this, () -> this.cover() && this.coverOnTick());
  /** Place Instant：每 tick 最多放几块。 */
   private final SliderValue coverMax = new SliderValue("Cover Max Places", 5.0F, 1.0F, 20.0F, 1.0F, this,
      () -> this.cover() && this.coverOnTick() && this.coverInstant.get());
  /** 和 Keep Y 一样：走路自动跳（Jump Mode），跳起来只补起跳那一层；按住跳跃原地不动时跟着脚往上。 */
   private final BoolValue coverKeepY = new BoolValue("Cover Keep Y", true, this, this::cover);
  /** 接方块时定身（KillAura 有目标时不定）。 */
   private final BoolValue coverStuck = new BoolValue("Cover With Stuck", false, this, this::cover);

  // ---- Advanced ----
   private final LabelValue groupAdvanced = this.group("Advanced");
   public final BoolValue mark = new BoolValue("Mark", true, this);
   private final BoolValue duplicateRotPlace = new BoolValue("DuplicateRotPlace", true, this);

  /** Cover 非 On Tick：上一 tick 转过去、这一 tick 用发出去的转头放的目标。 */
   private PlaceData coverPending;
  /** Cover With Stuck 当前是不是我们开的定身。 */
   private boolean coverStucking;
  /** Cover Keep Y 锁住的那一层（方块 Y）。 */
   private int coverY = Integer.MIN_VALUE;

   private int vulcanSneakTime;
   private int vulcanBlockTicks;
   private final ScaffoldTower tower = new ScaffoldTower();

  /** 要贴的方块和面（Edge blockData）。 */
   public wtf.moonlight.module.impl.movement.Scaffold.PlaceData data;
   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData lastData;
   public BlockPos targetBlock;
   public BlockPos previousBlock;
   private SlotData blockSlot;
   private boolean canPlace;
   private int rotateCount;
   private boolean holdingInput;
  /**
  * Edge MovementUtils.cancelMove（EdgeNextGen 原样）：够不着脚下时这一 tick 不移动（move 被取消）、速度原样保留，
  * 移动键清零只留跳跃，转头对准后放块；每 tick 开头恢复速度、需要时重新申请，最多连续 8 tick（rotateCount）。所有转头模式共用。
  */
   private boolean cancelMove;
   private Vec3 froquietMotion;
   private double froquietFall;
   private double posY;
   private BlockPos lastPlacePosition;
   private int tellyJumpTicks;
   private boolean waitingForEagleSneak;
   private float[] rot;
  /** 定身/向下自救算出来的转头（旧 Scaffold 的 rotation）。 */
   private float[] rotation;
   private float hypixelPitch = 82.0F;
  /** Heypixel getBRot 上一次的转头（Edge lastRotation）。 */
   private float[] lastRotation;
  /** getBRot 连续保持 lastRotation（两者都射不中）的 tick 数，最多 1。 */
   private int lastRotHold;
   private boolean rotIsLast;
   private int ups;
  /** ACA 放置速率的客户端记录（照着 ACA ScaffoldBatch）。 */
   private static final int ACA_BATCH = 6;
   private static final double ACA_DELAY = 238.0;
   private static final double ACA_MARGIN = 25.0;
   private BlockPos acaLastBlock;
   private Direction acaLastFace;
   private Direction acaPrevFace;
   private Direction acaPrev2Face;
   private int acaBatchSize;
   private long acaBatchStart;
   private double acaExpected;
   private int acaNudge = 1;
  /** 这 tick 的转头是 Heypixel 斜搭借用的 acaRot（收尾也按 ACA 做 GCD 重选 + AimStep）。 */
   private boolean acaDiagTick;
  /** 斜搭判定的保持时间（tick）和最后一次可靠的背身 yaw：边缘减速 / 鼠标晃动时不在 getBRot 和斜搭之间来回切（每切一次都是几十度的甩头）。 */
   private int acaDiagLatch;
  /** Heypixel 走路搭路：ACA 放置速率超前了多少 tick，接下来就松多少 tick 移动键（不停下，只是少走一点）。 */
   private int acaPaceBudget;
   private float acaDiagBack = Float.NaN;
   private int acaLastCoastTick;
   public int acaCoasts;
   private int oldSlot;
   private int placeCount;
   private float lastPlacedDeltaYaw = Float.NaN;
   private boolean placedThisTick;
   private String placeNote = "";
  /** 等 Grim pre-flying 时下一 tick 原样保持的转头和它对着的方块。 */
   private float[] heldRot;
   private BlockPos heldTarget;
  /** Block Slot Mode = Most Blocks 当前用的那一格（-1 = 重新挑）。 */
   private int mostBlocksSlot = -1;

  /**
  * Rotation Mode = Swift：整套  Scaffold（自己的找块 / 转头 / 放置 / Tower）接管，
  * 下面 Edge 的事件全部让开。只在选了这个模式时注册，不是单独的引擎选项。
  */
   private final wtf.moonlight.module.submode.ModeHost swiftHost = wtf.moonlight.module.submode.ModeHost.of(this, this.rotations);

   public Scaffold() {
      INSTANCE = this;
  // 到这里为止的设置都是 Edge 的：Rotation Mode = Swift 时隐藏（Rotation Mode / Counter / Mark 两边共用）
      for (wtf.moonlight.module.values.Value value : new java.util.ArrayList<>(this.getValues())) {
         if (value == this.rotations || value == this.groupRotations || value == this.counter || value == this.mark) continue;
         java.util.function.Supplier<Boolean> old = value.visible;
         value.visible = () -> !this.swift() && (old == null || old.get());
      }
      LabelValue briskGroup = this.group("Swift");
      briskGroup.visible = this::swift;
      this.swiftHost.add(new wtf.moonlight.module.impl.movement.scaffold.swift.SwiftScaffold("Swift", this));
   }

  /** Rotation Mode = Swift： 的 Scaffold 引擎接管（整模式替换掉原来的 Brisk）。 */
   public boolean swift() {
      return this.rotations.is("Swift");
   }

   private boolean edgeTelly() {
      return this.mode.is("Telly");
   }

   private boolean edgeSnap() {
      return this.mode.is("Snap");
   }

   private boolean edgeNormal() {
      return this.mode.is("Normal");
   }

   private boolean keepY() {
      return this.mode.is("Keep Y");
   }

  /** Mode = Telly + Smooth Rotations：old.jar 的 Telly 平滑转头接管（不看 Rotation Mode）。 */
   private boolean tellySmooth() {
      return !this.swift() && this.edgeTelly() && this.smoothRotations.get();
   }

  /** old.jar 的转头（Rotation Mode 里除 Heypixel / On Tick / Speed Telly / Swift 以外的全部，或 Telly 平滑转头），见 {@link #moonlightRotation()}。 */
   private boolean oldRotation() {
      return !this.swift() && (this.tellySmooth() || !this.rotations.is("On Tick") && !this.rotations.is("Heypixel") && !this.speedTelly());
   }

  /**
  * Rotation Mode = Speed Telly（DanielAtias Speed Telly Mod 的转头，见 {@link SpeedTellyRotation}）：Telly 独有，
  * Mode 不是 Telly 时按 Normal 转。斜着走（超过 ±20°）时退回普通 Scaffold：整排几何是按正轴算的，
  * 玩家斜着走惯性在另一个轴上，空中改不回来，套 telly 会直接踩空。
  */
   private boolean speedTelly() {
      return !this.swift() && !this.tellySmooth() && this.edgeTelly() && this.rotations.is("Speed Telly") && this.speedTellyAxis();
   }

  /** 走路方向离最近的 90° 轴不超过 20°（不按键时按视角方向）。 */
   private boolean speedTellyAxis() {
      float move = this.keyDirection();
      return Math.abs(Mth.wrapDegrees(move - Math.round(move / 90.0F) * 90.0F)) <= 20.0F;
   }

  /** Rotation Mode = Heypixel（Telly 平滑转头接管时不算）。 */
   private boolean heypixel() {
      return !this.swift() && !this.tellySmooth() && this.rotations.is("Heypixel");
   }

  /**
  * Heypixel rotations in Normal mode: walking straight places a block every ~231 ms (4/5/5/4/5 ticks), ACA's
  * batch average wants 238 ms, and quick diagonal pairs (one tick apart) pull the average further down; the
  * 2026-11-25 trace reproduced every "scaffold (vl:13/14/25)" from exactly those batches.
  */
   private boolean heypixelPace() {
      return this.heypixel() && this.edgeNormal();
   }

  /** 选中的是这个 old.jar 转头（Telly 平滑转头接管时都不算）。 */
   private boolean oldRotationShown(String name) {
      return !this.swift() && !this.tellySmooth() && this.rotations.is(name);
   }

   private boolean customRot() {
      return this.oldRotation() && this.customRotationSetting.get();
   }

   private boolean bezierShown() {
      return this.customRot() && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]));
   }

  /** old.jar Ray Trace：放块要求本 tick 的转头射中要贴的那一面（定身自救时总是要求）。 */
   private boolean needsHit() {
      return this.holdingInput || this.heypixel() || this.speedTelly() || this.oldRotation() && this.rayTrace.get();
   }

  /** Unfair 两种的 pitch 故意超出 ±90（从背后翻过来看），不能夹。 */
   private boolean unfairPitch() {
      return this.oldRotationShown("Unfair Smart Center") || this.oldRotationShown("Unfair Pitch");
   }

  /** ArrayList tag：“Telly Normal”。 */
   private String modeTag() {
      if (this.swift()) return "Swift";
      if (this.cover()) return "Cover";
      if (this.speedTelly()) return "Speed Telly";
      return this.mode.getValue() + " " + (this.tellySmooth() ? "Smooth" : this.rotations.getValue());
   }

   public static void onSprintSet(boolean sprinting) {
   }

   public boolean mostBlocks() {
      return this.blockSlotMode.is("Most Blocks");
   }
   @Override
   public void onEnable() {
      if (mc.player == null) {
         return;
      }

      this.placeCount = 0;
      this.ups = 0;
      this.lastRotation = new float[]{mc.player.getYRot(), mc.player.getXRot()};
      this.oldSlot = mc.player.getInventory().getSelectedSlot();
      this.mostBlocksSlot = -1;
      this.blockSlot = null;
      this.data = this.lastData = null;
      this.canPlace = true;
      this.lastPlacePosition = null;
      this.tellyJumpTicks = 0;
      this.waitingForEagleSneak = false;
      this.rot = null;
      this.holdingInput = false;
      this.rotateCount = 0;
      this.lastPlacedDeltaYaw = Float.NaN;
      if (System.currentTimeMillis() - this.acaBatchStart > 3000L) {
  // 刚关又开（按键开关搭路）时保留：ACA 服务端那边的批次和"连续搭路"不会因为客户端开关而重置
         this.acaLastBlock = null;
         this.acaBatchSize = 0;
      }

      this.acaCoasts = 0;
      this.posY = Math.floor(mc.player.getY() - 1.0);
      this.coverY = Integer.MIN_VALUE;
      this.onGroundY = mc.player.getBoundingBox().minY;
      this.stuckBudget = STUCK_BUDGET;
      this.rescueNote = "";
      this.tower.reset();
      this.moonlightLast = null;
      this.hypixelPitch = 82.0F;
      this.smoothRotation = new float[]{mc.player.getYRot(), 85.0F};
      this.oldPlaced = false;
      this.reverseRot = null;
      this.heldRot = null;
      this.heldTarget = null;
      this.speedTellyRot.reset(mc.player.getYRot(), mc.player.getXRot());
      this.stOpened = false;
      this.stLedge = null;
   }

   @Override
   public void onDisable() {
      if (this.sprintMode.is("Vulcan") && this.vulcanSneakTime == 1) {
         wtf.moonlight.util.ProtocolUtil.sendLegacySneak(false);
      }

      this.vulcanSneakTime = 0;
      if (this.rescuing) {
         this.rescuing = false;
         playerStuckTicks = 0;
      }

      this.rescuePending = false;
      this.rescueDown = false;
      this.bigVelocityTicks = 0;
      this.resetMove();
      this.coverRelease();
      if (mc.player == null) {
         return;
      }

      float[] server = RotationUtil.serverRotation;
      if (server != null && server.length >= 2) {
  // 服务端 yaw 就近接续，可能和视角差整圈：视角挪同样的整圈（画面不变），转回视角那个包 |Δyaw| 不超过 180（Grim AimModulo360）
         float turns = Math.round((server[0] - mc.player.getYRot()) / 360.0F) * 360.0F;
         if (turns != 0.0F) {
            mc.player.yRot += turns;
            mc.player.yRotO += turns;
            mc.player.yBodyRot += turns;
            mc.player.yBodyRotO += turns;
            mc.player.yHeadRot += turns;
            mc.player.yHeadRotO += turns;
         }
      }

      boolean wasSpoofing = SpoofSlotComponent.isSpoofing();
      if (wasSpoofing) {
         SpoofSlotComponent.stopSpoofing(this);
      }

      if (!wasSpoofing) {
  // 切回原物品不要再播一遍切物品动画
         wtf.moonlight.component.SpoofSlotComponent.requestInstantSwap();
         mc.player.getInventory().setSelectedSlot(this.oldSlot);
      }
      if (this.eagle.get()) {
         mc.options.keyShift.setDown(false);
      }

      this.holdingInput = false;
      this.rotateCount = 0;
      this.data = this.lastData = null;
      this.rot = null;
      this.blockSlot = null;
      this.placedThisTick = false;
   }

   private void selectSlot(int slot) {
      if (this.spoofItem.get()) {
         SpoofSlotComponent.startSpoofing(this, slot);
      } else {
         if (SpoofSlotComponent.isSpoofing()) {
            SpoofSlotComponent.stopSpoofing(this);
         }

         mc.player.getInventory().setSelectedSlot(slot);
      }
   }

   private ItemStack stackOf(SlotData slot) {
      return slot.hand == InteractionHand.OFF_HAND ? mc.player.getOffhandItem() : mc.player.getInventory().getItem(slot.slot);
   }

  /** Edge SlotData.check() 的反面：这一格还有方块。 */
   private boolean hasBlocks(SlotData slot) {
      ItemStack stack = this.stackOf(slot);
      return !stack.isEmpty() && stack.getItem() instanceof BlockItem;
   }
  /** Edge isValid：方块物品、不在黑名单、适合搭路（不会掉落、碰撞箱是整格）。 */
   private boolean isValid(ItemStack stack) {
      if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem) || !ScaffoldUtil.isBlockValid(stack)) {
         return false;
      }

      Block block = blockItem.getBlock();
      if (block instanceof net.minecraft.world.level.block.FallingBlock || block instanceof net.minecraft.world.level.block.TntBlock) {
         return false;
      }

      VoxelShape shape = block.defaultBlockState().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
      return Block.isShapeFullBlock(shape);
   }

   private int hotbarBlockSlot() {
      if (this.mostBlocks()) {
  // 选中的那一格用完之前不换：每放一块就换到"现在最多"的那组（几组都是 64 时每块都换）= ACA FastSwitch
         if (this.mostBlocksSlot >= 0 && this.mostBlocksSlot <= 8 && this.isValid(mc.player.getInventory().getItem(this.mostBlocksSlot))) {
            return this.mostBlocksSlot;
         }

         int selected = mc.player.getInventory().getSelectedSlot();
         int best = -1;
         int bestCount = -1;
         ItemStack selectedStack = mc.player.getInventory().getItem(selected);
         if (this.isValid(selectedStack)) {
            best = selected;
            bestCount = selectedStack.getCount();
         }

         for (int i = 0; i <= 8; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (this.isValid(stack) && stack.getCount() > bestCount) {
               best = i;
               bestCount = stack.getCount();
            }
         }

         this.mostBlocksSlot = best;
         return best;
      }

      int slot = -1;
      for (int i = 0; i <= 8; i++) {
         if (this.isValid(mc.player.getInventory().getItem(i))) {
            slot = i;
         }
      }

      return slot;
   }
   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.modeTag());
      if (this.swift()) return;
      if (this.cover()) {
         this.coverUpdate();
         return;
      }

      if (mc.player == null || mc.level == null) {
         return;
      }

      this.placedThisTick = false;
      this.placeNote = "";
      this.blockSlot = null;
      if (this.bigVelocityTicks > 0) {
         this.bigVelocityTicks--;
      }

      if (mc.player.onGround()) {
         if (this.bigVelocityTicks <= 30) {
            this.bigVelocityTicks = 0;
         }

         this.onGroundY = mc.player.getBoundingBox().minY;
         this.stuckBudget = STUCK_BUDGET;
      }
      if (this.isValid(mc.player.getOffhandItem())) {
         this.blockSlot = new SlotData(-1, InteractionHand.OFF_HAND);
      }

      if (this.blockSlot == null && !this.mostBlocks() && this.isValid(mc.player.getMainHandItem())) {
         this.blockSlot = new SlotData(mc.player.getInventory().getSelectedSlot(), InteractionHand.MAIN_HAND);
      }

      if (this.blockSlot == null) {
         int hotbar = this.hotbarBlockSlot();
         if (hotbar != -1) {
            this.blockSlot = new SlotData(hotbar, InteractionHand.MAIN_HAND);
         }
      }

      if (this.blockSlot == null || !this.hasBlocks(this.blockSlot) || Clutch.isWorking()) {
         this.placeNote = this.blockSlot == null ? "no blocks" : "clutch";
         this.trace();
         return;
      }

      if (mc.player.onGround()) {
         this.posY = Math.floor(mc.player.getY() - 1.0);
      }

      if (mc.options.keyJump.isDown()) {
         this.posY = mc.player.getBlockY() - 1;
      }

      int fx = Mth.floor(mc.player.getX());
      int fz = Mth.floor(mc.player.getZ());
      this.targetBlock = new BlockPos(fx, (int)this.posY, fz);
      wtf.moonlight.module.impl.movement.Scaffold.PlaceData possible = this.isAir(new BlockPos(fx, Mth.floor(mc.player.getY()), fz))
         ? this.getBlockData(this.targetBlock)
         : null;
      if (possible != null) {
         this.data = possible;
      }

      this.lastData = possible;
      int off = mc.player.ed().offGroundTicks;
      int on = mc.player.ed().onGroundTicks;
      boolean jump = mc.options.keyJump.isDown();
      if (this.edgeNormal() || this.keepY()) {
         this.canPlace = true;
      } else if (this.edgeSnap()) {
         this.canPlace = this.doesNotContainBlock(1);
      } else if (this.tellySmooth()) {
  // old.jar Telly Smooth Rotations：离地就放，地面上不放
         this.canPlace = !mc.player.onGround() && off > 0;
      } else {
         this.canPlace = off >= this.placeTick.getValue().intValue();
         if (this.heypixel() && this.safeMode.get() && this.testOnGround.get() && !this.canPlace && jump) {
            this.canPlace = on == 1;
         }
      }

      if (this.blockSlot.hand == InteractionHand.MAIN_HAND) {
         this.selectSlot(this.blockSlot.slot);
      }

  // 往后推两 tick：下一 tick 的眼睛离脚下那格太远，或者脚已经低于要贴的方块 → 正常放来不及，停下输入专心补脚下
      FallingPlayer falling = new FallingPlayer(mc.player);
      boolean reachable = true;
      falling.calculate(1);
      Vec3 nextEye = new Vec3(falling.getX(), falling.getY() + mc.player.getEyeHeight(), falling.getZ());
      falling.calculate(1);
      wtf.moonlight.module.impl.movement.Scaffold.PlaceData placement = this.getBlockData(new BlockPos(fx, mc.player.getBlockY() - 1, fz));
      boolean force = false;
      if (placement != null) {
         if (this.heypixel() && this.safeMode.get() && this.testOnGround.get() && on == 1 && jump) {
            force = true;
         }

         double distance = nextEye.distanceTo(Vec3.atCenterOf(placement.blockPos));
         if (distance >= this.safeDistance.getValue() || placement.blockPos.getY() > falling.getY()) {
            this.canPlace = true;
            reachable = false;
            this.data = this.lastData = placement;
         }
      }

      if (this.data != null) {
         BlockPos p = this.data.blockPos;
         AABB box = new AABB(p.getX(), p.getY() - 1, p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1);
         if (p.getY() > falling.getY() && !box.contains(mc.player.position())) {
            this.canPlace = true;
            reachable = false;
            this.posY = mc.player.getBlockY() - 1;
            this.data = this.lastData = this.getBlockData(new BlockPos(fx, Mth.floor(this.posY), fz));
         }
      }
      if (!reachable && this.rotateCount < 8 && !this.speedTelly()) {
         if (Debug.on(Debug.Channel.SCAFFOLD) && this.rotateCount == 1) {
            wtf.moonlight.util.DebugUtil.sendMessage("Scaffold: working");
         }

         this.holdingInput = true;
         this.cancelMove();
         this.rotateCount++;
      } else {
         this.holdingInput = false;
         this.rotateCount = 0;
      }

      if (this.speedTelly()) {
  // 原版的搭路形状：目标面按起跳那一格算，不用 Scaffold 自己找的脚下那格
         this.data = this.lastData = this.speedTellyTarget();
      }

      float[] server = this.server();
      this.rotIsLast = false;
      this.acaDiagTick = false;
      float[] r = this.computeRotation(force);
      this.rot = r == null ? null : r.clone();
      if (this.speedTelly()) {
  // 只在转到背身之后放（离地前不放）
         this.canPlace = !mc.player.onGround() && this.speedTellyRot.placing() && !this.stBlocked;
      }
      if (this.rot != null && this.heypixel() && this.duplicateRotPlace.get()) {
         this.rot[1] -= MathUtil.randomizeFloat(0.001F, 0.003F);
         this.rot[0] -= MathUtil.randomizeFloat(1.0E-4F, 3.0E-4F);
         do {
            this.rot[1] -= MathUtil.randomizeFloat(0.001F, 0.003F);
         } while (this.rot[1] > 90.0F);

         if (this.rot[1] < -90.0F) {
            this.rot[1] = -90.0F;
         }
      }

      if (this.data == null || this.rot == null || !this.hits(this.rot, this.data.blockPos, this.data.facing)) {
         this.holdingInput = false;
         this.rotateCount = 0;
         this.resetMove();
      }

      if (this.cancelMove && this.froquietMotion != null) {
  // Edge MovementUtils.onUpdate：冻结中速度保持
         mc.player.setDeltaMovement(this.froquietMotion);
         mc.player.fallDistance = this.froquietFall;
      }

      boolean held = false;
      if (this.heldRot != null && this.data != null && this.heldTarget != null && this.heldTarget.equals(this.data.blockPos)
         && this.hitsFrom(this.claimedEye(), this.heldRot, this.data.blockPos, this.data.facing)) {
  // 上一 tick 等 pre-flying：转头原样再发一次（不发转头），这 tick 服务端的"上一个转头"就看着方块了
         this.rot = this.heldRot.clone();
         held = true;
      }

      this.heldRot = null;
      this.heldTarget = null;
      if (this.rot != null && !held) {
  // yaw 就近接在服务端转头后面（不跨整圈），再按鼠标灵敏度对齐 GCD
         this.rot[0] = server[0] + Mth.wrapDegrees(this.rot[0] - server[0]);
         if (this.fixRotation.get() && !this.unfairPitch()) {
  // applyGCDFix 会把 pitch 夹回 ±90，Unfair 两种的翻转就没了
            this.rot = RotationUtil.applyGCDFix(server, this.rot);
         }

         if (!this.unfairPitch()) {
            this.rot[1] = Mth.clamp(this.rot[1], -90.0F, 90.0F);
         }

         if (this.acaDiagTick) {
  // GCD 对齐也可能把边缘射线推开，重新选一个最近且实际命中的面上角度。
            if (this.data != null && !this.hits(this.rot, this.data.blockPos, this.data.facing)) {
               float[] hitRotation = this.closestToFace(this.data.blockPos, this.data.facing, server[0], server[1]);
               if (this.fixRotation.get()) {
                  hitRotation = RotationUtil.applyGCDFix(server, hitRotation);
               }

               if (this.hits(hitRotation, this.data.blockPos, this.data.facing)) {
                  this.rot = hitRotation;
               }
            }

  // AimStep 只在最终转头上补一次鼠标计数，并保留已经命中的边缘射线。
            float[] aimed = this.acaAimStep(server, this.rot);
            if (this.data == null || !this.hits(this.rot, this.data.blockPos, this.data.facing)
               || this.hits(aimed, this.data.blockPos, this.data.facing)) {
               this.rot = aimed;
            }
         }

         if (this.rotIsLast) {
            this.lastRotation = this.rot.clone();
         }
      }

      if (this.rot != null) {
         if (this.customRot() && !this.holdingInput) {
  // 这一步已经在 computeRotation 里按 Rotations Smooth 平滑过了；这里只登记平滑参数，关掉/没目标时按同一套参数转回视角
            RotationUtil.setSmoothedRotation(this.rot, MovementCorrection.SILENT, this.smoothMode.getValue(),
               this.minYawRotSpeed.getValue(), this.maxYawRotSpeed.getValue(), this.minPitchRotSpeed.getValue(), this.maxPitchRotSpeed.getValue(),
               this.bezierP0.getValue(), this.bezierP1.getValue(), this.bezierP2.getValue(), this.bezierP3.getValue(),
               this.bezierP4.getValue(), this.bezierP5.getValue(), this.bezierP6.getValue(), this.bezierP7.getValue(),
               this.elasticity.getValue(), this.dampingFactor.getValue(), this.smoothlyResetRotation.get());
         } else {
            RotationUtil.setRotation(this.rot, MovementCorrection.SILENT, false);
         }
      }
      if (this.data != null && !this.edgeTelly() && this.waitingForEagleSneak) {
         this.tellyJumpTicks++;
         if (this.tellyJumpTicks == this.tellyEagleTick.getValue().intValue() && !mc.options.keyShift.isDown()) {
            mc.options.keyShift.setDown(true);
         }

         if (this.tellyJumpTicks == this.tellyEagleTick.getValue().intValue() + this.keepEagleSneakTick.getValue().intValue()) {
            mc.options.keyShift.setDown(false);
            this.waitingForEagleSneak = false;
            this.tellyJumpTicks = 0;
         }
      }

  // 向下自救：搜不到可贴的面（已经掉离桥了），下面又没有近处的地面
      if (this.data == null && !this.speedTelly() && this.tryDownRescue(true)) {
         this.placeNote = "down rescue start";
         this.trace();
         return;
      }

  // 定身自救：正在下落，2 tick 后脚已经低于要贴的方块，正常放来不及
      if (this.stuckRescue.get() && !this.speedTelly() && this.data != null && this.canPlace && !this.rescuing && this.needsStuck() && this.startRescue()) {
         this.placeNote = "stuck rescue start";
         if (this.rotation != null) {
            float[] sent = this.server();
            this.rot = new float[]{sent[0] + Mth.wrapDegrees(this.rotation[0] - sent[0]), Mth.clamp(this.rotation[1], -90.0F, 90.0F)};
            RotationUtil.setRotation(this.rot, MovementCorrection.SILENT, false);
         }

         this.trace();
         return;
      }

      this.place();
  // 有可贴的面但正常放置接不住，连续 2 tick 还在往下掉就向下自救
      if (!this.rescuing && !this.speedTelly() && this.tryDownRescue(false)) {
         this.placeNote = this.placeNote + " | down rescue start";
      }

      this.trace();
   }

  /**
  * 被打飞（水平 ≥1.5）：Knockback Rescue 的 60 tick 窗口。
  * Edge MovementUtils.onPacketRec：冻结中收到击退，解冻后用新速度。
  */
   @EventTarget
   public void onPacket(PacketEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      if (event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundUseItemOnPacket use && mc.level != null) {
         BlockPos against = use.getHitResult().getBlockPos();
         Direction dir = use.getHitResult().getDirection();
         BlockPos placed = against.relative(dir);
         if (Debug.on(Debug.Channel.SCAFFOLD) && mc.player != null) {
  // ACA ScaffoldAngle: angle between the server-side look and the placed->against vector (> 90 flags 15 VL)
            float[] look = RotationUtil.serverRotation;
            String angle = "-";
            if (look != null && look.length >= 2) {
               Vec3 dirVec = Vec3.directionFromRotation(look[1], look[0]);
               double dot = -(dirVec.x * dir.getStepX() + dirVec.y * dir.getStepY() + dirVec.z * dir.getStepZ());
               angle = String.format("%.1f", Math.toDegrees(Math.acos(Mth.clamp(dot, -1.0, 1.0))));
            }
            wtf.moonlight.Client.LOGGER.info("[ScaffoldTrace] C08 t={} placed={} face={} acaAngle={} look={} rescue={} frozen={}",
               mc.player.tickCount, placed.toShortString(), dir, angle,
               look == null || look.length < 2 ? "-" : String.format("%.1f/%.1f", look[0], look[1]),
               this.rescuing ? (this.rescueDown ? "down" : "stuck") : "-", this.cancelMove ? "1" : "0");
         }
      }

      if (event.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket) {
         this.tower.onSetback();
      }

      if (event.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket velocity
         && mc.player != null
         && velocity.id() == mc.player.getId()) {
         if (Math.hypot(velocity.movement().x, velocity.movement().z) >= 1.5) {
            this.bigVelocityTicks = 60;
         }

         if (this.cancelMove) {
            this.froquietMotion = velocity.movement();
         }
      }
   }

   private void cancelMove() {
      if (!this.cancelMove && mc.player != null) {
         this.cancelMove = true;
         this.froquietMotion = mc.player.getDeltaMovement();
         this.froquietFall = mc.player.fallDistance;
      }
   }

   private void resetMove() {
      if (this.cancelMove && mc.player != null && this.froquietMotion != null) {
         mc.player.setDeltaMovement(this.froquietMotion);
         mc.player.fallDistance = this.froquietFall;
      }

      this.cancelMove = false;
      this.froquietMotion = null;
   }

  /** Edge MovementUtils.onTick PRE：每 tick 开头恢复被冻结的速度。 */
   @EventTarget
   public void onFreezeTick(TickEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      this.resetMove();
   }

  /** Edge EntityMoveEvent：冻结中这一 tick 不移动。 */
   @EventTarget
   public void onFreezeMove(wtf.moonlight.events.player.MoveEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      if (this.cancelMove && this.froquietMotion != null) {
         mc.player.setDeltaMovement(this.froquietMotion);
         mc.player.fallDistance = this.froquietFall;
         event.setCancelled(true);
      }
   }

  /**
  * Normal mode faces away from the walking direction. With toggle sprint (or the sprint key) vanilla starts sprinting
  * whenever the corrected input happens to be forward, and the next jump then adds the 0.2 sprint boost along the
  * sent yaw, i.e. backwards: the trace showed the speed falling to ~0.03 on those ticks and the bridge being lost.
  * Grim also only predicts sprinting with forward input, and ACA ScaffoldSprinting adds 45 VL for a sprint within
  * 400 ms of a placement. SprintEvent runs after aiStep's sprint decision and before travel/jump.
  */
   @EventTarget
   public void onNormalSprint(wtf.moonlight.events.player.SprintEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      if (!this.edgeNormal() || mc.player == null) return;
  // OnTick keeps the server rotation on the view between placements, so the input is not flipped and sprint is legit.
      if (this.rotations.is("On Tick")) return;
      if (mc.player.isSprinting()) mc.player.setSprinting(false);
   }

  // ---- Cover（原 Moonlight Clutch 的覆盖搭路）----

  /** Mode = Cover：Clutch 的覆盖搭路接管。 */
   public boolean cover() {
      return this.mode.is("Cover") && !this.swift();
   }

   private boolean coverKeepYOn() {
      return this.cover() && this.coverKeepY.get();
   }

  /** Cover 要接的那一层：Keep Y 时是起跳那一层，否则是脚下。 */
   private int coverLayer() {
      int feet = Mth.floor(mc.player.getY() - 1.0);
      if (!this.coverKeepY.get()) {
         return feet;
      }

      boolean tower = mc.options.keyJump.isDown() && !MovementUtil.isMoving();
      if (this.coverY == Integer.MIN_VALUE || mc.player.onGround() || tower || feet < this.coverY) {
  // 落地 / 原地搭塔 / 掉到这层下面：重新锁到脚下
         this.coverY = feet;
      }

      return this.coverY;
   }

  /** Cover 用 On Tick（= 原版 Clutch 的 1.17+Snap）。 */
   private boolean coverOnTick() {
      return this.rotations.is("On Tick");
   }

  /**
  * 原版 Clutch.onUpdate：脚下那格空了，就在脚下一圈（Search Distance）和往下两层里，
  * 按离玩家的距离挑最近的、朝玩家那一面能贴的方块，一格格往脚下接。
  */
   private void coverUpdate() {
      this.placedThisTick = false;
      this.placeNote = "";
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (mc.player.onGround() && this.coverTrigger.is("Auto Disable")) {
         this.coverRelease();
         this.setEnabled(false);
         return;
      }

      if (this.isEnabled(Fly.class)
         || this.coverTrigger.is("Predictive") && !(wtf.moonlight.util.player.PlayerUtil.isOverVoid() && wtf.moonlight.util.player.PlayerUtil.predictOverVoid(100))
         || this.coverFallCheck.get() && wtf.moonlight.component.FallDistanceComponent.distance < this.coverFall.getValue()) {
         this.coverRelease();
         this.trace();
         return;
      }

      BlockPos below = BlockPos.containing(mc.player.getX(), this.coverLayer(), mc.player.getZ());
      if (!this.isAir(below)) {
         this.coverRelease();
         this.trace();
         return;
      }

      this.blockSlot = null;
      if (!this.mostBlocks() && this.isValid(mc.player.getMainHandItem())) {
         this.blockSlot = new SlotData(mc.player.getInventory().getSelectedSlot(), InteractionHand.MAIN_HAND);
      } else {
         int hotbar = this.hotbarBlockSlot();
         if (hotbar != -1) {
            this.blockSlot = new SlotData(hotbar, InteractionHand.MAIN_HAND);
         }
      }

      if (this.blockSlot == null || !this.hasBlocks(this.blockSlot)) {
         this.placeNote = "cover: no blocks";
         this.coverRelease();
         this.trace();
         return;
      }

      this.selectSlot(this.blockSlot.slot);
      if (this.isEnabled(Blink.class)) {
         this.getModule(Blink.class).setEnabled(false);
      }

      if (this.coverOnTick()) {
         int limit = this.coverInstant.get() ? this.coverMax.getValue().intValue() : 1;
         for (int i = 0; i < limit && this.isAir(below); i++) {
            PlaceData d = this.coverFind(below);
            if (d == null) {
               break;
            }

            this.data = d;
            int before = this.placeCount;
            this.onTickPlace(d.blockPos, d.facing);
            if (this.placeCount == before) {
               break;
            }
         }
      } else {
         this.coverPlacePending();
         PlaceData d = this.isAir(below) ? this.coverFind(below) : null;
         this.coverPending = d;
         if (d != null) {
            this.data = d;
            this.rot = BlockUtil.getFaceRotation(d.facing, d.blockPos);
            RotationUtil.setRotation(this.rot, this.fixRotation.get() ? MovementCorrection.SILENT : MovementCorrection.OFF, true);
         }
      }

      if (this.coverStuck.get() && (this.placedThisTick || this.coverPending != null)) {
         KillAura aura = this.getModule(KillAura.class);
         if (!this.coverStucking && (aura == null || aura.target == null)) {
            wtf.moonlight.component.StuckComponent.setStuck(true, true);
            this.coverStucking = true;
         }
      }

      this.trace();
   }

  /** 非 On Tick：上一 tick 发出去的转头射中了目标那一面才放（原版 Clutch 是按一下右键，下一 tick 用准星放）。 */
   private void coverPlacePending() {
      PlaceData d = this.coverPending;
      this.coverPending = null;
      float[] sent = GrimPlaceComponent.lastSentRotation();
      if (d == null || sent == null || !this.isAir(d.blockPos.relative(d.facing))) {
         return;
      }

      BlockHitResult ray = this.ray(sent);
      if (!this.hits(ray, d.blockPos, d.facing)) {
         this.placeNote = "cover: miss";
         return;
      }

      InteractionResult result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, ray);
      if (!result.consumesAction()) {
         this.placeNote = "cover: rejected " + result;
         return;
      }

      if (this.noSwing.get()) {
         mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      } else {
         mc.player.swing(InteractionHand.MAIN_HAND);
      }

      this.placeCount++;
      this.placedThisTick = true;
      this.lastPlacePosition = this.previousBlock = d.blockPos.relative(d.facing);
      this.placeNote = "cover placed " + this.lastPlacePosition.toShortString();
   }

  /** 原版 Clutch.startSearch：脚下 + 一圈（按到玩家的距离排序），先找同一层，再往下一层、两层。 */
   private PlaceData coverFind(BlockPos below) {
      List<BlockPos> queue = new ArrayList<>();
      queue.add(below.below());
      float range = this.coverSearch.getValue();
      int dist = (int)range;
      for (int x = -dist; x <= dist; x++) {
         for (int z = -dist; z <= dist; z++) {
            if (Math.sqrt(x * x + z * z) < range) {
               queue.add(below.offset(x, 0, z));
            }
         }
      }

      queue.sort(Comparator.comparingDouble(BlockUtil::getCenterDistance));
      for (int down = 0; down <= 2; down++) {
         for (BlockPos pos : queue) {
            PlaceData d = this.coverCheck(pos.below(down));
            if (d != null) {
               return d;
            }
         }
      }

      return null;
   }

  /** 原版 Clutch.searchBlock：贴朝玩家的那个水平面（低于脚 3 格时贴顶面），要放的格是空的、从服务端眼睛射得中。 */
   private PlaceData coverCheck(BlockPos block) {
      if (this.isAir(block) || ScaffoldUtil.isContainer(mc.level.getBlockState(block).getBlock())) {
         return null;
      }

      Direction face = block.getY() <= mc.player.getY() - 3.0
         ? Direction.UP
         : BlockUtil.getHorizontalFacingEnum(block, mc.player.getX(), mc.player.getZ());
      if (!this.isAir(block.relative(face))) {
         return null;
      }

      if (this.coverOnTick()) {
         Vec3 aimPoint = this.faceAimPoint(block, face);
         if (!GrimPlaceComponent.legalPlace(block, face, new AABB(block), aimPoint)) {
            return null;
         }

         float[] aim = this.onTickAim(this.claimedEye(), aimPoint);
         return GrimPlaceComponent.postFlyingHits(block, aim[0], aim[1]) ? new PlaceData(block, face) : null;
      }

      float[] rotation = BlockUtil.getFaceRotation(face, block);
      return this.hits(this.ray(rotation), block, face) ? new PlaceData(block, face) : null;
   }

  /** 不接了：放掉 Cover 自己开的定身和等着放的目标。 */
   private void coverRelease() {
      this.coverPending = null;
      if (this.coverStucking) {
         wtf.moonlight.component.StuckComponent.setStuck(false, false);
         this.coverStucking = false;
      }
   }

  /** Edge RotationAppliedEvent → place()：只用本 tick 要发出去的转头做射线。 */
   private void place() {
      if (this.data == null || this.blockSlot == null) {
         return;
      }

      if (!this.canPlace) {
         this.placeNote = "skip canPlace";
         return;
      }

      if (!this.isAir(this.data.blockPos.relative(this.data.facing))) {
  // data 在刚放完、还没走过去时会停在旧的那一面上。不要求射线命中的模式（Hypixel、Normal 2 …）会照样发 C08，
  // 客户端 Fail、服务端拒绝，Grim 还会记 RotationPlace，之后 pre-flying 锁住好几 tick 一块都放不了
         this.placeNote = "occupied";
         return;
      }

      if (this.rotations.is("On Tick") && !this.holdingInput) {
         this.onTickPlace(this.data.blockPos, this.data.facing);
         return;
      }

      if (this.rot == null) {
         this.placeNote = "no rotation";
         return;
      }

      BlockHitResult ray = this.ray(this.rot);
      boolean hit = this.hitsFrom(this.claimedEye(), this.rot, this.data.blockPos, this.data.facing);
      if (!hit && this.needsHit()) {
         this.placeNote = "miss " + (ray == null ? "null" : ray.getBlockPos().toShortString() + "/" + ray.getDirection());
         return;
      }

      if (hit && (this.heypixel() || this.holdingInput || this.speedTelly()) && this.duplicateRotPlace.get()) {
         if (!this.avoidDuplicateRotation()) {
            return;
         }

         ray = this.ray(this.rot);
      }

      if (this.acaDiagTick && !this.holdingInput) {
         String blocked = this.acaPlaceBlocked(ray);
         if (blocked != null) {
            this.placeNote = blocked;
            return;
         }
      }

  // Two perpendicular placements one tick apart count as a 138 ms pair in ACA's batch. Wait while the batch so far
  // is ahead of ACA's expected total, as long as the player still stands on something after this tick.
      if (this.heypixelPace() && !this.holdingInput && mc.player.onGround() && this.acaBatchSize > 0
         && this.acaQualifies(this.data) && this.acaContinues(this.data)
         && this.acaOrthogonal(this.acaLastFace, this.data.facing.getOpposite())
         && System.currentTimeMillis() - this.acaBatchStart < (this.acaExpected + 138.0) * 1.05
         && this.standsNextTick()) {
         this.placeNote = "aca diag pace";
         return;
      }

      if (!GrimPlaceComponent.preFlyingOk(this.data.blockPos)) {
  // 刚被 RotationPlace 标记过：Grim 这段时间还要求放块前的（上一个包的）转头也看着方块，否则取消放置。
  // 这 tick 只转头，下一 tick 转头没变（lastRotation 仍命中）时再放
         this.placeNote = "wait pre-flying";
         this.heldRot = this.rot.clone();
         this.heldTarget = this.data.blockPos;
         return;
      }

      if (this.blockSlot.hand == InteractionHand.MAIN_HAND) {
         this.selectSlot(this.blockSlot.slot);
      }

      if (this.interactItem.get()) {
         mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
      }

      BlockHitResult target = hit && ray != null
         ? ray
         : new BlockHitResult(this.faceCenter(this.data), this.data.facing, this.data.blockPos, false);
      InteractionResult result = mc.gameMode.useItemOn(mc.player, this.blockSlot.hand, target);
      if (!result.consumesAction()) {
         this.placeNote = "rejected " + result;
         return;
      }

      this.placeCount++;
      this.oldPlaced = true;
      this.placedThisTick = true;
      this.lastPlacePosition = this.data.blockPos.relative(this.data.facing);
      this.previousBlock = this.lastPlacePosition;
      this.lastPlacedDeltaYaw = Math.abs(Mth.wrapDegrees(this.rot[0] - this.server()[0]));
      this.acaOnPlaced(this.data);
      this.placeNote = "placed " + this.lastPlacePosition.toShortString();
      if (this.noSwing.get()) {
         mc.getConnection().send(new ServerboundSwingPacket(this.blockSlot.hand));
      } else {
         mc.player.swing(this.blockSlot.hand);
      }
   }

  /**
  * Grim DuplicateRotPlace：放块时的 |Δyaw| &gt; 2 且与上次放块时相同（差 &lt; 1e-4）会被标记。
  * 先把 yaw 挪一个鼠标计数，还射得中就用挪过的转头（同时改本 tick 要发的转头），否则这 tick 不放。
  */
   private boolean avoidDuplicateRotation() {
      float delta = Math.abs(Mth.wrapDegrees(this.rot[0] - this.server()[0]));
      if (delta <= 2.0F || Float.isNaN(this.lastPlacedDeltaYaw) || Math.abs(delta - this.lastPlacedDeltaYaw) >= 1.0E-4F) {
         return true;
      }

      float f = (float)(mc.options.sensitivity().get() * 0.6F + 0.2F);
      float step = f * f * f * 8.0F * 0.15F;
      for (float sign : new float[]{1.0F, -1.0F}) {
         float[] moved = new float[]{this.rot[0] + sign * step, this.rot[1]};
         if (this.hitsFrom(this.claimedEye(), moved, this.data.blockPos, this.data.facing)) {
            this.rot = moved;
            RotationUtil.setRotation(moved, MovementCorrection.SILENT, false);
            return true;
         }
      }

      this.placeNote = "duplicate rot";
      return false;
   }
  /**
  * Edge 在 StrafeEvent 里 jump() + spoofJumpInput()：1.21.2+ 服务端（Grim knownInput）只在发出去的 PlayerInput 里有跳跃键时才算跳。
  * 这里直接把跳跃键写进输入：原版本 tick 起跳，PlayerInput 包也带上 jump。
  */
   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.swift()) return;
      if (this.cover()) {
  // Cover Keep Y：和 Keep Y 一样走路时自动跳（Jump Mode），按住跳跃 = 往上搭
         if (this.coverKeepY.get() && mc.player != null && mc.player.onGround() && !mc.options.keyJump.isDown()
            && MovementUtil.isMoving() && this.jumpModeWants()) {
            event.setJumping(true);
         }
         return;
      }
      if (mc.player == null || this.blockSlot == null || !this.hasBlocks(this.blockSlot)) {
         return;
      }

      if (this.speedTelly() && this.stCoast && !mc.player.onGround()) {
  // 原版 LandingPreview：照现在的速度会落过最后一块，这 tick 松开移动键
         event.setForward(0.0F);
         event.setStrafe(0.0F);
      } else if (this.holdingInput) {
  // Edge MovementUtils.requestInputHold：移动键清零，跳跃/潜行保留
         event.setForward(0.0F);
         event.setStrafe(0.0F);
      } else if (this.acaPaceBudget > 0 && mc.player.onGround() && this.acaCoastGapOk()
         && this.heypixel() && !this.edgeTelly()) {
         event.setForward(0.0F);
         event.setStrafe(0.0F);
         this.acaPaceBudget--;
         this.acaLastCoastTick = mc.player.tickCount;
         this.acaCoasts++;
      } else if (this.acaShouldCoast()) {
         event.setForward(0.0F);
         event.setStrafe(0.0F);
         this.acaLastCoastTick = mc.player.tickCount;
         this.acaCoasts++;
      }

      int needGround = this.heypixel() && this.smoothed.get() && this.safeMode.get() && !this.testOnGround.get() ? 1 : 0;
      if ((this.edgeTelly() || this.keepY())
         && mc.player.ed().onGroundTicks > needGround
         && !mc.options.keyJump.isDown()
         && MovementUtil.isMoving()) {
         if (this.jumpModeWants() && (!this.speedTelly() || this.speedTellyTakeoff())) {
            event.setJumping(true);
         }

         if (this.eagle.get()) {
            this.waitingForEagleSneak = true;
            this.tellyJumpTicks = 0;
         }
      }

      if (this.edgeTelly() && this.eagle.get()) {
         event.setSneaking(this.placeCount % 4 == 0);
      }
   }

  /** Jump Mode：Normal = 一直跳；Parkour = 前面一两格是空的才跳；None = 不跳。 */
   private boolean jumpModeWants() {
      return switch (this.jumpMode.getValue()) {
         case "Normal" -> true;
         case "Parkour" -> {
            double yaw = Math.toRadians(mc.player.getYRot());
            double dx = -Math.sin(yaw);
            double dz = Math.cos(yaw);
            BlockPos front1 = BlockPos.containing(mc.player.getX() + dx, mc.player.getY() - 0.1, mc.player.getZ() + dz);
            BlockPos front2 = BlockPos.containing(mc.player.getX() + dx * 2.0, mc.player.getY() - 0.1, mc.player.getZ() + dz * 2.0);
            yield mc.level.getBlockState(front1).isAir() || mc.level.getBlockState(front2).isAir();
         }
         default -> false;
      };
   }

   private float[] server() {
      return RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
   }

  /** old.jar 上一次算出的转头：没有目标时沿用（原版 previousRotation）。 */
   private float[] moonlightLast;
   private float derpYaw;
  /** old.jar God Bridge：站在地上时判断自己在方块哪一侧（左 / 右 45°）。 */
   private boolean isOnRightSide;
  /** old.jar Telly Smooth Rotations 的转头（smoothRotation）。 */
   private float[] smoothRotation = new float[]{0.0F, 85.0F};
  /** old.jar placed：放过一块之前转头 = 视角（Reverse 就停在第一次放块时的视角）。 */
   private boolean oldPlaced;
   private float[] reverseRot;

  /**
  * old.jar（Moonlight old.jar Scaffold.getRotations）照抄。原版只在 canPlace 时把转头发出去（Early Rotation 关），
  * 所以 Telly 地面阶段不转；没有要贴的方块时沿用上一次的转头。
  * 走路方向：原版 getRawDirection 读 moveForward/moveStrafing，这里静默转头会按服务端转头改写 xxa/zza（背身一次下一 tick 就算成"往后走"、yaw 再翻 180°），
  * 所以按实际按键算（{@link #keyDirection()}）。
  */
   private float[] moonlightRotation() {
      if (this.rotations.is("Derp")) {
         this.derpYaw += 30.0F;
         return this.canPlace ? new float[]{this.derpYaw, 85.0F} : null;
      }

      if (this.rotations.is("God Bridge") && mc.player.onGround()) {
  // 原版这里还有一段"脚下和前面都是空气就换边"，判断写成了 IBlockState instanceof BlockAir，永远不成立，等于没有
         float movingYaw = this.keyDirection() + 180.0F;
         double rad = Math.toRadians(movingYaw);
         this.isOnRightSide = Math.floor(mc.player.getX() + Math.cos(rad) * 0.5) != Math.floor(mc.player.getX())
            || Math.floor(mc.player.getZ() + Math.sin(rad) * 0.5) != Math.floor(mc.player.getZ());
      }

      if (!this.oldPlaced) {
         this.reverseRot = new float[]{mc.player.getYRot(), mc.player.getXRot()};
      }

      if (!this.canPlace) {
         return null;
      }

      if (this.rotations.is("Reverse")) {
  // 原版 Reverse 没有自己的算法：转头一直是视角，放过一块之后停在那时的视角
         return this.reverseRot == null ? null : this.reverseRot.clone();
      }

      if (this.rotations.is("Hypixel")) {
         return this.hypixelRotation();
      }

      if (this.data == null) {
         return this.moonlightLast == null ? null : this.moonlightLast.clone();
      }

      BlockPos pos = this.data.blockPos;
      Direction face = this.data.facing;
      float[] r = switch (this.rotations.getValue()) {
         case "Normal", "Speed Telly" -> RotationUtil.getRotations(this.faceCenter(this.data));
         case "Normal 2" -> RotationUtil.getRotations(pos);
         case "Normal 3" -> this.getBestRotation(pos, face);
         case "Smart Center" -> RotationUtil.getRotations(this.smartCenter(this.data));
  // 原版 ScaffoldUtil.getHitVecOptimized：整格方块那一面上离眼睛最近的点
         case "Strict" -> RotationUtil.getRotations(MathUtil.closestPointOnFace(new AABB(pos), face, mc.player.getEyePosition()));
         case "Back" -> new float[]{
            RotationUtil.oppositeYaw(MovementUtil.getBindsDirection(mc.player.getYRot())),
            (float)(75.0 + Math.random() + mc.player.ed().offGroundTicks * 0.2)
         };
         case "God Bridge" -> {
            float movingYaw = this.keyDirection() + 180.0F;
            boolean straight = Math.round(movingYaw / 45.0F) * 45 % 90 == 0;
            float yaw = straight ? movingYaw + (this.isOnRightSide ? 45 : -45) : movingYaw;
            yield this.scanPitch(Math.round(yaw / 45.0F) * 45.0F, pos);
         }
         case "Custom" -> this.scanPitch(this.keyDirection() + this.customYaw.getValue(), pos);
         case "Unfair Pitch" -> new float[]{mc.player.getYRot(), 180.0F - RotationUtil.getRotations(this.smartCenter(this.data))[1]};
         case "Unfair Smart Center" -> {
            float[] temp = RotationUtil.getRotations(this.smartCenter(this.data));
            yield Math.abs(temp[0] - mc.player.getYRot()) > 135.0F ? new float[]{temp[0] + 180.0F, 180.0F - temp[1]} : temp;
         }
         default -> null;
      };
      if (r != null) {
         this.moonlightLast = r.clone();
      }

      return r == null ? null : r.clone();
   }

  /**
  * old.jar Custom / God Bridge：pitch 从 Min 到 Max 每 0.01° 一条射线，留最后一个射到方块的（= 范围内能用的最大 pitch）。
  * 这里从大往小扫、第一个就停，结果一样；扫不到就沿用上一次。
  */
   private float[] scanPitch(float yaw, BlockPos pos) {
      for (float pitch = this.maxPitch.getValue() - 0.01F; pitch >= this.minPitch.getValue(); pitch -= 0.01F) {
         BlockHitResult ray = this.ray(new float[]{yaw, pitch});
         if (ray != null && ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(pos)) {
            return new float[]{yaw, pitch};
         }
      }

      return this.moonlightLast;
   }

  /** old.jar Hypixel：直走时背身 ±118°（取离目标方块近的一边），斜走 +132°；pitch 用 Normal 3 的。 */
   private float[] hypixelRotation() {
      if (this.targetBlock == null) {
         return null;
      }

      float dir = this.keyDirection();
      float yaw = dir;
      if (Math.round((dir + 180.0F) / 45.0F) * 45 % 90 == 0) {
         float toTarget = RotationUtil.getRotations(this.targetBlock)[0];
         if (Math.abs(Mth.wrapDegrees(toTarget - dir - 118.0F)) < Math.abs(Mth.wrapDegrees(toTarget - dir + 118.0F))) {
            yaw += 118.0F;
         } else {
            yaw -= 118.0F;
         }
      } else {
         yaw += 132.0F;
      }

      if (this.data != null) {
         this.hypixelPitch = this.getBestRotation(this.data.blockPos, this.data.facing)[1];
      }

      return new float[]{yaw, this.hypixelPitch};
   }

  /**
  * old.jar Telly Smooth Rotations（onMotion 里的 smoothRotation）：地上看前方，离地后背身按键方向偏 115°（按着跳）/ 125°，
  * 斜按 W+A / W+D、单按 A / D 各有自己的偏角；pitch 从 85 往下到 61，留最低的、射到方块且不是顶面的那个。
  */
   private float[] tellySmoothRotation() {
      float yawView = mc.player.getYRot();
      float base = MovementUtil.getBindsDirection(yawView);
      float wrapped = Mth.wrapDegrees(yawView);
      boolean z2 = Math.abs(wrapped % 90.0F) <= 10.0F || Math.abs(wrapped % 90.0F) >= 80.0F;
      boolean left = mc.options.keyLeft.isDown();
      boolean right = mc.options.keyRight.isDown();
      boolean forward = mc.options.keyUp.isDown();
      boolean ground = mc.player.onGround();
      if (!ground) {
         this.smoothRotation[0] = base - 90.0F;
      }

      if (!right || !left) {
         if (this.canPlace) {
            this.smoothRotation[0] = base - (mc.options.keyJump.isDown() ? 115.0F : 125.0F);
         } else if (ground) {
            this.smoothRotation[0] = base;
         }
      }

      if (left && forward) {
  // 原版 z2 两个分支写的是同一组数
         if (this.canPlace) {
            this.smoothRotation[0] = base - 155.0F;
         } else if (ground) {
            this.smoothRotation[0] = base - 150.0F;
         }
      }

      if (right && forward) {
         if (this.canPlace) {
            this.smoothRotation[0] = base - 133.0F;
         } else if (ground) {
            this.smoothRotation[0] = base - 128.0F;
         }
      }

      if (left && !forward) {
         if (this.canPlace) {
            this.smoothRotation[0] = base - 127.0F;
         } else if (ground) {
            this.smoothRotation[0] = base;
         }
      }

      if (right && !forward) {
         if (this.canPlace) {
            this.smoothRotation[0] = base - 125.0F;
         } else if (ground) {
            this.smoothRotation[0] = base;
         }
      }

      for (int i = 85; i > 60; i--) {
         BlockHitResult ray = this.ray(new float[]{this.smoothRotation[0], i});
         if (ray != null && ray.getType() == HitResult.Type.BLOCK && ray.getDirection() != Direction.UP) {
            this.smoothRotation[1] = i;
         }
      }

      return this.smoothRotation.clone();
   }

  /** 本 tick 要发的转头；null = 不转（OnTick 只在放块那一 tick 自己发；Telly 下没到放块时机也不转）。 */
   private float[] computeRotation(boolean force) {
      if (this.holdingInput) {
  // Edge 定身自救（所有模式同款）：冻结中对准脚下要补的那一面，yaw 改动最小
         if (this.data == null) {
            return null;
         }

         float[] server = this.server();
         return this.closestToFace(this.data.blockPos, this.data.facing, server[0], server[1]);
      }

      if (this.speedTelly()) {
         return this.speedTellyRotation();
      }

      if (this.heypixel()) {
         if (this.heypixelAcaDiagonal()) {
  // Grim + ACA：Heypixel 斜搭时两个面轮流点，getBRot 每块都甩 40~170° yaw（还会甩到前方触发疾跑）
  // → ACA Scaffold Rotation（方差/单次 >35°）+ Sprinting。斜搭改用 ACA 那套：yaw 固定在走路方向正后方、只调 pitch
            this.acaDiagTick = true;
            return this.acaRot();
         }

         return this.getBRot(force);
      }

      if (!this.oldRotation()) {
         return null;
      }

      float[] target = this.tellySmooth() ? this.tellySmoothRotation() : this.moonlightRotation();
      if (target == null || !this.customRotationSetting.get()) {
         return target;
      }

  // old.jar Custom Rotation Setting：按 Rotations Smooth 从服务端转头往目标走一步（速度在 Min~Max 之间随机）
      return RotationUtil.smooth(this.server(), target, this.smoothMode.getValue(),
         MathUtil.randomizeInt(this.minYawRotSpeed.getValue(), this.maxYawRotSpeed.getValue()),
         MathUtil.randomizeInt(this.minPitchRotSpeed.getValue(), this.maxPitchRotSpeed.getValue()),
         this.bezierP0.getValue(), this.bezierP1.getValue(), this.bezierP2.getValue(), this.bezierP3.getValue(),
         this.bezierP4.getValue(), this.bezierP5.getValue(), this.bezierP6.getValue(), this.bezierP7.getValue(),
         this.elasticity.getValue(), this.dampingFactor.getValue());
   }

  /** Rotation Mode = Speed Telly 的状态（每跳一个转出 / 背身 / 转回循环）。 */
   private final SpeedTellyRotation speedTellyRot = new SpeedTellyRotation();

   private float[] speedTellyRotation() {
      float[] server = this.server();
      PlaceData d = this.data;
      boolean needsBlock = d != null && this.isAir(d.blockPos.relative(d.facing));
      SpeedTellyRotation.PitchSolver solver = !needsBlock ? null : (yaw, fraction) -> this.speedTellyPitch(yaw, fraction, d);
  // 原版：这一跳的块都放上了才转回（落点在已有方块上除外）。早先按 landsWithin(2)/landsWithin(1) 提前转回，
  // 4 格平搭的最后一块经常没放上，gametest 里直接踩空掉下去。
      boolean mayReturn = !needsBlock;
      float[] r = this.speedTellyRot.tick(server, this.keyDirection(), mc.player.onGround(), needsBlock, mayReturn,
         this.speedTellyDrift(), this.speedTellyDriftSpeed(), solver);
      if (this.speedTellyRot.placing() && needsBlock && !this.hits(r, d.blockPos, d.facing)) {
  // 这一跳的背身 yaw 射不中（拐弯、台阶、往上搭）：退回离当前转头最近的命中角度
         float[] face = this.closestToFace(d.blockPos, d.facing, server[0], server[1]);
         if (face != null && this.hits(face, d.blockPos, d.facing)) {
            r = face;
         }
      }

      this.speedTellyRot.sent(r);
      return r;
   }

  /** 这一跳起跳的那一格（桥最前面那块）和搭路方向；在地面上每 tick 更新。 */
   private BlockPos stLedge;
   private Direction stOut;
   private boolean stFlatJump;
   /** 已经搭过开头的 4 格平搭。 */
   private boolean stOpened;
   /** 目标格和玩家碰撞箱重叠，这一 tick 放不了。 */
   private boolean stBlocked;
  /** 这一 tick 松开移动键（防止落点一跳比一跳靠前）。 */
   private boolean stCoast;

  /**
  * 原版 BridgeAim：平搭 flatFace(i) = 起跳格往前第 i 格的前面；speed 跳 speedFace(0..3) =
  * 起跳格的前面、前一格的上面、上一层往前两格（落地高一格）。按顺序取第一个还没放的面（前一个放好了才贴得上）。
  * 原版第 5 块（帽子）不放，对应原版 Recovery 的 4 块。
  */
   private PlaceData speedTellyTarget() {
      this.stBlocked = false;
      this.stCoast = false;
      if (mc.player.onGround()) {
         Direction out = Direction.fromYRot(this.keyDirection());
         BlockPos ledge = mc.player.getOnPos();
         if (this.isAir(ledge)) {
            this.stLedge = null;
            return null;
         }

         for (int i = 0; i < 4 && !this.isAir(ledge.relative(out)) && this.isAir(ledge.relative(out).above()); i++) {
            ledge = ledge.relative(out);
         }

         this.stLedge = ledge;
         this.stOut = out;
  // 原版的 speed 跳是疾跑跳（起跳冲量 0.42 + 水平 ~0.29/tick，3 格内升 1 格）。不疾跑时一跳只走 1 格多、
  // 升不到上一层，speedFace 的下一层会在玩家身子里，直接掉下去；这时按 4 格平搭走。
         this.stFlatJump = !this.stOpened || this.speedTellyShape.is("Flat") || !this.speedTellyCanRise();
         return null;
      }

      if (this.stLedge == null) {
         return null;
      }

      if (!this.stOpened && mc.player.getY() > this.stLedge.getY() + 1.3) {
         this.stOpened = true;
      }

      this.stCoast = this.speedTellyOvershoots();
      AABB box = this.nextTickBox();
      for (int i = 0; i < 4; i++) {
         PlaceData face = this.speedTellyFace(i);
         BlockPos dest = face.blockPos.relative(face.facing);
         if (!this.isAir(dest)) {
            continue;
         }

         if (this.isAir(face.blockPos)) {
            return null;
         }

  // 只挡“现在身体就压在这格里”的情况（服务端会拒绝）。下一 tick 才踩进去的那格必须现在放：
  // 平搭/速搭要放的就是自己马上要落脚的那格，用 nextTickBox 会把每一块都挡掉，人直接踩空。
         this.stBlocked = mc.player.getBoundingBox().deflate(1.0E-3).intersects(new AABB(dest));
         if (this.stBlocked) {
  // 这一面就在玩家身子里：射线永远射不中，放着也只会 miss。跳到下一面（更前 / 上一层），
  // 否则会一直卡在这一面上原地跳（gametest 里 tellysprint 只放 4 块就停住）。
            continue;
         }

         return face;
      }

      return null;
   }

  /**
   * 这一跳能不能升一格（原版 speed 跳）：要疾跑，而且起跳时已经是满疾跑速度（~0.287/tick），
   * 一跳才跨得够 3 格、升得上 1 格。0.22 只有 2 格多一点的射程，台阶块会正好落在玩家身子里：
   * 射线射不中、又不算“空中可放”，同时“会越过”预测一直成立把移动键按住不放，人就原地一跳一跳卡住。
   */
   private boolean speedTellyCanRise() {
      if (!mc.player.isSprinting()) {
         return false;
      }

      Vec3 out = new Vec3(this.stOut.getStepX(), 0.0, this.stOut.getStepZ());
      double along = mc.player.getDeltaMovement().dot(out);
      return along >= 0.26;
   }

  /**
  * 按住移动键的话落地时离起跳格中心多远（沿搭路方向）超过目标：speed 跳落在第 4 块（中心 3 格远）上，
  * 落点超过 3.1 下一跳就要更晚起跳、落得更远，几跳之后就踩空。平搭落在 4 格的那一排上，目标 3.6。
  */
   private boolean speedTellyOvershoots() {
      Vec3 along = new Vec3(this.stOut.getStepX(), 0.0, this.stOut.getStepZ());
      double p = mc.player.position().subtract(Vec3.atCenterOf(this.stLedge)).dot(along);
      double s = mc.player.getDeltaMovement().dot(along);
      double y = mc.player.getY();
      double vy = mc.player.getDeltaMovement().y;
      double floor = this.stLedge.getY() + (this.stFlatJump ? 1.0 : 2.0);
      double accel = mc.player.isSprinting() ? 0.026 : 0.02;
      for (int tick = 0; tick < 20; tick++) {
         s += accel;
         p += s;
         s *= 0.91;
         y += vy;
         if (vy < 0.0 && y <= floor) {
            boolean opener = this.stFlatJump && !this.speedTellyShape.is("Flat");
            return p > (!this.stFlatJump ? 3.1 : opener ? 4.0 : 3.6);
         }

         vy = (vy - 0.08) * 0.98;
      }

      return false;
   }

  /** 离桥中线（起跳格中心那条线）多远，沿 axis+90°（Minecraft yaw+90 的方向 = (-cos, -sin)）。 */
   private double speedTellyDrift() {
      if (this.stLedge == null) {
         return 0.0;
      }

      return mc.player.position().subtract(Vec3.atCenterOf(this.stLedge)).dot(this.speedTellySide());
   }

  /** 横向速度（同 drift 的正方向）。原版背身偏角用的是 drift + 4·横向速度。 */
   private double speedTellyDriftSpeed() {
      return this.stLedge == null ? 0.0 : mc.player.getDeltaMovement().dot(this.speedTellySide());
   }

   private Vec3 speedTellySide() {
      double axis = Math.toRadians(Math.round(this.keyDirection() / 90.0F) * 90.0F);
      return new Vec3(-Math.cos(axis), 0.0, -Math.sin(axis));
   }

  /**
  * 原版在起跳格的前沿起跳：第一块（起跳格的前面）要眼睛越过那一面才看得见，空中 3 tick 转身后马上就能贴上。
  * 在格子中间就跳的话要到快落地才看得见，后面几块就来不及了。
  */
   private boolean speedTellyTakeoff() {
      if (this.stLedge == null || this.stOut == null) {
         return true;
      }

      Vec3 along = new Vec3(this.stOut.getStepX(), 0.0, this.stOut.getStepZ());
      double edge = mc.player.position().subtract(Vec3.atCenterOf(this.stLedge)).dot(along);
      double speed = mc.player.getDeltaMovement().dot(along);
      return edge >= 0.42 || edge + speed > 0.75;
   }

   private PlaceData speedTellyFace(int index) {
      BlockPos ledge = this.stLedge;
      Direction out = this.stOut;
      if (this.stFlatJump) {
         return new PlaceData(ledge.relative(out, index), out);
      }

      BlockPos first = ledge.relative(out);
      return switch (index) {
         case 0 -> new PlaceData(ledge, out);
         case 1 -> new PlaceData(first, Direction.UP);
         case 2 -> new PlaceData(first.above(), out);
         default -> new PlaceData(first.above().relative(out), out);
      };
   }

  /** 沿给定 yaw 从服务端眼睛扫 pitch，取射中目标面那一段里 fraction 处的 pitch（原版 BridgeAim 只调 pitch）。 */
   private float speedTellyPitch(float yaw, double fraction, PlaceData d) {
      Vec3 eye = this.claimedEye();
      float low = Float.NaN;
      float high = Float.NaN;
      for (float pitch = 90.0F; pitch >= -10.0F; pitch -= 0.5F) {
         if (this.hitsFrom(eye, new float[]{yaw, pitch}, d.blockPos, d.facing)) {
            if (Float.isNaN(high)) {
               high = pitch;
            }

            low = pitch;
         } else if (!Float.isNaN(high)) {
            break;
         }
      }

      if (Float.isNaN(high)) {
         return Float.NaN;
      }

      float pitch = high + (low - high) * (float)fraction;
      return this.hitsFrom(eye, new float[]{yaw, pitch}, d.blockPos, d.facing) ? pitch : (high + low) * 0.5F;
   }

  // ---- Rotation Mode = Heypixel（Edge getBRot + ACA 背身斜搭），2026-11-30 版原样恢复 ----
  /** Still standing on something after this tick's movement (so a placement can wait one tick). */
   private boolean standsNextTick() {
      AABB next = this.nextTickBox();
      for (AABB box : wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, next.move(0.0, -0.05, 0.0))) {
         if (box.maxY <= next.minY + 1.0E-3) return true;
      }
      return false;
   }

  /**
  * ACA：像正常玩家搭路那样，背对搭路方向、低头看着脚下那块的侧面，直线搭路时转头基本不动。
  * AntiCheatAddition 判定放块时用的是服务端最后收到的位置和转头（放块包先于本 tick 的移动包到达）：
  * <ul>
  *  <li>转头只在射不中时才改（ACA ScaffoldRotation 只统计真正发出去的转头包，不动就没有数据）。</li>
  *  <li>目标 = 从服务端已知的眼睛，直着往后看要贴那一面的中间（yaw 正对搭路反方向，pitch 按眼睛离面的距离算）；
  *  眼睛还没越过那一面时按下一 tick 的眼睛预瞄。拐弯/斜搭/够不着时退回 closestToFace。</li>
  *  <li>每 tick 最多转 30°（ACA 放块前 125ms 内单次 Δyaw&gt;35 记一次），不平滑、不等待，所以不拖慢放块。</li>
  * </ul>
  * 放块条件（ACA Angle / 放置速率）在 {@link #acaPlaceBlocked()}。
  */
   private float[] acaRot() {
      float[] server = this.server();
      float back = this.acaBackYaw();
      if (this.data == null) {
  // 还在实心方块上走：先转成往后低头的姿势，到边缘时不用一下转 180°
         if (Float.isNaN(back) || !mc.player.onGround()) {
            return new float[]{server[0], server[1]};
         }

         float pitch = server[1] > 70.0F ? server[1] : 82.0F;
         return this.acaFinish(server, new float[]{server[0] + Mth.wrapDegrees(back - server[0]), pitch}, 90.0F);
      }

      BlockPos pos = this.data.blockPos;
      Direction face = this.data.facing;
      if (this.hits(server, pos, face) && this.acaAngleOk(server, face)) {
         return new float[]{server[0], server[1]};
      }

      float[] target = null;
  // Heypixel 半斜借用时一律走"yaw 固定在背后、只调 pitch"：直线段也一样，不在两套瞄法之间切
      boolean straight = !this.acaDiagTick && (Float.isNaN(back) || Math.abs(Mth.wrapDegrees(face.getOpposite().toYRot() - back)) < 12.0F);
      if (face.getAxis().isHorizontal() && !straight) {
         if (!this.isAir(pos.relative(face))) {
  // 这一块刚放好，data 还没换到下一块（下一块点哪个面还不知道）：先不动
            return new float[]{server[0], server[1]};
         }

  // 斜着搭：yaw 保持在走路方向的正后方（两个面轮流点），只在这个 yaw 附近找射得中的点。
  // 找不到（或要偏开 15° 以上）就 yaw 不动、只调 pitch：两个面之间来回甩 yaw 时，Grim 偶尔拿上一个转头判，会 RotationPlace
         float backYaw = server[0] + Mth.wrapDegrees(back - server[0]);
         target = this.closestToFace(pos, face, backYaw, server[1]);
         if (!this.hits(target, pos, face) || Math.abs(Mth.wrapDegrees(target[0] - back)) > 15.0F) {
            Vec3 eye = this.claimedEye();
            Vec3 c = this.faceCenter(this.data);
            float pitch = RotationUtil.getRotations(c.x, c.y, c.z, eye.x, eye.y, eye.z)[1];
            target = new float[]{backYaw, Mth.clamp(pitch, -90.0F, 90.0F)};
         }
      } else if (face.getAxis().isHorizontal()) {
  // 刚放下的那块已经占了位置（data 要等脚下变成空气才换到它）：直接按下一块来瞄，不来回摆
         BlockPos sup = pos;
         for (int i = 0; i < 3 && !this.isAir(sup.relative(face)); i++) {
            sup = sup.relative(face);
         }

         Vec3 eye = this.claimedEye();
         target = sup.equals(pos) ? this.acaPose(pos, face, eye) : null;
         if (target == null || !this.hits(target, pos, face)) {
  // 眼睛还没越过那一面：按下一 tick 的眼睛预瞄（转头这 tick 先到位，下一 tick 放的时候不用再转）
            Vec3 motion = mc.player.getDeltaMovement();
            float[] pre = this.acaPose(sup, face, eye.add(motion.x, 0.0, motion.z));
            if (pre == null) {
  // 还差得远：假设眼睛越过面 0.12 来瞄，走过去的这段时间转头保持不变
               double along = this.acaPastPlane(sup, face, eye);
               Vec3 shifted = eye.add(face.getStepX() * (0.12 - along), 0.0, face.getStepZ() * (0.12 - along));
               pre = this.acaPose(sup, face, shifted);
            }

            target = pre;
         }
      }

      if (target == null || !this.acaAngleOk(target, face)) {
         target = this.closestToFace(pos, face, server[0], server[1]);
      }

  // ACA ScaffoldRotation 只在连续搭路的放块上查（放块前 125ms 单次 Δyaw>35）；新位置（开头、拐弯）可以转快一点
      boolean continuous = this.acaLastBlock != null && (this.acaLastBlock.equals(pos) || this.acaLastBlock.equals(pos.relative(face)));
  // ACA 方差（1 秒内每 tick 转动量的方差 >70）：一次 40° 就够了，Heypixel 斜搭借用时压到 18°
      return this.acaFinish(server, target, this.acaDiagTick ? 18.0F : continuous ? 30.0F : 90.0F);
   }

  /** 走路方向的正后方（接近 45° 的倍数时吸附过去）；没在走返回 NaN。 */
  /** Heypixel（非 Telly）走路搭路（直线 / 半斜 / 斜）：改用 acaRot 的背身只调 pitch 瞄法，松开移动键 40 tick 内保持。 */
   private boolean heypixelAcaDiagonal() {
      if (this.edgeTelly() || this.data == null || !this.data.facing.getAxis().isHorizontal()) {
         this.acaDiagLatch = 0;
         return false;
      }

  // 直线、半斜、斜着都一样：yaw 固定在想走的方向正后方、只调 pitch。
  // getBRot 每块按最近的面重新找 yaw（直线也会甩 30~70°，半斜在两个面之间甩），ACA Scaffold Rotation 的方差/大幅转头就是这么来的
      float back = this.intendedBackYaw();
      if (!Float.isNaN(back)) {
         this.acaDiagLatch = 40;
         this.acaDiagBack = back;
      } else if (this.acaDiagLatch > 0) {
  // 松开移动键（边缘停一下）时保持原来的朝向
         this.acaDiagLatch--;
      }

      return this.acaDiagLatch > 0;
   }

   private float acaBackYaw() {
      if (this.acaDiagTick) {
  // Heypixel 半斜：按玩家想走的方向（视角 + 按键）定背身 yaw。不能用速度：静默移动修正按 8 个方向取整，
  // 背身 yaw 跟着速度走就会自己锁到轴上，玩家斜着按 W 实际却直着走
         float back = this.intendedBackYaw();
         if (Float.isNaN(back)) {
            return this.acaDiagBack;
         }

         this.acaDiagBack = back;
         return back;
      }

      return this.rawBackYaw();
   }

  /** 视角 + 实际按下的移动键 → 想走的方向的反方向；没按移动键返回 NaN。 */
   private float intendedBackYaw() {
      float forward = (mc.options.keyUp.isDown() ? 1.0F : 0.0F) - (mc.options.keyDown.isDown() ? 1.0F : 0.0F);
      float strafe = (mc.options.keyLeft.isDown() ? 1.0F : 0.0F) - (mc.options.keyRight.isDown() ? 1.0F : 0.0F);
      if (forward == 0.0F && strafe == 0.0F) {
         return Float.NaN;
      }

      float dir = MovementUtil.getRawDirectionRotation(mc.player.getYRot(), strafe, forward);
      float back = Mth.wrapDegrees(dir + 180.0F);
      float snapped = Math.round(back / 45.0F) * 45.0F;
      return Math.abs(Mth.wrapDegrees(back - snapped)) < 3.0F ? snapped : back;
   }

   private float rawBackYaw() {
  // 用实际速度的方向（静默转头下 xxa/zza 已经按服务端转头换算过，不能拿来算方向）
      Vec3 v = mc.player.getDeltaMovement();
      if (!MovementUtil.isMoving() || v.x * v.x + v.z * v.z < 0.0025) {
         return Float.NaN;
      }

      float back = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-v.x, v.z)) + 180.0F);
      float snapped = Math.round(back / 45.0F) * 45.0F;
      return Math.abs(Mth.wrapDegrees(back - snapped)) < 10.0F ? snapped : back;
   }

  /** 限速并按 GCD 对齐；ACA AimStep 在统一的转头收尾阶段只应用一次。 */
   private float[] acaFinish(float[] server, float[] target, float maxStep) {
      float[] next = limitRotation(server, target, maxStep);
      return RotationUtil.applyGCDFix(server, next);
   }

  /** ACA PacketAnalysis AimStep：一个轴动了超过 1°、另一个轴完全没动会被记一次（计数器 8，+20）；没动的那个轴补一个鼠标计数。 */
   private float[] acaAimStep(float[] server, float[] next) {
      next = next.clone();
  // ACA PacketAnalysis AimStep：一个轴动了超过 1°、另一个轴完全没动会被记一次（计数器 8）；没动的那个轴补一个鼠标计数
      float f = (float)(mc.options.sensitivity().get() * 0.6F + 0.2F);
      float unit = f * f * f * 8.0F * 0.15F;
      float dYaw = next[0] - server[0];
      float dPitch = next[1] - server[1];
      if (Math.abs(dYaw) < unit * 0.5F && Math.abs(dPitch) > 0.9F) {
         this.acaNudge = -this.acaNudge;
         next[0] = server[0] + this.acaNudge * unit * (1 + (this.placeCount % 3));
      } else if (Math.abs(dPitch) < unit * 0.5F && Math.abs(dYaw) > 0.9F && Math.abs(server[1]) < 89.0F) {
         next[1] = server[1] + (server[1] > 0.0F ? -unit : unit);
      }

      return next;
   }

  /** 从 eye 直着往后看 face 那一面的中间；eye 没越过面（或离得太远够不着）时返回 null。 */
   private float[] acaPose(BlockPos pos, Direction face, Vec3 eye) {
      double past = this.acaPastPlane(pos, face, eye);
      if (past <= 0.01 || past > 1.5) {
         return null;
      }

      double px = face.getStepX() > 0 ? pos.getX() + 1.0 : face.getStepX() < 0 ? pos.getX() : Mth.clamp(eye.x, pos.getX() + 0.2, pos.getX() + 0.8);
      double pz = face.getStepZ() > 0 ? pos.getZ() + 1.0 : face.getStepZ() < 0 ? pos.getZ() : Mth.clamp(eye.z, pos.getZ() + 0.2, pos.getZ() + 0.8);
      double py = Mth.clamp(eye.y - 2.1, pos.getY() + 0.2, pos.getY() + 0.8);
      float[] r = RotationUtil.getRotations(px, py, pz, eye.x, eye.y, eye.z);
      float[] server = this.server();
      r[0] = server[0] + Mth.wrapDegrees(r[0] - server[0]);
      r[1] = Mth.clamp(r[1], -90.0F, 90.0F);
      return r;
   }

  /** 眼睛越过 face 那一面多远（沿面的法线方向，正数 = 在方块外面）。 */
   private double acaPastPlane(BlockPos pos, Direction face, Vec3 eye) {
      return switch (face) {
         case EAST -> eye.x - (pos.getX() + 1.0);
         case WEST -> pos.getX() - eye.x;
         case SOUTH -> eye.z - (pos.getZ() + 1.0);
         case NORTH -> pos.getZ() - eye.z;
         default -> 0.0;
      };
   }

  /** ACA ScaffoldAngle：视线和"新方块指向被点方块"的方向夹角不超过 90°。 */
   private boolean acaAngleOk(float[] rotation, Direction face) {
      Vec3 look = mc.player.getLookCustom(rotation[0], rotation[1]);
      return look.x * -face.getStepX() + look.y * -face.getStepY() + look.z * -face.getStepZ() >= 0.0;
   }

  /** 每 tick 最多转 maxStep 度（按距离等比缩小两个轴）。 */
   private static float[] limitRotation(float[] from, float[] to, float maxStep) {
      float dYaw = Mth.wrapDegrees(to[0] - from[0]);
      float dPitch = to[1] - from[1];
      double dist = Math.hypot(dYaw, dPitch);
      if (dist <= maxStep) {
         return new float[]{from[0] + dYaw, to[1]};
      }

      float k = (float)(maxStep / dist);
      return new float[]{from[0] + dYaw * k, Mth.clamp(from[1] + dPitch * k, -90.0F, 90.0F)};
   }

  /**
  * ACA 放块前检查，返回不能放的原因（null = 可以放）。服务端用的是最后收到的位置和转头：
  * <ul>
  *  <li>Angle：上一个发出去的转头也得朝着被点的方块（计数器 4，+15）。</li>
  *  <li>放置速率：客户端照着 ACA ScaffoldBatch 记（连续搭路 6 块一批，批内 5 个间隔的平均值不能低于 238ms，
  *  相邻两块面互相垂直的那一对按 138ms 算）。每批第 6 块到得太早就等，只要下一 tick 还站得住；
  *  批与批之间的间隔 ACA 不算。</li>
  * </ul>
  */
   private String acaPlaceBlocked(BlockHitResult ray) {
      if (!this.acaAngleOk(this.server(), this.data.facing)) {
         return "aca angle";
      }

  // Grim RotationPlace post-flying：照 GrimPlaceComponent 的模型（两个眼高、上一个/这一个 yaw）再确认一次
      if (this.rot != null && !GrimPlaceComponent.postFlyingHits(this.data.blockPos, this.rot[0], this.rot[1])) {
         return "grim post miss";
      }

  // Grim PositionPlace：眼睛高度范围（加移动阈值）整个都得在被点的面外面
      Vec3 aim = ray != null ? ray.getLocation() : this.faceCenter(this.data);
      return GrimPlaceComponent.placeVerdict(this.data.blockPos, this.data.facing, new AABB(this.data.blockPos), aim) == 1 ? "grim position" : null;
   }

  /**
  * ACA 放置速率：每 tick 看当前这一批（连续搭路，最多 6 块）是不是比 ACA 要求的快。
  * 走路直线搭路约 231ms 一块，ACA 要批内平均 ≥238ms；放块本身不能晚（第一次射得中时已经越过边缘 0.1~0.25），
  * 所以快了就松开移动键 1 tick（少走约 0.2 格 ≈ 50ms），不停下（停下 175ms 以上是 ACA SafewalkTiming）。
  */
  /**
  * At least 2 ticks since the last coast. tickCount restarts on respawn / world change while acaLastCoastTick kept
  * the old world's value, so the gap stayed negative and pacing never coasted again (2026-11-26 log: c=0 all run).
  */
   private boolean acaCoastGapOk() {
      int gap = mc.player.tickCount - this.acaLastCoastTick;
      return gap >= 2 || gap < 0;
   }

   private boolean acaShouldCoast() {
      if (!this.heypixelPace() || this.acaBatchSize <= 0 || this.acaLastBlock == null || this.holdingInput || !mc.player.onGround()) {
         return false;
      }

      if (!this.acaCoastGapOk()) {
         return false;
      }

  // 下一块按直线算，加上前面几块的期望值 × (1 + 3%) + 余量，现在离下一次放块还早就不用管
      long elapsed = System.currentTimeMillis() - this.acaBatchStart;
  // 前两块的面互相垂直 = 斜着搭，下一对也按 138ms 算
      double nextExpected = this.acaOrthogonal(this.acaPrevFace, this.acaLastFace) && this.acaOrthogonal(this.acaPrev2Face, this.acaPrevFace) ? 138.0 : ACA_DELAY;
  // Heypixel: placements land on 50 ms ticks and reach the server with jitter, keep 5% instead of 3%
      double ideal = (this.acaExpected + nextExpected) * (this.heypixelPace() ? 1.05 : 1.03)
         + (this.heypixelPace() ? 0.0 : ACA_MARGIN * this.acaBatchSize / (ACA_BATCH - 1.0));
      double eta = this.acaEtaMillis();
      return eta >= 0.0 && elapsed + eta < ideal;
   }

  /** 按现在的速度，还要多少毫秒眼睛越过下一块的面（越过 0.1 才射得中）；不在直线搭路上返回 -1。 */
   private double acaEtaMillis() {
      Direction face = this.acaLastFace == null ? null : this.acaLastFace.getOpposite();
      if (face == null || !face.getAxis().isHorizontal()) {
         return -1.0;
      }

      double past = this.acaPastPlane(this.acaLastBlock, face, this.claimedEye());
      Vec3 motion = mc.player.getDeltaMovement();
      double speed = motion.x * face.getStepX() + motion.z * face.getStepZ();
      if (speed < 0.05 || past > 0.3) {
         return -1.0;
      }

      return Math.max(0.0, 0.1 - past) / speed * 50.0;
   }

  /** 放块成功后更新 ACA 批次的客户端记录。 */
   private void acaOnPlaced(wtf.moonlight.module.impl.movement.Scaffold.PlaceData d) {
      if (!this.acaQualifies(d)) {
         return;
      }

      BlockPos placed = d.blockPos.relative(d.facing);
      Direction placeFace = d.facing.getOpposite();
      long now = System.currentTimeMillis();
      if (!this.acaContinues(d) || this.acaBatchSize == 0) {
         this.acaBatchSize = 1;
         this.acaBatchStart = now;
         this.acaExpected = 0.0;
      } else {
         this.acaExpected += this.acaOrthogonal(this.acaLastFace, placeFace) ? 138.0 : ACA_DELAY;
         if (++this.acaBatchSize >= ACA_BATCH) {
            this.acaBatchSize = 0;
         }
      }

      this.acaLastBlock = placed;
      if (this.heypixel() && !this.edgeTelly()) {
  // ACA 批内平均间隔要 ≥ 期望值（直线那对 238ms、互相垂直那对 138ms）。正常走路直线 ~231ms、半斜 ~180ms 都略快，
  // 每放一块看看这一批已经快了多少，下一块之前补上（松一 tick 移动键约慢 40ms）
         double ahead = this.acaBatchSize == 0 || this.acaBatchSize == 1 ? 0.0 : this.acaExpected * 1.05 + 15.0 - (now - this.acaBatchStart);
         this.acaPaceBudget = ahead > 0.0 ? Math.min(4, (int)Math.ceil(ahead / 35.0)) : 0;
      }
      this.acaPrev2Face = this.acaPrevFace;
      this.acaPrevFace = this.acaLastFace;
      this.acaLastFace = placeFace;
   }

  /** ACA Scaffold 的前提：水平放、新方块周围只有被点的那一块。 */
   private boolean acaQualifies(wtf.moonlight.module.impl.movement.Scaffold.PlaceData d) {
      if (!d.facing.getAxis().isHorizontal()) {
         return false;
      }

      BlockPos placed = d.blockPos.relative(d.facing);
      int around = 0;
      for (Direction dir : Direction.values()) {
         BlockPos n = placed.relative(dir);
         if (!mc.level.getBlockState(n).isAir() && mc.level.getFluidState(n).isEmpty()) {
            around++;
         }
      }

      return around == 1;
   }

  /** ACA：这次点的就是上一块放下的方块 = 连续搭路。 */
   private boolean acaContinues(wtf.moonlight.module.impl.movement.Scaffold.PlaceData d) {
      return this.acaLastBlock != null && this.acaLastBlock.equals(d.blockPos);
   }

   private boolean acaOrthogonal(Direction a, Direction b) {
      return a != null && b != null && a != b && a != b.getOpposite();
   }

  /** Edge getBRot（Heypixel）。rotIsLast = 返回的就是 lastRotation（Edge 里是同一个对象，后面的抖动/GCD 会写回去）。 */
   private float[] getBRot(boolean force) {
      float[] server = this.server();
      float yaw = mc.player.getYRot();
      wtf.moonlight.module.impl.movement.Scaffold.PlaceData d = this.data;
      float[] rotation;
      rotation = d != null ? this.closestToFace(d.blockPos, d.facing, server[0], server[1]) : null;
      if (rotation == null) {
         rotation = Math.abs(Mth.wrapDegrees(yaw + 100.0F - server[0])) < Math.abs(Mth.wrapDegrees(yaw - 100.0F - server[0]))
            ? new float[]{yaw + 100.0F, server[1]}
            : new float[]{yaw - 100.0F, server[1]};
      }

      if (this.holdingInput) {
         return d == null ? rotation : this.closestToFace(d.blockPos, d.facing, server[0], server[1]);
      }

      float diff = Mth.wrapDegrees(rotation[0] - server[0]);
      int off = mc.player.ed().offGroundTicks;
      int on = mc.player.ed().onGroundTicks;
      int rotTicks = this.rotTick.getValue().intValue();
      boolean jump = mc.options.keyJump.isDown();
      if (this.edgeTelly()) {
         if (jump && this.noUptelly.get()) {
            return rotation;
         }

         if (jump && this.randomSlow.get()) {
            this.ups++;
            if (this.ups % 2 == 0) {
               return rotation;
            }
         }

         if (!this.smoothed.get() || off >= rotTicks && !this.safeMode.get()) {
            if (this.snap.get() && jump) {
               if (this.lastData == null || off < rotTicks) {
                  return new float[]{yaw, 85.0F + (float)Math.random()};
               }
            } else if (off < rotTicks) {
               return new float[]{yaw, 85.0F + (float)Math.random()};
            }
         } else if (on > 0) {
            if (!this.safeMode.get() || this.testOnGround.get() && !jump) {
               return new float[]{yaw, 75.5F};
            }

            if (on == 1) {
               if (!force) {
                  rotation[0] = server[0] + smooth(diff, diff / 2.0F);
                  rotation[1] = 75.5F;
               } else if (d != null) {
                  rotation = this.closestToFace(d.blockPos, d.facing, yaw, server[1]);
               }

  // Edge ShiftRecode: McAccess.setNoJumpDelay(player, 2) —— 落地第 1 tick 压住跳跃冷却，
  // 按住空格 Up Telly 时先在地上停 1~2 tick 把脚下方块放上再起跳（缺这一行就是落地立刻再跳、没放上就掉）
               mc.player.noJumpDelay = 2;
            } else if (on == 2) {
               return new float[]{yaw, 75.5F};
            }
         } else {
            float step = off == 1 ? 80.0F : 50.0F;
            step -= MathUtil.randomizeFloat(0.001F, 0.005F);
            rotation[0] = server[0] + smooth(diff, step);
         }
      }

      if (this.lastRotation != null && d != null && this.hits(this.lastRotation, d.blockPos, d.facing)) {
         this.lastRotHold = 0;
         this.rotIsLast = true;
         return this.lastRotation;
      } else if (this.lastRotation != null && d != null && !this.alwaysUpdateRot.get() && off >= rotTicks && !this.hits(rotation, d.blockPos, d.facing)
         && this.lastRotHold < 1) {
  // Edge：这 tick 的转头射不中就先保持上一次的。但上一次也射不中时，下一 tick 又从同一个服务端转头算出同一个
  // 限速步、又射不中、又保持 —— 斜搭空中会锁死在落地那 tick 的半转角度上（trace: 10 tick 连续 miss null），
  // 一块都放不了直到掉下去。最多保持 1 tick，之后照常往目标面转
         this.lastRotHold++;
         this.lastRotation[0] += (float)Math.random();
         this.rotIsLast = true;
         return this.lastRotation;
      } else {
         this.lastRotHold = 0;
         this.lastRotation = rotation;
         this.rotIsLast = true;
         return rotation;
      }
   }

  /** Edge RotationUtils.smooth：把 diff 限制在 ±value。 */
   private static float smooth(float diff, float value) {
      if (Math.abs(diff) < value) {
         return diff;
      }

      return diff > 0.0F ? value : diff < 0.0F ? -value : 0.0F;
   }

  /** 实际按下的方向键对应的走路方向（不按键 = 视角方向），不受静默转头的移动修正影响。 */
   private float keyDirection() {
      float forward = (mc.options.keyUp.isDown() ? 1.0F : 0.0F) - (mc.options.keyDown.isDown() ? 1.0F : 0.0F);
      float strafe = (mc.options.keyLeft.isDown() ? 1.0F : 0.0F) - (mc.options.keyRight.isDown() ? 1.0F : 0.0F);
      return forward == 0.0F && strafe == 0.0F ? mc.player.getYRot() : MovementUtil.getRawDirectionRotation(mc.player.getYRot(), strafe, forward);
   }

  /** 从服务端已知位置的眼睛（最近一个带位置的飞行包）发出的方块射线；Grim 处理排队放置时用的就是这个位置。 */
   private BlockHitResult ray(float[] rotation) {
      return this.rayFrom(this.claimedEye(), rotation);
   }

   private BlockHitResult rayFrom(Vec3 eye, float[] rotation) {
      Vec3 look = mc.player.getLookCustom(rotation[0], rotation[1]);
      double reach = mc.player.blockInteractionRange();
      return wtf.moonlight.util.player.WorldUtil.rayTraceBlocks(mc.level, eye, eye.add(look.x * reach, look.y * reach, look.z * reach), false, true, false);
   }

   private boolean hits(BlockHitResult ray, BlockPos pos, Direction face) {
      return ray != null && ray.getType() == HitResult.Type.BLOCK && ray.getDirection() == face && ray.getBlockPos().equals(pos);
   }

  /**
  * 选转头用：从现在的服务端眼睛和本 tick 移动后的眼睛（下一 tick 的服务端眼睛）都要射中。
  * Grim 收到 C08 时马上用上一个包的转头 + 现在的服务端位置做 pre-flying 检查（被标记过后会取消放置），
  * 所以这 tick 发的转头下一 tick 放块时也得从那时的位置射中；两个都满足，放块就不依赖 Grim 的 buffer 状态。
  */
   private boolean hits(float[] rotation, BlockPos pos, Direction face) {
      return this.hitsFrom(this.claimedEye(), rotation, pos, face);
   }

   private boolean hitsFrom(Vec3 eye, float[] rotation, BlockPos pos, Direction face) {
      return this.hits(this.rayFrom(eye, rotation), pos, face) && this.safeHitFrom(eye, rotation, pos);
   }

   private boolean safeHit(float[] rotation, BlockPos pos) {
      return this.safeHitFrom(this.claimedEye(), rotation, pos);
   }

   private boolean safeHitFrom(Vec3 eye, float[] rotation, BlockPos pos) {
      AABB box = new AABB(pos);
      if (box.contains(eye)) {
         return true;
      }

      Vec3 look = mc.player.getLookCustom(rotation[0], rotation[1]);
      Vec3 end = eye.add(look.x * 4.49, look.y * 4.49, look.z * 4.49);
      return box.deflate(0.02).clip(eye, end).isPresent();
   }

  /** 服务端最近收到的位置上的眼睛。 */
   private Vec3 claimedEye() {
      Vec3 feet = GrimPlaceComponent.claimedFeet();
      return new Vec3(feet.x, feet.y + mc.player.getEyeHeight(), feet.z);
   }
  /**
  * Edge RotationUtils.getClosestToBlockFace：当前（服务端）转头射得中就不动；否则在目标面上取候选点
  * （眼睛投影点、面中心、沿 yaw 方向与面的交点、整面 5x5 网格），选能射中该面且 yaw 改动最小的。
  */
   private float[] closestToFace(BlockPos pos, Direction face, float lastYaw, float lastPitch) {
      float[] current = new float[]{lastYaw, lastPitch};
      if (this.hits(current, pos, face)) {
         return current;
      }

      VoxelShape shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
      AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
      Vec3 eye = this.claimedEye();
      double inset = MathUtil.randomizeFloat(0.1F, 0.15F);
      List<Vec3> points = new ArrayList<>();
      double fx = face.getStepX() > 0 ? box.maxX : face.getStepX() < 0 ? box.minX : (box.minX + box.maxX) * 0.5;
      double fy = face.getStepY() > 0 ? box.maxY : face.getStepY() < 0 ? box.minY : (box.minY + box.maxY) * 0.5;
      double fz = face.getStepZ() > 0 ? box.maxZ : face.getStepZ() < 0 ? box.minZ : (box.minZ + box.maxZ) * 0.5;
      if (face.getAxis() == Direction.Axis.Y) {
         points.add(new Vec3(Mth.clamp(eye.x, box.minX + inset, box.maxX - inset), fy, Mth.clamp(eye.z, box.minZ + inset, box.maxZ - inset)));
         points.add(new Vec3(fx, fy, fz));
      } else {
         points.add(new Vec3(fx, fy, fz));
         double yawRad = Math.toRadians(lastYaw);
         double dirX = -Math.sin(yawRad);
         double dirZ = Math.cos(yawRad);
         double bestX = fx;
         double bestZ = fz;
         if (face.getAxis() == Direction.Axis.Z && Math.abs(dirZ) > 1.0E-4) {
            double t = (fz - eye.z) / dirZ;
            if (t > 0.0) {
               bestX = Mth.clamp(eye.x + t * dirX, box.minX + inset, box.maxX - inset);
            }
         } else if (face.getAxis() == Direction.Axis.X && Math.abs(dirX) > 1.0E-4) {
            double t = (fx - eye.x) / dirX;
            if (t > 0.0) {
               bestZ = Mth.clamp(eye.z + t * dirZ, box.minZ + inset, box.maxZ - inset);
            }
         }

         for (double y = box.minY + 0.1; y < box.maxY; y += 0.4) {
            points.add(new Vec3(bestX, y, bestZ));
         }

         points.add(new Vec3(bestX, box.maxY - 0.1, bestZ));
         points.add(new Vec3(bestX, box.minY + 0.1, bestZ));
      }
      for (int i = 1; i <= 5; i++) {
         for (int j = 1; j <= 5; j++) {
            double a = (i - 0.5) / 5.0;
            double b = (j - 0.5) / 5.0;
            switch (face.getAxis()) {
               case X -> points.add(new Vec3(fx, Mth.lerp(a, box.minY, box.maxY), Mth.lerp(b, box.minZ, box.maxZ)));
               case Y -> points.add(new Vec3(Mth.lerp(a, box.minX, box.maxX), fy, Mth.lerp(b, box.minZ, box.maxZ)));
               case Z -> points.add(new Vec3(Mth.lerp(a, box.minX, box.maxX), Mth.lerp(b, box.minY, box.maxY), fz));
            }
         }
      }

      float[] best = null;
      double bestDiff = Double.MAX_VALUE;
      for (Vec3 p : points) {
         float[] r = RotationUtil.getRotations(p.x, p.y, p.z, eye.x, eye.y, eye.z);
         if (Math.abs(r[1]) > 89.9F) {
            r[0] = lastYaw;
         }

         r[0] = lastYaw + Mth.wrapDegrees(r[0] - lastYaw);
         if (!this.hits(r, pos, face)) {
            continue;
         }

         double diff = Math.abs(Mth.wrapDegrees(r[0] - lastYaw)) + Math.abs(r[1] - lastPitch) * 0.01;
         if (diff < bestDiff) {
            bestDiff = diff;
            best = r;
         }
      }

      if (best == null) {
         best = RotationUtil.getRotations(fx, fy, fz, eye.x, eye.y, eye.z);
         best[0] = lastYaw + Mth.wrapDegrees(best[0] - lastYaw);
      }

      return best;
   }

   private Vec3 faceCenter(wtf.moonlight.module.impl.movement.Scaffold.PlaceData d) {
      return new Vec3(
         d.blockPos.getX() + 0.5 + d.facing.getStepX() * 0.5,
         d.blockPos.getY() + 0.5 + d.facing.getStepY() * 0.5,
         d.blockPos.getZ() + 0.5 + d.facing.getStepZ() * 0.5
      );
   }
   private Vec3 smartCenter(wtf.moonlight.module.impl.movement.Scaffold.PlaceData d) {
      VoxelShape shape = mc.level.getBlockState(d.blockPos).getShape(mc.level, d.blockPos);
      AABB box = shape.isEmpty() ? new AABB(d.blockPos) : shape.bounds().move(d.blockPos);
      double cx = (box.minX + box.maxX) / 2.0;
      double cy = (box.minY + box.maxY) / 2.0;
      double cz = (box.minZ + box.maxZ) / 2.0;
      if (mc.level.getBlockState(d.blockPos).getBlock() instanceof StairBlock) {
         cy += 0.1;
      }

      return switch (d.facing) {
         case UP -> new Vec3(cx, box.maxY, cz);
         case DOWN -> new Vec3(cx, box.minY, cz);
         case NORTH -> new Vec3(cx, cy, box.minZ);
         case SOUTH -> new Vec3(cx, cy, box.maxZ);
         case WEST -> new Vec3(box.minX, cy, cz);
         case EAST -> new Vec3(box.maxX, cy, cz);
      };
   }

  /** 旧版 getBestRotation：面上 0.1 网格里离当前转头最近的点（Hypixel 用它的 pitch）。 */
   public float[] getBestRotation(BlockPos blockPos, Direction face) {
      float minX = face.getStepX() == 0 ? 0.1F : face.getStepX() > 0 ? 1.0F : 0.0F;
      float maxX = face.getStepX() == 0 ? 0.9F : minX;
      float minY = face.getStepY() == 0 ? 0.1F : face.getStepY() > 0 ? 1.0F : 0.0F;
      float maxY = face.getStepY() == 0 ? 0.9F : minY;
      float minZ = face.getStepZ() == 0 ? 0.1F : face.getStepZ() > 0 ? 1.0F : 0.0F;
      float maxZ = face.getStepZ() == 0 ? 0.9F : minZ;
      float[] bestRot = RotationUtil.getRotations(blockPos);
      double bestDist = RotationUtil.getRotationDifference(bestRot);
      for (float x = minX; x <= maxX; x += 0.1F) {
         for (float y = minY; y <= maxY; y += 0.1F) {
            for (float z = minZ; z <= maxZ; z += 0.1F) {
               Vec3 world = new Vec3(blockPos.getX() + x, blockPos.getY() + y, blockPos.getZ() + z);
               double diff = RotationUtil.getRotationDifference(world);
               if (diff < bestDist) {
                  bestDist = diff;
                  bestRot = RotationUtil.getRotations(world);
               }
            }
         }
      }

      return bestRot;
   }
  /**
  * OnTick：平时服务端转头 = 视角，客户端不转、不改移动；
  * 只在放块的这一 tick 用 C06 转过去 → C08 → C06 转回视角（{@link #onTickDuplicatePlace}），所有目标版本都这样发。
  * 射线都从服务端位置的眼睛（最近一个 C03 的位置）发出。
  */
   private void onTickPlace(BlockPos support, Direction facing) {
      Vec3 eye = this.claimedEye();
      Vec3 aimPoint = this.faceAimPoint(support, facing);
      if (!GrimPlaceComponent.legalPlace(support, facing, new AABB(support), aimPoint)) {
         this.placeNote = "ontick illegal";
         return;
      }

      float[] aim = this.onTickAim(eye, aimPoint);
      if (!GrimPlaceComponent.postFlyingHits(support, aim[0], aim[1])) {
         this.placeNote = "ontick aim miss";
         return;
      }

      this.onTickDuplicatePlace(support, facing, eye, aimPoint, aim);
   }

  /**
  * 真 OnTick（与  相同）：C06 转过去 → C08 → C06 转回视角，本 tick 自己的 C03 仍是视角，视角和移动全程不受影响。
  * <p>两个 C06 都带服务端已知的位置、上一个包的 onGround：1.17+ 目标版本下 Grim 认为这是 Mojang 的重复包（isMojangStupid），
  * 只更新转头，不算一 tick（不模拟移动，Timer / Post / AimDuplicateLook 都跳过）。
  * RotationPlace 1.9+ 多一个 (lastXRot, lastYRot) 方向 = 转过去的那个转头，post-flying 命中。
  */
   private void onTickDuplicatePlace(BlockPos support, Direction facing, Vec3 eye, Vec3 aimPoint, float[] aim) {
      Vec3 feet = GrimPlaceComponent.claimedFeet();
      boolean ground = GrimPlaceComponent.lastSentOnGround();
      float[] server = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      if (aim[0] != server[0] || aim[1] != server[1]) {
         this.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(feet.x, feet.y, feet.z, aim[0], aim[1], ground, mc.player.horizontalCollision));
      }

      Vec3 look = mc.player.getLookCustom(aim[0], aim[1]);
      double reach = mc.player.blockInteractionRange();
      HitResult ray = wtf.moonlight.util.player.WorldUtil.rayTraceBlocks(mc.level, eye, eye.add(look.x * reach, look.y * reach, look.z * reach), false, false, false);
      Vec3 hitVec = ray != null && ray.getLocation() != null && ray.getType() == HitResult.Type.BLOCK && ray.getDirection() == facing && support.equals(ray.getBlockPos())
         ? ray.getLocation()
         : aimPoint;
      boolean clicked = mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), support, facing, hitVec);
      if (clicked) {
         if (this.noSwing.get()) {
            mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
         } else {
            mc.player.swing(InteractionHand.MAIN_HAND);
         }
      }

  // 转回本 tick C03 要发的转头（不管放没放成功，都不把服务端转头留在方块上）。
  // KillAura 等还在接管转头时转回视角 = 方块→视角→目标，每放一块来回甩两次（疯狂转头）
      float[] view = RotationUtil.currentRotation != null && RotationUtil.currentRotation.length >= 2
         ? RotationUtil.currentRotation.clone()
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      float[] now = RotationUtil.serverRotation;
      if (now == null || now.length < 2 || now[0] != view[0] || now[1] != view[1]) {
         this.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(feet.x, feet.y, feet.z, view[0], view[1], ground, mc.player.horizontalCollision));
      }

      if (!clicked) {
         this.placeNote = "ontick REJECTED";
         return;
      }

      this.placeNote = "ontick ok (dup)";
      this.placeCount++;
      this.placedThisTick = true;
      this.lastPlacePosition = this.previousBlock = support.relative(facing);
   }

  /** support 那一面的中心往方块里 0.1。 */
   private Vec3 faceAimPoint(BlockPos support, Direction facing) {
      return new Vec3(
         support.getX() + 0.5 + facing.getStepX() * 0.4,
         support.getY() + 0.5 + facing.getStepY() * 0.4,
         support.getZ() + 0.5 + facing.getStepZ() * 0.4
      );
   }

  /** 从 eye 看向 aimPoint，yaw 就近接在服务端转头后面（不绕整圈），再套 GCD。 */
   private float[] onTickAim(Vec3 eye, Vec3 aimPoint) {
      float[] server = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      double dx = aimPoint.x - eye.x;
      double dy = aimPoint.y - eye.y;
      double dz = aimPoint.z - eye.z;
      float yaw = (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
      float[] aim = RotationUtil.applyGCDFix(server, new float[]{server[0] + Mth.wrapDegrees(yaw - server[0]), pitch});
      aim[1] = Mth.clamp(aim[1], -90.0F, 90.0F);
      return aim;
   }
  // ---- Edge 方块搜索

   public boolean doesNotContainBlock(int down) {
      return mc.level.getBlockState(BlockPos.containing(mc.player.getX(), mc.player.getY() - down, mc.player.getZ())).canBeReplaced();
   }

  /** Edge ClientRayTraceUtil.isIgnoredBlock：空气、液体、草等可替换的。 */
   private boolean isAir(BlockPos pos) {
      return mc.level.getBlockState(pos).canBeReplaced();
   }

   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData getBlockData(BlockPos pos) {
      wtf.moonlight.module.impl.movement.Scaffold.PlaceData d = this.getPos(pos);
      if (d == null) {
         BlockPos near = this.nearestSolidBelow();
         if (near == null) {
            return null;
         }

         Direction side = this.getPlaceSide(near);
         if (side == null) {
            return null;
         }

         d = new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(near, side);
      }

      return this.isAir(d.blockPos.relative(d.facing)) ? d : null;
   }

   private Direction getPlaceSide(BlockPos blockPos) {
      BlockPos playerPos = BlockPos.containing(mc.player.getX(), mc.player.getY(), mc.player.getZ());
      List<wtf.moonlight.module.impl.movement.Scaffold.PlaceData> list = new ArrayList<>();
      for (Direction dir : new Direction[]{Direction.EAST, Direction.NORTH, Direction.SOUTH, Direction.WEST}) {
         BlockPos side = blockPos.relative(dir);
         if (this.isAir(side) && !side.equals(playerPos)) {
            list.add(new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(side, dir));
         }
      }

      list.sort(Comparator.comparingDouble(e -> e.blockPos.distSqr(playerPos)));
      list.removeIf(e -> !this.isAir(e.blockPos.relative(e.facing)));
      return list.isEmpty() ? null : list.get(0).facing;
   }
  /** Edge getBlockPos：周围 10x10x10 里低于脚的实心方块，离玩家最近的那个。 */
   private BlockPos nearestSolidBelow() {
      BlockPos playerPos = BlockPos.containing(mc.player.getX(), mc.player.getY(), mc.player.getZ());
      BlockPos best = null;
      double bestDist = Double.MAX_VALUE;
      int bx = mc.player.getBlockX();
      int by = mc.player.getBlockY();
      int bz = mc.player.getBlockZ();
      for (int x = 5; x >= -4; x--) {
         for (int y = 5; y >= -4; y--) {
            for (int z = 5; z >= -4; z--) {
               BlockPos pos = new BlockPos(bx + x, by + y, bz + z);
               if (pos.getY() >= playerPos.getY() || !this.isPosSolid(pos)) {
                  continue;
               }

               double dist = pos.distSqr(playerPos);
               if (dist < bestDist) {
                  bestDist = dist;
                  best = pos;
               }
            }
         }
      }

      return best;
   }

   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData getPos(BlockPos pos) {
      if (this.isPosSolid(pos.offset(-1, 0, 0))) {
         return new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(pos.offset(-1, 0, 0), Direction.EAST);
      } else if (this.isPosSolid(pos.offset(1, 0, 0))) {
         return new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(pos.offset(1, 0, 0), Direction.WEST);
      } else if (this.isPosSolid(pos.offset(0, 0, 1))) {
         return new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(pos.offset(0, 0, 1), Direction.NORTH);
      } else if (this.isPosSolid(pos.offset(0, 0, -1))) {
         return new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(pos.offset(0, 0, -1), Direction.SOUTH);
      } else {
         return this.isPosSolid(pos.offset(0, -1, 0)) ? new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(pos.offset(0, -1, 0), Direction.UP) : null;
      }
   }
  /** Edge isPosSolid：能贴上去的实心方块（排除门/活板门/栅栏门、箱子等可交互方块、按钮、花、告示牌…）。 */
   private boolean isPosSolid(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      Block block = state.getBlock();
      if (state.canBeReplaced()
         || block instanceof net.minecraft.world.level.block.TrapDoorBlock
         || block instanceof net.minecraft.world.level.block.DoorBlock
         || block instanceof net.minecraft.world.level.block.FenceGateBlock
         || block instanceof net.minecraft.world.level.block.AnvilBlock
         || block instanceof net.minecraft.world.level.block.AbstractSkullBlock
         || block instanceof net.minecraft.world.level.block.SignBlock
         || block instanceof net.minecraft.world.level.block.ButtonBlock
         || block instanceof net.minecraft.world.level.block.FlowerPotBlock
         || block instanceof net.minecraft.world.level.block.ChorusFlowerBlock
         || block instanceof net.minecraft.world.level.block.FlowerBlock
         || block instanceof net.minecraft.world.level.block.TallFlowerBlock
         || block instanceof net.minecraft.world.level.block.WebBlock
         || block instanceof net.minecraft.world.level.block.DaylightDetectorBlock
         || block instanceof net.minecraft.world.level.block.NoteBlock
         || block instanceof net.minecraft.world.level.block.CraftingTableBlock
         || ScaffoldUtil.isContainer(block)) {
         return false;
      }

      return !state.getCollisionShape(mc.level, pos).isEmpty();
   }

  // ---- 旧 Scaffold 的定身自救（Stuck Rescue）和向下自救（Down Rescue），原样搬过来

   private static final int STUCK_CHAIN_MAX = 8;
   private static final int STUCK_BUDGET = 16;
   private static final int DOWN_CHAIN_MAX = 12;
  /** 起跳那一层的脚底高度（落地时更新）：向下自救判断"已经掉离搭路层"用。 */
   private double onGroundY;
  /** 定身自救的记录（写进 trace）。 */
   private String rescueNote = "";

  /**
  * Fall Fix：原版搜索都没找到时，按当前脚下往下 3 层、水平 ±2 格找一个空格子（不与玩家碰撞箱重叠、够得着），
  * 离脚下最近的优先，返回贴着它旁边某个实心方块那一面的放置。
  * 位置一律按碰撞箱算：Simulate 下这时 posX/posY/posZ 已被推前一个 motion，碰撞箱还在真实位置（= 服务端最近收到的位置）。
  */
   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData fallSearch() {
      AABB player = mc.player.getBoundingBox();
      double fx = (player.minX + player.maxX) / 2.0;
      double fz = (player.minZ + player.maxZ) / 2.0;
      Vec3 eye = new Vec3(fx, player.minY + mc.player.getEyeHeight(), fz);
      int footY = Mth.floor(player.minY);
      wtf.moonlight.module.impl.movement.Scaffold.PlaceData best = null;
      double bestDist = Double.MAX_VALUE;

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               BlockPos cell = new BlockPos(Mth.floor(fx) + dx, footY - dy, Mth.floor(fz) + dz);
               if (!(mc.level.getBlockState(cell).getBlock() instanceof AirBlock)) {
                  continue;
               }

               AABB cellBox = new AABB(cell);
               if (player.intersects(cellBox) || eye.distanceToSqr(new Vec3(cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5)) > 4.5 * 4.5) {
                  continue;
               }

               double cx = cell.getX() + 0.5 - fx;
               double cy = cell.getY() + 0.5 - (footY - 0.5);
               double cz = cell.getZ() + 0.5 - fz;
               double dist = cx * cx + cy * cy + cz * cz;
               if (dist >= bestDist) {
                  continue;
               }

               for (Direction face : Direction.values()) {
                  BlockPos support = cell.offset(face);
                  if (!ScaffoldUtil.canBePlacedOn(support) || ScaffoldUtil.isContainer(support.getBlock())) {
                     continue;
                  }

  // 被点的是 support 朝向 cell 的那一面：必须过 Grim FarPlace / PositionPlace（眼睛在这一面外侧）
  // 和 RotationPlace（从服务端位置看过去射得中）。之前不检查，链里会点到看不见的侧面/底面，被取消成幽灵方块
                  Direction clicked = face.getOpposite();
                  AABB box = new AABB(support);
                  Vec3 aim = new Vec3(
                     support.getX() + 0.5 + clicked.getStepX() * 0.4,
                     support.getY() + 0.5 + clicked.getStepY() * 0.4,
                     support.getZ() + 0.5 + clicked.getStepZ() * 0.4
                  );
                  if (GrimPlaceComponent.legalPlace(support, clicked, box, aim)) {
                     best = new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(support, clicked);
                     bestDist = dist;
                     this.fallAim = aim;
                     break;
                  }
               }
            }
         }
      }

      return best;
   }

  /**
  * 向下自救的路径搜索：从够得着的真实实心方块出发，一块接一块往下/往旁边接（每一步点前一块朝新格子那一面），
  * 直到脚下那一层（碰撞箱底面下面一格、脚的投影范围内）有方块。返回最优路径的第一步，fallAim 设为它的瞄准点。
  * 每一步按 Grim 的规则判（从服务端位置的眼睛）：FarPlace 超距 / RotationPlace 射线打不中的不走；
  * PositionPlace（眼睛不在被点面外侧）在悬空时躲不掉——点底面要求眼睛在方块底面以下，脚下的格子永远不满足——
  * 所以算作"代价"：Dijkstra 先让被标记的步数最少，再让方块数最少。
  * 不限制路径的标记步数，也不因本连接已有的估计 VL 放弃自救；仍优先选标记最少的路径。
  * 虚拟方块按整格算；路径上的格子不能和玩家/其他实体重叠（原版和服务端都会拒绝）。
  * 每个 tick 冻结后重新搜一次：已经放下的方块成了真实方块，下一步自然从它开始。
  */
   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData downSearch() {
      return this.downSearch(mc.player.getBoundingBox(), null, Integer.MAX_VALUE);
   }

  /**
  * @param player 玩家碰撞箱（可以是预测的下一 tick 位置）
  * @param feet  Grim 判定用的服务端脚下位置；null = 最近一次真实发出的位置
  * @param budget 路径最多允许几步被 PositionPlace 标记
  */
   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData downSearch(AABB player, Vec3 feet, int budget) {
      this.downFeet = feet;
      try {
         return this.downSearch0(player, budget);
      } finally {
         this.downFeet = null;
      }
   }

  /** downSearch 判定时假设的服务端位置（null = 真实的最近位置）。 */
   private Vec3 downFeet;
  /** 最近一次 downSearch 成功时，路径里被标记的步数。 */
   private int downFlagged;

   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData downSearch0(AABB player, int budget) {
      int goalY = Mth.floor(player.minY + 1.0E-4) - 1;
      int gx0 = Mth.floor(player.minX + 1.0E-4);
      int gx1 = Mth.floor(player.maxX - 1.0E-4);
      int gz0 = Mth.floor(player.minZ + 1.0E-4);
      int gz1 = Mth.floor(player.maxZ - 1.0E-4);
      double fx = (player.minX + player.maxX) / 2.0;
      double fz = (player.minZ + player.maxZ) / 2.0;
      int cx = Mth.floor(fx);
      int cz = Mth.floor(fz);
      final int radius = 4;
      int minY = goalY - 1;
      int maxY = goalY + 6;
  // 每个格子：到它的最优代价（标记步数 * FLAG_COST + 方块数）、上一块、方块数、标记步数
      java.util.HashMap<BlockPos, int[]> best = new java.util.HashMap<>();
      java.util.HashMap<BlockPos, BlockPos> parent = new java.util.HashMap<>();
      java.util.PriorityQueue<Object[]> queue = new java.util.PriorityQueue<>(Comparator.comparingInt(o -> (Integer)o[1]));

  // 第一步：贴着真实方块放的格子（一个格子取它最好的那个支撑面）
      for (int y = minY; y <= maxY; y++) {
         for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
               BlockPos cell = new BlockPos(x, y, z);
               if (!this.downFree(cell, player)) {
                  continue;
               }

               BlockPos bestSupport = null;
               int bestFlag = 2;
               for (Direction face : Direction.values()) {
                  BlockPos support = cell.offset(face);
                  if (!ScaffoldUtil.canBePlacedOn(support) || ScaffoldUtil.isContainer(support.getBlock())) {
                     continue;
                  }

                  int v = this.downVerdict(support, face.getOpposite());
                  if (v >= 0 && v < bestFlag) {
                     bestFlag = v;
                     bestSupport = support;
                     if (v == 0) {
                        break;
                     }
                  }
               }

               if (bestSupport != null && bestFlag <= budget) {
                  int cost = bestFlag * FLAG_COST + 1;
                  best.put(cell, new int[]{cost, 1, bestFlag});
                  parent.put(cell, bestSupport);
                  queue.add(new Object[]{cell, cost});
               }
            }
         }
      }

      BlockPos goal = null;
      int goalCost = Integer.MAX_VALUE;
      double goalDist = Double.MAX_VALUE;
      while (!queue.isEmpty()) {
         Object[] top = queue.poll();
         BlockPos cell = (BlockPos)top[0];
         int cost = (Integer)top[1];
         int[] state = best.get(cell);
         if (cost != state[0]) {
            continue; // 过期的队列项
         }

         if (cost > goalCost) {
            break;
         }

         if (cell.getY() == goalY && cell.getX() >= gx0 && cell.getX() <= gx1 && cell.getZ() >= gz0 && cell.getZ() <= gz1) {
            double ddx = cell.getX() + 0.5 - fx;
            double ddz = cell.getZ() + 0.5 - fz;
            double dist = ddx * ddx + ddz * ddz;
            if (cost < goalCost || dist < goalDist) {
               goal = cell;
               goalCost = cost;
               goalDist = dist;
            }

            continue;
         }

         if (state[1] >= DOWN_CHAIN_MAX) {
            continue;
         }

         for (Direction face : Direction.values()) {
            BlockPos next = cell.offset(face);
            if (next.getY() < minY
               || next.getY() > maxY
               || Math.abs(next.getX() - cx) > radius
               || Math.abs(next.getZ() - cz) > radius
               || !this.downFree(next, player)) {
               continue;
            }

            int v = this.downVerdict(cell, face);
            if (v < 0 || state[2] + v > budget) {
               continue;
            }

            int nextCost = cost + v * FLAG_COST + 1;
            int[] old = best.get(next);
            if (old != null && old[0] <= nextCost) {
               continue;
            }

            best.put(next, new int[]{nextCost, state[1] + 1, state[2] + v});
            parent.put(next, cell);
            queue.add(new Object[]{next, nextCost});
         }
      }

      if (goal == null) {
         return null;
      }

      BlockPos first = goal;
      while (best.get(first)[1] > 1) {
         first = parent.get(first);
      }

      int[] g = best.get(goal);
      this.downFlagged = g[2];
      this.downPlan = "path " + g[1] + " blocks, " + g[2] + " flagged, vl~" + GrimPlaceComponent.positionVL();

      BlockPos support = parent.get(first);
      for (Direction face : Direction.values()) {
         if (support.offset(face).equals(first)) {
            this.fallAim = this.downAim(support, face);
            return new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(support, face);
         }
      }

      return null;
   }

  /** 这个格子能放方块：可替换（空气/水/草…）、不与玩家碰撞箱重叠、没有别的实体挡着。 */
   private boolean downFree(BlockPos cell, AABB player) {
      if (!mc.level.getBlockState(cell).canBeReplaced()) {
         return false;
      }

      AABB box = new AABB(cell);
      return !player.intersects(box) && mc.level.isUnobstructed(null, net.minecraft.world.phys.shapes.Shapes.create(box));
   }

  /** 点 support 的 clicked 面（被点方块按整格）：-1 不能放 / 0 干净 / 1 只会被 PositionPlace 标记。 */
   private int downVerdict(BlockPos support, Direction clicked) {
      AABB box = new AABB(support);
      Vec3 aim = this.downAim(support, clicked);
      Vec3 f = this.downFeet;
      return f == null
         ? GrimPlaceComponent.placeVerdict(support, clicked, box, aim)
         : GrimPlaceComponent.placeVerdictAt(f.x, f.y, f.z, support, clicked, box, aim);
   }

  /** 被标记一步的代价：远大于路径长度，先保证标记最少。 */
   private static final int FLAG_COST = 1000;
  /** 最近一次 downSearch 选中路径的摘要（写进 trace）。 */
   private String downPlan = "";

  /** 被点面中心往方块里收 0.1（与 fallSearch 一样，射线不会擦边）。 */
  /**
  * Rescue rotation: any point of the clicked face that the ray from {@code eye} hits first, picked with the
  * smallest turn from the last sent rotation. Aiming at the face centre turned up to ~145 degrees per block
  * (bottom faces seen from below); ACA ScaffoldRotation sums every look delta of the last second (> 360 = 10 VL,
  * variance > 70 / more than 4 deltas > 20 degrees = 5 VL each, a > 35 degree yaw step within 125 ms = 15 VL)
  * and judges the normal placements right after the rescue with it. The placement packet still uses fallAim.
  */
   private float[] rescueAim(Vec3 eye) {
      float[] center = this.aimFrom(eye, this.fallAim);
      float[] sent = RotationUtil.serverRotation;
      if (this.data == null || sent == null || sent.length < 2) return center;
      BlockPos pos = this.data.blockPos;
      Direction face = this.data.facing;
      float[] best = null;
      double bestTurn = Double.MAX_VALUE;
      for (int i = 0; i <= 8; i++) {
         for (int j = 0; j <= 8; j++) {
            double u = 0.1 + i * 0.1;
            double v = 0.1 + j * 0.1;
            double x = face.getStepX() != 0 ? 0.5 + face.getStepX() * 0.5 : u;
            double y = face.getStepY() != 0 ? 0.5 + face.getStepY() * 0.5 : face.getStepX() != 0 ? u : v;
            double z = face.getStepZ() != 0 ? 0.5 + face.getStepZ() * 0.5 : v;
            float[] rot = this.aimFrom(eye, new Vec3(pos.getX() + x, pos.getY() + y, pos.getZ() + z));
            rot[0] = sent[0] + Mth.wrapDegrees(rot[0] - sent[0]);
            double turn = RotationUtil.getRotationDifference(rot, sent);
            if (turn < bestTurn && this.hitsFrom(eye, rot, pos, face)) {
               bestTurn = turn;
               best = rot;
            }
         }
      }
      return best != null ? best : center;
   }

   private Vec3 downAim(BlockPos support, Direction clicked) {
      return new Vec3(
         support.getX() + 0.5 + clicked.getStepX() * 0.4,
         support.getY() + 0.5 + clicked.getStepY() * 0.4,
         support.getZ() + 0.5 + clicked.getStepZ() * 0.4
      );
   }

   private int stuckBudget = STUCK_BUDGET;
  /** Surge bigVelocityTick：收到大击退后的剩余 tick 数（落地且 ≤30 时清零）。 */
   private int bigVelocityTicks;

  /**
  * 要不要定身自救。同 Edge/Surge：正在下落，按当前轨迹 2 tick 后脚已经低于要贴的方块，正常放来不及了；
  * Knockback Rescue 开着时被打飞后只要在下落就自救（Surge 被打飞时每 tick 都走 stuck）。
  * 之前不看碰撞：FallingPlayer 不算方块，落地那一 tick 也会判成"来不及"，白白冻结一下（日志里 g=1 的 stuck rescue start）。
  */
   private boolean needsStuck() {
      if (mc.player.onGround() || this.stuckBudget <= 0) {
         return false;
      }

      boolean knockback = this.knockbackRescue.get() && this.bigVelocityTicks > 0 && mc.player.getDeltaMovement().y < 0.0;
      if (!knockback && (this.data == null || mc.player.getDeltaMovement().y >= -0.1)) {
         return false;
      }

      if (this.landsWithin(2)) {
         return false;
      }

      if (knockback) {
         return true;
      }

      FallingPlayer falling = new FallingPlayer(mc.player);
      falling.calculate(2);
  // Simulate 下 posY 已被推前一个 motion，FallingPlayer 从那里开始算，比真实多算一 tick，与原版一致保留
      return this.data.blockPos.getY() > falling.getY();
   }

  /** 照原版重力/阻力推 ticks 个 tick，碰撞箱在路上会不会碰到方块（= 自己就会落地/被接住）。 */
   private boolean landsWithin(int ticks) {
      AABB bb = mc.player.getBoundingBox();
      double mx = mc.player.getDeltaMovement().x;
      double my = mc.player.getDeltaMovement().y;
      double mz = mc.player.getDeltaMovement().z;
      double dx = 0.0;
      double dy = 0.0;
      double dz = 0.0;

      for (int i = 0; i < ticks; i++) {
         dx += mx;
         dy += my;
         dz += mz;
         mx *= 0.91;
         mz *= 0.91;
         my = (my - 0.08) * 0.98F;
      }

  // 先水平平移到终点那一列，再沿竖直方向扫；只算脚底以下的方块，侧面撞到桥边/墙不算落地
      AABB sweep = bb.move(dx, 0.0, dz).expandTowards(0.0, dy, 0.0);
      for (AABB box : wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, sweep)) {
         if (box.maxY <= bb.minY + 1.0E-3) {
            return true;
         }
      }

      return false;
   }

  /** fallSearch 选中的那一面的瞄准点（被点面中心往里 0.1）。 */
   private Vec3 fallAim;
  /** 定身自救进行中：之后每个 tick 在 TickEvent 里决定冻结/放下一块/结束。 */
   private boolean rescuing;
  /** 上一个飞行包只转头对准了 data、还没放（Grim pre-flying 要求时才这样）。 */
   private boolean rescuePending;
   private int rescueBlocks;

  /** 从 eye 看向 aim；Unfair 下与 getRotations 一样做背向翻转（射线等价）。 */
   private float[] aimFrom(Vec3 eye, Vec3 aim) {
      double dx = aim.x - eye.x;
      double dy = aim.y - eye.y;
      double dz = aim.z - eye.z;
      float yaw = (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
      if (this.rotations.is("Unfair Smart Center") && Math.abs(Mth.wrapDegrees(yaw - mc.player.getYRot())) > 135.0F) {
         return new float[]{yaw + 180.0F, 180.0F - pitch};
      }

      return new float[]{yaw, pitch};
   }

  /**
  * Stuck Rescue（定身自救），每个 tick 恰好一个飞行包。
  * Grim RotationPlace（1.8 客户端）用 C08 <b>之后</b>那个飞行包的转头做射线（post-flying）；只有之前标记过（buffer&gt;0）
  * 才额外要求 C08 <b>之前</b>的转头也看着它（pre-flying）。所以默认"先放、再发对准它的飞行包"就够了，不用提前一 tick 转头：
  * <ul>
  * <li>触发 tick（正常 tick，UpdateEvent 里）：马上放第一块，本 tick 的 C06 对准它。方块此刻已在客户端世界里，
  *  本 tick 的移动就会被它接住。之前触发 tick 只转头、下一 tick 才放：中间人又掉了一 tick，
  *  选好的格子常常已经和碰撞箱重叠，放置失败，整条链一块都没放（日志里 stuck rescue start 之后几乎没有 rescue#）。</li>
  * <li>之后每个 tick（{@link #onRescueTick}，runTick 开头）：已经有方块接住就直接结束、不冻结；否则 C08 放下一块 →
  *  C05 对准它（顶替这一 tick 被跳过的 C03）→ 冻结这一 tick 的玩家更新。</li>
  * <li>buffer&gt;0 且上一个飞行包没对准时（preFlyingOk=false）退回旧做法：这一 tick 只转头，下一 tick 再放。</li>
  * </ul>
  * 一次最多 STUCK_CHAIN_MAX 块、一次下落最多 STUCK_BUDGET 块。
  */
   private boolean startRescue() {
      wtf.moonlight.module.impl.movement.Scaffold.PlaceData first = this.rescueTarget();
      if (first == null) {
         return false;
      }

      this.data = first;
      this.rescuing = true;
      this.rescueBlocks = 0;
      this.rescuePending = false;
      if (GrimPlaceComponent.preFlyingOk(first.blockPos) && this.placeDirect()) {
         this.rescueBlocks = 1;
         this.stuckBudget--;
         this.rotation = this.rescueAim(this.claimedEye());
         this.rescueNote = this.rescueNote + " #1 now " + first.blockPos + "/" + first.facing;
      } else {
  // 下一 tick 才放：那时服务端位置 = 本 tick C06 的位置，从那里瞄
         boolean simulate = false;
         Vec3 eye = new Vec3(
            mc.player.getX() + (simulate ? 0.0 : mc.player.getDeltaMovement().x),
            mc.player.getY() + (simulate ? 0.0 : mc.player.getDeltaMovement().y) + mc.player.getEyeHeight(),
            mc.player.getZ() + (simulate ? 0.0 : mc.player.getDeltaMovement().z)
         );
         this.rotation = this.rescueAim(eye);
         this.rescuePending = true;
         this.rescueNote = this.rescueNote + " #1 aim " + first.blockPos + "/" + first.facing;
      }

      return true;
   }

   @EventTarget
   public void onRescueTick(TickEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      if (!this.rescuing && this.legalLimitDue()) {
  // 定在合法放置的极限：这一 tick 再动一下，路径就只剩会被 PositionPlace 标记的了
         this.rescueDown = true;
         this.rescuing = true;
         this.rescuePending = false;
         this.rescueBlocks = 0;
         this.downArmTicks = 0;
         this.rescueNote = this.rescueNote + " down legal-limit (" + this.downPlan + ")";
         wtf.moonlight.Client.LOGGER.info("[ScaffoldDown] legal-limit freeze {} at {}", this.downPlan, mc.player.getBoundingBox().minY);
      }

      if (!this.rescuing) {
         return;
      }

      if (mc.player == null || mc.level == null || !this.isEnabled()) {
         this.finishRescue("abort");
         return;
      }

  // 丢掉排队的右键（Simulate 的 place 留下的），否则原版会在这一 tick 用旧准星多点一下
      while (mc.options.keyUse.consumeClick()) {
      }

      if (mc.player.onGround() || this.landingSupported()) {
         this.finishRescue("landed");
         return;
      }

      if (this.rescueBlocks >= (this.rescueDown ? DOWN_CHAIN_MAX : STUCK_CHAIN_MAX) || this.stuckBudget <= 0) {
         this.finishRescue("cap");
         return;
      }

      if (this.rescueDown) {
  // setback 还没处理完时 Grim 一律取消放置（吞方块），等它拉回去再说
         if (GrimPlaceComponent.setbackPending()) {
            this.finishRescue("setback");
            return;
         }

  // 冻结时不走 onUpdate 的换槽，手上的方块用完了就别再点
         ItemStack held = mc.player.getMainHandItem();
         if (held == null || held.getCount() <= 0 || !InventoryUtil.isBlock(held)) {
            this.finishRescue("no blocks");
            return;
         }
      }

      this.canPlace = true;
      boolean placedOk = false;
      if (this.rescuePending && this.data != null) {
         this.rescuePending = false;
         placedOk = this.placeDirect();
         this.rescueNote = this.rescueNote + " #" + (this.rescueBlocks + 1) + (placedOk ? " ok" : " FAIL") + " " + this.data.blockPos + "/" + this.data.facing;
      }

      if (!placedOk) {
         this.rescuePending = false;
         wtf.moonlight.module.impl.movement.Scaffold.PlaceData next = this.rescueTarget();
         if (next == null) {
            this.finishRescue("no target");
            return;
         }

         this.data = next;
         if (GrimPlaceComponent.preFlyingOk(next.blockPos)) {
            placedOk = this.placeDirect();
            this.rescueNote = this.rescueNote + " #" + (this.rescueBlocks + 1) + (placedOk ? " ok" : " FAIL") + " " + next.blockPos + "/" + next.facing;
            if (!placedOk) {
               this.finishRescue("place rejected");
               return;
            }
         } else {
            this.rescuePending = true;
            this.rescueNote = this.rescueNote + " #" + (this.rescueBlocks + 1) + " aim " + next.blockPos + "/" + next.facing;
         }
      }

      if (placedOk) {
         this.rescueBlocks++;
         this.stuckBudget--;
      }

  // 冻结中：客户端位置 = 服务端位置（最近一个 C06），从这里瞄就是 Grim 回放用的眼睛。
  // 刚放的 → post-flying 命中；只转头的 → 下一 tick 放时 pre-flying 命中
      this.rotation = this.rescueAim(this.claimedEye());
      float yaw = this.rotation[0];
      float pitch = this.rotation[1];
      float[] sent = RotationUtil.serverRotation;
      if (sent != null && sent.length >= 2) {
  // yaw 就近接在上一个发出的转头后面：差整圈的 yaw 等价，但 |Δyaw| 接近 360 会被 Grim AimModulo360 标记
         yaw = sent[0] + Mth.wrapDegrees(yaw - sent[0]);
      }
      float[] last = GrimPlaceComponent.lastSentRotation();
      if (last != null && last[0] == yaw && last[1] == pitch) {
         pitch += 0.0153F; // Grim AimDuplicateLook：连续两个飞行包转头完全相同会标记
      }

      this.sendPacketNoEvent(new ServerboundMovePlayerPacket.Rot(yaw, pitch, mc.player.onGround(), mc.player.horizontalCollision));
  // 只冻结这一 tick 的玩家更新；下一 tick 在这里重新决定
      playerStuckTicks = 1;
   }

   private void finishRescue(String reason) {
  // 不冻结：这一 tick 玩家正常更新，发它自己的 C06。上一块放置后面已经跟过对准它的飞行包了
      playerStuckTicks = 0;
      this.rescuing = false;
      this.rescuePending = false;
      this.rescueNote = this.rescueNote + " end(" + reason + ", " + this.rescueBlocks + (this.rescueDown ? ", down" : "") + ")";
      this.rescueDown = false;
   }

  /** 当前这条自救链用哪种搜索：向下自救按路径找，Stuck 维持原来的 fallSearch。 */
   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData rescueTarget() {
      return this.rescueDown ? this.downSearch() : this.fallSearch();
   }

  /** 这条自救链是向下自救（{@link #downRescue}）触发的。 */
   private boolean rescueDown;

  /**
  * 合法极限定身：runTick 开头（玩家这一 tick 还没动）判断。现在从服务端位置还有一条 0 标记的路径能接到脚下，
  * 但按当前速度再动一 tick 之后就没有了（只能靠被 PositionPlace 标记的放置）→ 现在就定住，先用合法放置接住。
  * 现在就已经没有 0 标记路径的话这里不管，交给后面的 needsDownRescue（会叠 VL 的放置）。
  */
   private boolean legalLimitDue() {
      if (!this.downRescue.get()
         || this.speedTelly()
         || !this.isEnabled()
         || mc.player == null
         || mc.level == null
         || mc.player.onGround()
         || mc.player.getDeltaMovement().y >= 0.0
         || this.stuckBudget <= 0
         || mc.player.getAbilities().flying
         || mc.player.isPassenger()
         || mc.player.isInWater()
         || mc.player.isInLava()
         || mc.player.onClimbable()
         || GrimPlaceComponent.setbackPending()
         || ScaffoldUtil.getBlockSlot() == -1) {
         return false;
      }

      ItemStack held = mc.player.getMainHandItem();
      if (held == null || held.getCount() <= 0 || !InventoryUtil.isBlock(held)) {
         return false;
      }

      AABB bb = mc.player.getBoundingBox();
  // 下一 tick 自己就落地/被接住，或者落差很小，不救
      if (this.landsWithin(1)) {
         return false;
      }

      double depth = this.downMinFall.getValue().doubleValue();
      AABB below = new AABB(bb.minX, bb.minY - depth, bb.minZ, bb.maxX, bb.minY, bb.maxZ);
      if (!wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, below).isEmpty() || mc.level.containsAnyLiquid(below)) {
         return false;
      }

  // 现在定住：服务端位置 = 最近一个 C06，有 0 标记路径吗
      if (this.downSearch(bb, null, 0) == null) {
         return false;
      }

      String plan = this.downPlan;
  // 再动一 tick：位置 = 碰撞后的碰撞箱，这一 tick 的 C06 会把服务端位置带到那里
      AABB next = this.nextTickBox();
      Vec3 nextFeet = new Vec3((next.minX + next.maxX) / 2.0, next.minY, (next.minZ + next.maxZ) / 2.0);
      if (this.downSearch(next, nextFeet, 0) != null) {
         return false;
      }

      this.downPlan = plan;
      return true;
   }

  /** 照原版 moveEntity 的 Y→X→Z 碰撞裁剪，推这一 tick 的移动后的碰撞箱。 */
   private AABB nextTickBox() {
      AABB bb = mc.player.getBoundingBox();
      double dx = mc.player.getDeltaMovement().x;
      double dy = mc.player.getDeltaMovement().y;
      double dz = mc.player.getDeltaMovement().z;
      java.util.List<net.minecraft.world.phys.shapes.VoxelShape> boxes = new java.util.ArrayList<>();
      for (AABB box : wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, bb.expandTowards(dx, dy, dz))) {
         boxes.add(net.minecraft.world.phys.shapes.Shapes.create(box));
      }

      dy = net.minecraft.world.phys.shapes.Shapes.collide(Direction.Axis.Y, bb, boxes, dy);
      bb = bb.move(0.0, dy, 0.0);
      dx = net.minecraft.world.phys.shapes.Shapes.collide(Direction.Axis.X, bb, boxes, dx);
      bb = bb.move(dx, 0.0, 0.0);
      dz = net.minecraft.world.phys.shapes.Shapes.collide(Direction.Axis.Z, bb, boxes, dz);
      return bb.move(0.0, 0.0, dz);
   }

  /** 连续多少 tick 满足向下自救条件（有可贴面时要连续 2 tick 正常放置都没接住才救）。 */
   private int downArmTicks;

   private boolean tryDownRescue(boolean noData) {
      if (!this.downRescue.get() || this.rescuing) {
         return false;
      }

      if (!this.needsDownRescue()) {
         this.downArmTicks = 0;
         return false;
      }

      this.downArmTicks++;
      if (!noData && this.downArmTicks < 2) {
         return false;
      }

      return this.startDownRescue();
   }

  /**
  * 只确认有路径、进入自救状态，这一 tick 不放：第一块在下一 tick 开头的 onRescueTick 里放，紧跟对准它的 C05。
  * 之前触发 tick 就放，OnTick 转头模式下这一 tick 的 C06 是视角（onRotationUpdate 不转），post-flying 打不中。
  */
   private boolean startDownRescue() {
      if (this.downSearch() == null) {
         return false;
      }

      this.rescueDown = true;
      this.rescuing = true;
      this.rescuePending = false;
      this.rescueBlocks = 0;
      this.downArmTicks = 0;
      this.rescueNote = this.rescueNote + " down start (" + this.downPlan + ")";
      wtf.moonlight.Client.LOGGER.info("[ScaffoldDown] start {} at {}", this.downPlan, mc.player.getBoundingBox().minY);
      return true;
   }

  /**
  * 要不要向下自救：在往下掉、已经低于起跳那一层、手上有方块、setback 不在处理中，
  * 且脚下 Down Min Fall 格内没有地面/水（短落差自己落地就行，不值得悬空定身）。
  */
   private boolean needsDownRescue() {
      if (mc.player.onGround()
         || mc.player.getDeltaMovement().y >= -0.1
         || this.stuckBudget <= 0
         || mc.player.getAbilities().flying
         || mc.player.isPassenger()
         || mc.player.isInWater()
         || mc.player.isInLava()
         || mc.player.onClimbable()
         || GrimPlaceComponent.setbackPending()) {
         return false;
      }

      AABB bb = mc.player.getBoundingBox();
      if (bb.minY >= this.onGroundY - 0.2) {
         return false;
      }

      ItemStack held = mc.player.getMainHandItem();
      if (held == null || held.getCount() <= 0 || !InventoryUtil.isBlock(held)) {
         return false;
      }

      if (this.landsWithin(2)) {
         return false;
      }

      double depth = this.downMinFall.getValue().doubleValue();
      AABB below = new AABB(bb.minX, bb.minY - depth, bb.minZ, bb.maxX, bb.minY, bb.maxZ);
      if (!wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, below).isEmpty() || mc.level.containsAnyLiquid(below)) {
         return false;
      }

      return true;
   }

  /** 解冻后会不会落在方块上：碰撞箱底面往下一格（脚所在格的下一层）有任何碰撞箱。只看中心那一格会漏掉站在边角的情况。 */
   private boolean landingSupported() {
      AABB bb = mc.player.getBoundingBox();
      double below = Mth.floor(bb.minY) - 1.0;
      return !wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, new AABB(bb.minX, below, bb.minZ, bb.maxX, bb.minY, bb.maxZ)).isEmpty();
   }

  /** 立即发 C08 放 data（与 old.jar Packet 放置相同：onPlayerRightClick + 挥手），成功返回 true。 */
   private boolean placeDirect() {
      if (!this.canPlace || this.data == null) {
         return false;
      }

      if (!mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), this.data.blockPos, this.data.facing, this.faceCenter(this.data))) {
         return false;
      }

      if (this.noSwing.get()) {
         mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      } else {
         mc.player.swing(InteractionHand.MAIN_HAND);
      }

      this.placeCount++;
      this.placedThisTick = true;
      this.lastPlacePosition = this.previousBlock = this.data.blockPos.relative(this.data.facing);
      return true;
   }

  // ---- 其他模块用到的接口

   public boolean isTelly() {
      return this.edgeTelly();
   }

  /**  isBlockBelow：碰撞箱四周外扩 0.5、下移 1.05 后有方块碰撞。 */
   private boolean vulcanBlockBelow() {
      return mc.level.getBlockCollisions(mc.player, mc.player.getBoundingBox().inflate(0.5, 0.0, 0.5).move(0.0, -1.05, 0.0)).iterator().hasNext();
   }

  /** Prime PlayerUtil.blockNear：玩家脚下坐标周围 ±range 立方内有非空气方块。 */
   private boolean riseBlockNear(int range) {
      BlockPos base = mc.player.blockPosition();
      for (int x = -range; x <= range; x++) {
         for (int y = -range; y <= range; y++) {
            for (int z = -range; z <= range; z++) {
               if (!mc.level.getBlockState(base.offset(x, y, z)).isAir()) {
                  return true;
               }
            }
         }
      }

      return false;
   }

  /** Sprint 模块据此不按疾跑键（Prime VulcanSprint 每 tick setSprinting(false)）。 */
  /**
  * Prime MoveUtil.strafe 的方向 = 玩家视角 + 按键。NextGen 的 MovementUtil.strafe 用视角 yaw 配 input 里的移动向量，
  * 而 Scaffold 静默转头时那个向量已经按服务端转头换算过（移动修正），两者一叠就转了 90°/180°，会往侧面走。
  * 这里只用视角 yaw + 实际按下的方向键。
  */
   private void vulcanStrafe(double speed) {
      float f = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
      float st = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
      if (f == 0.0F && st == 0.0F) {
         return;
      }

      double yaw = Math.toRadians(MovementUtil.getRawDirectionRotation(mc.player.getYRot(), st, f));
      Vec3 m = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(-Math.sin(yaw) * speed, m.y, Math.cos(yaw) * speed);
   }

   public boolean blocksSprint() {
      return this.isEnabled() && this.sprintMode.is("Vulcan");
   }

   @EventTarget
   public void onVulcanSprintMotion(wtf.moonlight.events.player.MotionEvent event) {
      if (this.swift()) return;
      if (!event.isPre() || !this.sprintMode.is("Vulcan") || mc.player == null) {
         return;
      }

      mc.player.setSprinting(false);
      double speed = this.vulcanSprintSpeed.getValue();
      if (!mc.options.keyJump.isDown() && speed > 0.9 && mc.player.ed().onGroundTicks >= 2 && this.vulcanBlockTicks <= 10) {
         this.vulcanStrafe(MovementUtil.getAllowedHorizontalDistance() * speed);
  // Prime: jump() 后立刻 motionY = 0.0125（不疾跑时 jump 只改 motionY），只留一个极低的跳
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, 0.012500047683714, m.z);
      }

      if (mc.player.onGround()) {
         this.vulcanStrafe(MovementUtil.getSpeed());
      }

      this.vulcanSneakTime++;
      this.vulcanBlockTicks++;
      if (this.vulcanSneakTime == 1) {
         wtf.moonlight.util.ProtocolUtil.sendLegacySneak(true);
      } else if (this.vulcanSneakTime == 10) {
         this.vulcanSneakTime = 0;
      }
   }

   @EventTarget
   public void onVulcanSprintPacket(PacketEvent event) {
      if (this.swift()) return;
      if (this.sprintMode.is("Vulcan") && event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundUseItemOnPacket) {
         this.vulcanBlockTicks = 0;
      }
   }

   @EventTarget
   public void onRiseVulcanTower(wtf.moonlight.events.player.MotionEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      if (!event.isPre() || !this.towerMode.is("Vulcan (Prime)") || mc.player == null || !mc.options.keyJump.isDown()
         || mc.player.ed().offGroundTicks <= 3 || !this.riseBlockNear(2)) {
         return;
      }

      net.minecraft.world.item.ItemStack held = mc.player.getMainHandItem();
      if (held.isEmpty() || held.getCount() > 2) {
  // Prime: C08PacketPlayerBlockPlacement(null) = 对空气右键
         wtf.moonlight.util.packet.PacketUtils.sendPacketNoEvent(new net.minecraft.network.protocol.game.ServerboundUseItemPacket(
            InteractionHand.MAIN_HAND, 0, mc.player.getYRot(), mc.player.getXRot()));
      }

      Vec3 m = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(m.x, 0.42F, m.z);
   }

   @EventTarget
   public void onVulcanTowerTick(TickEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      if (!this.towerMode.is("Vulcan") || mc.player == null || mc.level == null || !mc.options.keyJump.isDown()
         || wtf.moonlight.util.player.ScaffoldUtil.getBlockCount() <= 0 || !this.vulcanBlockBelow()) {
         return;
      }

      Vec3 m = mc.player.getDeltaMovement();
      if (mc.player.tickCount % 2 == 0) {
         mc.player.setDeltaMovement(m.x, 0.7, m.z);
      } else {
         mc.player.setDeltaMovement(m.x, MovementUtil.isMoving() ? 0.42F : 0.6, m.z);
         mc.player.awardStat(net.minecraft.stats.Stats.JUMP);
      }
   }

   @EventTarget
   public void onVulcanTowerMotion(wtf.moonlight.events.player.MotionEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      if (event.isPre() && this.towerMode.is("Vulcan") && mc.options.keyJump.isDown() && !MovementUtil.isMoving() && mc.player.tickCount % 2 == 0) {
         event.setX(event.getX() + 0.1);
         event.setZ(event.getZ() + 0.1);
      }
   }

  /** Tower Mode = 2 Tick / 3 Tick / 4 Tick / Hypixel（Retro）。 */
   @EventTarget
   public void onPortedTower(wtf.moonlight.events.player.MotionEvent event) {
      if (this.swift()) return;
      if (this.cover()) return;
      if (!event.isPre() || mc.player == null || mc.level == null) {
         return;
      }

      if (this.rescuing || this.cancelMove || this.holdingInput || Clutch.isWorking()) {
  // 定身 / Edge 冻结 / Clutch 接管时塔不能再改位置和速度（2/3 Tick 会直接 setPos）
         this.tower.reset();
         return;
      }

      this.tower.onMotion(event, this.towerMode.getValue(), this.towerSpeed.getValue(), this.blockSlot != null && this.hasBlocks(this.blockSlot));
   }

  /** 塔正在改上升/水平速度（Speed 据此暂停）。 */
   public boolean ownsMotion() {
      return this.tower.isActive();
   }

   public boolean towering() {
      return mc.options.keyJump.isDown() && !MovementUtil.isMoving();
   }

   public boolean towerMoving() {
      return mc.options.keyJump.isDown() && MovementUtil.isMoving();
   }

   public boolean isSwingAddonEnabled() {
      return !this.noSwing.get();
   }

   public boolean isPlacementPending() {
      return this.isEnabled() && mc.player != null && (this.placedThisTick || this.canPlace && this.data != null);
   }

   public boolean isBridging() {
      return this.isEnabled() && mc.player != null && (this.placeCount > 0 || this.data != null);
   }
  /**
  * 落地预测（InvManager 用：只在地面上换方块）。照原版重力/阻力逐 tick 推，碰撞箱扫到脚下的方块就算落地。
  * @return 0 = 现在就在地面；n = 再过 n tick 落地；-1 = maxTicks 内不会落地（或 Scaffold 没开）
  */
   public int predictGroundTicks(int maxTicks) {
      if (!this.isEnabled() || mc.player == null || mc.level == null) {
         return -1;
      }

      if (mc.player.onGround()) {
         return 0;
      }

      AABB bb = mc.player.getBoundingBox();
      double mx = mc.player.getDeltaMovement().x;
      double my = mc.player.getDeltaMovement().y;
      double mz = mc.player.getDeltaMovement().z;
      double dx = 0.0;
      double dy = 0.0;
      double dz = 0.0;
      for (int i = 1; i <= maxTicks; i++) {
         dx += mx;
         dz += mz;
         if (my < 0.0) {
            double feet = bb.minY + dy;
            AABB sweep = bb.move(dx, dy, dz).expandTowards(0.0, my, 0.0);
            for (AABB box : wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, sweep)) {
               if (box.maxY <= feet + 1.0E-3) {
                  return i;
               }
            }
         }

         dy += my;
         mx *= 0.91;
         mz *= 0.91;
         my = (my - 0.08) * 0.98F;
      }

      return -1;
   }
   private void trace() {
      if (!Debug.on(Debug.Channel.SCAFFOLD) || mc.player == null) {
         this.rescueNote = "";
         return;
      }

      float[] server = RotationUtil.serverRotation;
      wtf.moonlight.Client.LOGGER.info("[ScaffoldTrace] {}", String.format(
         "t=%d g=%s off=%d on=%d y=%.3f my=%.3f data=%s can=%s hold=%s rot=%s srv=%s place=[%s]%s slot=%s spr=%s xz=%.3f,%.3f yaw=%.1f c=%d L=%d frz=%s in=%s",
         mc.player.tickCount,
         mc.player.onGround() ? "1" : "0",
         mc.player.ed().offGroundTicks,
         mc.player.ed().onGroundTicks,
         mc.player.getY(),
         mc.player.getDeltaMovement().y,
         this.data == null ? "-" : this.data.blockPos.toShortString() + "/" + this.data.facing,
         this.canPlace ? "1" : "0",
         this.holdingInput ? "1" : "0",
         this.rot == null ? "-" : String.format("%.2f/%.2f", this.rot[0], this.rot[1]),
         server == null || server.length < 2 ? "-" : String.format("%.2f/%.2f", server[0], server[1]),
         this.placeNote,
         this.rescueNote.isEmpty() ? "" : " rescue=[" + this.rescueNote.trim() + "]" + (this.rescuing ? " FROZEN" : ""),
         this.blockSlot == null ? "-" : this.blockSlot.hand == InteractionHand.OFF_HAND ? "off" : String.valueOf(this.blockSlot.slot),
         mc.player.isSprinting() ? "1" : "0",
         mc.player.getX(),
         mc.player.getZ(),
         mc.player.getYRot(),
         this.acaCoasts,
         this.acaDiagLatch,
         this.cancelMove ? (this.rotateCount > 0 ? "work" + this.rotateCount : "1") : "0",
         wtf.moonlight.util.player.MovementUtil.traceInput
      ));
      this.rescueNote = "";
   }

   private record SlotData(int slot, InteractionHand hand) {
   }

   public static class PlaceData {
      public BlockPos blockPos;
      public Direction facing;

      public PlaceData(BlockPos blockPos, Direction facing) {
         this.blockPos = blockPos;
         this.facing = facing;
      }
   }
}
