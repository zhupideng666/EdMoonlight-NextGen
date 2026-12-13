package wtf.moonlight.module.impl.player;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import wtf.moonlight.util.packet.PacketUtils;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import net.minecraft.core.registries.BuiltInRegistries;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.component.SelectorDetectionComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.misc.RespawnEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.packet.ContainerPacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.movement.InvMove;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.MouseGrab;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Projection;
import wtf.moonlight.util.render.engine.RenderContext;

@ModuleInfo(
   name = "ChestStealer",
   category = Categor.Player,
   key = 38
)
public final class ChestStealer extends Module {
  // ===== 设置分组（ClickGUI 的可折叠卡片，声明顺序 = 卡片顺序 = 卡片内顺序）=====
  // 分组只影响显示；每项设置自身的可见性只由真实功能依赖决定。
   private final LabelValue groupGeneral = this.group("General");
  /** Normal = 箱子界面照常显示；Silent = 不画界面、鼠标锁住，世界照常可见。 */
   public final ListValue mode = new ListValue("Mode", new String[]{"Normal", "Silent"}, "Normal", this);
  /**
  * Shift = 一次 shift 点击直接进背包（原版，不经过光标）；1.17 目标连服务端 Via 的旧服时 shift 每次都被拒绝，
  * 要等一次整窗重发（约一个 ping）才能点下一个，Delay=0 也快不起来。
  * Pickup = 左键拿起 + 左键放下（不被服务端 Via 拒绝、可以同 tick 连点；放下偶尔被弹回光标，会自动放回）。
  * Auto = shift 不用等（服务器接受 shift，或本次间隔本来就比 ping 长）时用 Shift，否则用 Pickup。
  */
   public final ListValue clickMode = new ListValue("Click Mode", new String[]{"Auto", "Shift", "Pickup"}, "Auto", this);
   public final BoolValue titleCheck = new BoolValue("Title Check", true, this);
   public final BoolValue freeLook = new BoolValue("Free Look", true, this);
  /** 吃/喝/拉弓时暂停拿取：这些状态下 Grim MultiActions 会直接吞掉背包点击（不执行也不回 S32），点了只会白等一次确认+重发。 */
   private final BoolValue noUsing = new BoolValue("No Using", true, this);

  // 内联卡片：只有 Blacklist / Whitelist 两个芯片，点开长出小窗编辑（规则存在隐藏设置里随模块配置保存）
   private final LabelValue groupLoadout = this.group("Loadout");
   public final wtf.moonlight.module.values.impl.LoadoutValue loadout =
      new wtf.moonlight.module.values.impl.LoadoutValue("Loadout", this, wtf.moonlight.module.values.impl.LoadoutValue.Kind.CHEST_STEALER);
  /** 只拿"要拿的"清单里的物品；关着时清单是在 InvManager 判有用之外额外拿的。 */
   public final BoolValue onlyListed = new BoolValue("Only Listed", false, this, () -> false);
   public final wtf.moonlight.module.impl.player.loadout.FilterList takeRules = new wtf.moonlight.module.impl.player.loadout.FilterList("Take Rules", this);
  /** 黑名单：永远留在箱子里，优先于"要拿的"。Loadout 卡片里两条名单对同一条规则互斥（加一边就从另一边拿走）。 */
   public final wtf.moonlight.module.impl.player.loadout.FilterList skipRules = new wtf.moonlight.module.impl.player.loadout.FilterList("Skip Rules", this);

   private final LabelValue groupTiming = this.group("Timing");
   private final SliderValue delay = new SliderValue("Delay", 80.0F, 0.0F, 300.0F, 5.0F, this);
   private final SliderValue startDelay = new SliderValue("Start Delay", 50.0F, 0.0F, 1000.0F, 50.0F, this);
   private final SliderValue closeDelay = new SliderValue("Close Delay", 50.0F, 0.0F, 1000.0F, 50.0F, this);

   private final LabelValue groupDistance = this.group("Distance");
  /** 拿取间隔随两次点击的槽位距离变化（像鼠标移过去）：每格加 [Min, Max] 里随机的毫秒数，负数 = 越近越快。 */
   private final BoolValue distanceDelay = new BoolValue("Distance Delay", false, this);
   private final SliderValue distanceMin = new SliderValue("Min Per Slot", -5.0F, -50.0F, 50.0F, 1.0F, this, this.distanceDelay::get);
   private final SliderValue distanceMax = new SliderValue("Max Per Slot", 15.0F, -50.0F, 50.0F, 1.0F, this, this.distanceDelay::get);
   private final BoolValue nearestFirst = new BoolValue("Nearest First", false, this, this.distanceDelay::get);

   private final LabelValue groupDoubleClick = this.group("Double Click");
  /** 原版 shift + 双击：第二下松开时把箱子里同种物品全部 shift 移进背包（同一帧一串点击）。 */
   private final BoolValue shiftDoubleClick = new BoolValue("Shift Double Click", false, this);
   private final SliderValue doubleClickMin = new SliderValue("Double Click Min", 60.0F, 50.0F, 240.0F, 10.0F, this, this.shiftDoubleClick::get);
   private final SliderValue doubleClickMax = new SliderValue("Double Click Max", 160.0F, 50.0F, 240.0F, 10.0F, this, this.shiftDoubleClick::get);

   private final LabelValue groupHumanize = this.group("Humanize");
  /** 像真人：间隔按正态抖动、偶尔停顿、开箱/关箱反应时间随机、偶尔不按最优顺序拿。 */
   private final BoolValue humanize = new BoolValue("Humanize", false, this);
   private final SliderValue delayJitter = new SliderValue("Delay Jitter", 40.0F, 0.0F, 150.0F, 5.0F, this, this.humanize::get);
   private final SliderValue pauseChance = new SliderValue("Pause Chance", 8.0F, 0.0F, 30.0F, 1.0F, this, this.humanize::get);
   private final RangeValue pauseTime = new RangeValue("Pause Time", 150.0F, 350.0F, 50.0F, 1000.0F, 10.0F, this, this.humanize::get);
   private final SliderValue orderNoise = new SliderValue("Order Noise", 15.0F, 0.0F, 50.0F, 1.0F, this, this.humanize::get);

  /** 旧的 Silent 开关，现在由 Mode 决定（get/set 保留给其他模块和测试用）。 */
   public final SilentMode silent = new SilentMode();

   private final LabelValue groupSilentView = this.group("Silent View");
   public final BoolValue stealingIndicator = new BoolValue("Stealing Indicator", false, this, this.silent::get);
   public final BoolValue silentChestView = new BoolValue("Silent Chest View", false, this, this.silent::get);
   public final ColorValue backGroundColor = new ColorValue(
      "BackGround Color", new Color(0, 0, 0, 120), this, () -> this.silentChestView.get() && this.silentChestView.canDisplay()
   );
  /** Silent Chest View 的弹出动画 / 点击效果；JS 脚本可以加模式（chest.view / chest.click）。 */
   public final ListValue viewAnimation = new ListValue(
      "View Animation", new String[]{"Pop"}, "Pop", this, () -> this.silentChestView.get() && this.silentChestView.canDisplay()
   );
   public final ListValue clickEffect = new ListValue(
      "Click Effect", new String[]{"Ripple", "None"}, "Ripple", this, () -> this.silentChestView.get() && this.silentChestView.canDisplay()
   );

   private final LabelValue groupContainer = this.group("Container");
   private final BoolValue ignoreTrash = new BoolValue("Ignore Trash", true, this);
   private final BoolValue dropOnChest = new BoolValue("Drop On Chest", false, this);
  /** 背包已满、仍有想要的物品放不下时，丢掉背包里一组垃圾（InventoryUtil.isValid 判定无用、非改名物品）腾位置。 */
   private final BoolValue makeRoom = new BoolValue("Make Room", true, this);
  /** 等待服务器 S32 确认：未确认的点击不关箱子，被拒绝时等服务器重发内容再继续，避免回滚漏拿。 */
   private final BoolValue waitConfirm = new BoolValue("Wait Confirm", true, this);
  /** 按 InvManager 的槽位设置，把物品直接放进对应的空快捷栏槽（数字键交换），关箱后不用再整理。 */
   private final BoolValue hotbarSort = new BoolValue("Hotbar Sort", true, this);
   private final BoolValue reverse = new BoolValue("Reverse", false, this);
   private final BoolValue stealEnderChest = new BoolValue("Ender Chest", false, this);
   private final BoolValue stealHopper = new BoolValue("Hopper", false, this);
   private final BoolValue stealDispenser = new BoolValue("Dispenser", false, this);

   private final LabelValue groupChestAura = this.group("Chest Aura");
   private final BoolValue chestAura = new BoolValue("Chest Aura", true, this);
   private final BoolValue detectOtherOpened = new BoolValue("Detect Other Opened", false, this, this.chestAura::get);
   private final ListValue chestAuraMode = new ListValue("Chest Aura Mode", new String[]{"Open", "Destroy"}, "Open", this, this.chestAura::get);
   private final BoolValue autoTool = new BoolValue("Auto Tool", true, this, () -> this.chestAuraMode.is("Destroy"));
   private final BoolValue switchBack = new BoolValue("Switch Back", true, this, () -> this.chestAuraMode.is("Destroy") && this.autoTool.get());
   private final BoolValue spoofItem = new BoolValue(
      "Spoof Item", false, this, () -> this.chestAuraMode.is("Destroy") && this.autoTool.get() && this.switchBack.get()
   );
   private final SliderValue range = new SliderValue("Range", 4.5F, 0.0F, 6.0F, 0.1F, this, this.chestAura::get);
   private final BoolValue moveFix = new BoolValue("Movement Fix", true, this, this.chestAura::get);
  /** 关闭时开箱只发挥手包（服务器/反作弊仍看到和原版右键一样的包），本地不播放挥手动画。 */
   private final BoolValue swing = new BoolValue("Swing", true, this, () -> this.chestAura.get() && this.chestAuraMode.is("Open"));
   private final BoolValue noCombat = new BoolValue("No Combat", true, this, this.chestAura::get);
   private final BoolValue noScaffold = new BoolValue("No Scaffold", true, this, this.chestAura::get);

   private final LabelValue groupAdvanced = this.group("Advanced");
  // 聊天栏调试统一在 Misc > Debug 的 ChestStealer；latest.log 的 [ChestSteal] 始终写，查"漏拿"用
   private static final long CLICK_EFFECT_DURATION = 420L;
  /** Chest Aura 每次尝试的间隔（tick）：转头 -> 发打开请求 -> 停止转头，等满这么多 tick 再试下一次，不会一直对着箱子转。 */
   private static final int AURA_CYCLE_TICKS = 10;
  /** 转头后至少保持这么多 tick 再发 C08：服务器先收到这个朝向的 C03，打开请求的视线检查才对得上。 */
   private static final int AURA_MIN_AIM_TICKS = 2;
   private static final long MANUAL_CONTAINER_TRACK_TIME = 2000L;
   private static final float SILENT_CHEST_VIEW_SCALE = 1.6F;
  /** Silent Chest View 展开后窗口底边与箱盖之间的间距（GUI 像素）。 */
   private static final float SILENT_CHEST_VIEW_GAP = 6.0F;
  /** 弹出动画起点 / 收回终点的窗口尺寸（相对完整尺寸）；不缩到 0，物品图标缩太小会糊成一团。 */
   private static final float SILENT_CHEST_VIEW_MIN_SCALE = 0.45F;
  /** 弹出 / 收回动画时长（秒）。收回更短，关箱后不拖泥带水。 */
   private static final float SILENT_CHEST_VIEW_OPEN_TIME = 0.26F;
   private static final float SILENT_CHEST_VIEW_CLOSE_TIME = 0.17F;
  /** 同一槽位被服务器拒绝这么多次后视为被插件锁定，跳过它继续拿其他槽。 */
   private static final int MAX_SLOT_REJECTS = 3;
  /** actionNumber -> 被点击的容器槽号；只记录本模块发出的点击。 */
   private final Map<Short, Integer> pendingClicks = new HashMap<>();
   private final Map<Short, Long> pendingClickTimes = new HashMap<>();
   private final Map<Integer, Integer> slotRejects = new HashMap<>();
   private int trackedWindowId = -1;
   private boolean awaitingResync;
   private long resyncStart;
  /** 本模块发出的整窗重发请求的 actionNumber；它的 S32 也算"服务器有回应"。 */
   private short resyncAction = Short.MIN_VALUE;
  /** 当前等待的重发是因确认超时发出的探测：再等不到回应才判定服务器不回 S32。 */
   private boolean resyncProbe;
  /** 看门狗本窗口已经请求过一次重发。 */
   private boolean stallResynced;
   private boolean confirmSeen;
   private boolean confirmUnsupported;
  /** 1.17+：上次整窗重发之后本模块又点了几次（没有 S32，只能靠整窗重发核对）。 */
   private int unverifiedClicks;
  /** 1.17+：当前 awaitingResync 是 shift 点击后在等服务器的拒绝重发（见 isShiftPacing）。 */
   private boolean shiftPaced;
  /** shift 点击后等重发：本连接是否收到过、连续没等到几次、是否判定服务器不会因 shift 点击重发（原生 1.17+ 服务器）。 */
   private boolean shiftResyncSeen;
   private int shiftResyncMisses;
   private boolean shiftResyncUnsupported;
  /** 1.17+：当前 awaitingResync 是收到服务端 Via 的拒绝 Ping 后在等紧随其后的 S30（见 isViaRejectPing）。 */
   private boolean rejectPaced;
  /** 本窗口最后一次点击的时间：1.17+ 关箱前至少等一个往返，看有没有拒绝 Ping 回来。 */
   private long lastStealClickTime;
  /** 本窗口拿过的物品种类：服务器把放下的点击弹回来时，光标上会重新出现其中之一。 */
   private final Set<Item> stolenItems = new java.util.HashSet<>();
  /** 玩家最后一次在容器界面里按鼠标的时间（Normal 模式下玩家可以自己拿东西）。 */
   private long lastUserContainerClick;
  /** 光标上的物品是本模块拿起来的（拿起/放下模式），还没放进背包。 */
   private boolean cursorFromSteal;
   private int leftoverReported = -1;
  /** 同一槽位连续点击后内容完全没变（服务器 S32 "接受" 却又用 S2F 还原，如插件取消点击）达到此次数视为锁定。 */
   private static final int MAX_SLOT_NO_PROGRESS = 3;
  /** 连续无回应后短暂让开目标；失败不能当作成功开箱永久跳过。 */
   private static final int MAX_OPEN_ATTEMPTS = 4;
   private static final long FAILED_OPEN_COOLDOWN = 5000L;
   private record FailedOpen(Vec3 eyes, long retryAfter) {}
   private final Map<BlockPos, FailedOpen> failedOpens = new HashMap<>();
  /** 打开请求与随后出现的窗口相关联的有效时长。 */
   private static final long OPEN_REQUEST_TRACK_TIME = 3000L;
  /** 槽号 -> 上次点击时该槽内容指纹；用来识别"点了但什么都没变"的无效重试。 */
   private final Map<Integer, Long> clickFingerprints = new HashMap<>();
   private final Map<Integer, Integer> slotNoProgress = new HashMap<>();
  /** 看门狗：容器+背包+光标的内容签名，长时间不变且仍有活要干就放弃剩余槽位。 */
   private long progressSignature;
   private long lastProgressTime;
   private boolean stallGaveUp;
  /** 由本模块点击的 S32 往返实测出的延迟（EMA），-1 表示尚未测得。 */
   private long measuredRtt = -1L;
  /** 开箱独立测量：恢复正常的回应立即降低等待，点击确认的历史峰值不应拖慢下一次开箱。 */
   private long measuredOpenRtt = -1L;
   private int unconfirmedExpiries;
  /** 当前窗口对应的箱子方块；方块被破坏而服务器没发 S2E 时据此关闭界面。 */
   private BlockPos windowBlockPos;
   private BlockPos lastOpenRequestPos;
   private long lastOpenRequestTime;
  /** 同一轮开箱的首发时间；重试后的迟到回应不能误测成极低延迟。 */
   private long firstOpenRequestTime;
   private Vec3 lastOpenRequestEyes;
  /** 开箱回应到达前不换目标或重发；否则服务器换窗后会丢掉旧窗口的拿取点击。 */
   private boolean awaitingOpen;
   private BlockPos openAttemptPos;
   private int openAttempts;
   private long lastOpenAttemptTime;
  /** 本次尝试正在瞄的箱子及连续瞄准 tick；移动后在 Motion PRE 校正朝向，下次 Update 验证已发送的射线。 */
   private BlockPos aimPos;
   private int aimTicks;
   private float[] aimRotation;
   private boolean aimedThisTick;
   private int lastAimTick;
   private String lastAuraState;
  /** 距离下一次尝试还要等的 tick。 */
   private int auraCooldown;
  /** S32 支持检测按连接记忆：换世界（小游戏开局）不再重新探测，避免每局第一个箱子都卡两次确认超时。 */
   private Object confirmConnection;
   private final TimerUtil timer = new TimerUtil();
  /** Distance Delay：上一次拿取的箱子槽位和本次拿取后掷出的每格毫秒数。 */
   private int lastStealSlot = -1;
   private double distanceRoll;
  /** Humanize：本次点击之后掷出的基础间隔（Delay 抖动 + 停顿），以及本窗口的开箱/关箱反应时间。 */
   private long humanDelayRoll;
   private long startDelayRoll;
   private long closeDelayRoll;
  /** Shift Double Click：第一下 shift 点击的槽位/物品，第二下的时间。 */
   private int collectSlot = -1;
   private int collectWindow = -1;
   private ItemStack collectStack = ItemStack.EMPTY;
   private long collectFirstTime;
   private long collectAt;
  /** Silent Chest View 弹出进度（缓动后的显示值，0 = 缩在箱子里，1 = 完全展开，打开结尾会略微过冲）。 */
   private float popupValue;
  /** 当前方向动画的线性时间进度（0..1）、该方向开始时的显示值、当前方向是否为打开。 */
   private float popupTime;
   private float popupFrom;
   private boolean popupOpening;
   private long popupLastFrame;
  /** 平滑后的箱盖屏幕坐标：转头/移动时窗口带一点跟随感，不会每帧硬跳。 */
   private float popupLidX;
   private float popupLidY;
   private boolean popupLidValid;
  /** 箱子转出视野时窗口淡出、转回来再淡入，而不是瞬间消失。 */
   private float popupLidVisibility;
   private final Map<Integer, Long> clickedChestSlots = new HashMap<>();
   public boolean stealing;
   private InvManager invManager;
   public int tick = 0;
   private int startTick = 0;
   private int closeTick = 0;
   private int lastWindowId = -1;
   private boolean contentsSeen;
   private int syncedWindowId = -1;
   private long chestOpenTime;
   private BlockPos currentContainerPos;
   private BlockPos manualContainerPos;
   private long manualContainerTime;
   private ChestMenu silentChestContainer;
  /** 上一帧各槽实际画出来的物品（含消失动画里的旧图标）：调试/回归测试用它判断"弹窗此刻看起来有没有东西"。 */
   private final List<ItemStack> silentChestDrawnItems = new ArrayList<>();
  /** 1.8 ContainerLocalMenu.rawTitle：S2D 标题组件的原始字符串（含翻译键），按窗口号记下。 */
   private int openScreenWindowId = -1;
   private String openScreenRawTitle;
  /** 在 OpenScreen 回调中绑定，不能等到下一 tick 再依赖会过期/被清除的请求。 */
   private BlockPos openScreenBlockPos;
   private BlockPos silentChestContainerPos;
   private int silentChestWindowId = -1;
  /** 1.8 方块 id：箱子上方是这些方块时箱子仍能打开（1.21 改用 isRedstoneConductor，见 getNearestChestPos）。 */
   private final int[] blockedList = new int[]{
      0,
      8,
      9,
      18,
      26,
      27,
      28,
      30,
      32,
      44,
      50,
      51,
      53,
      54,
      55,
      59,
      63,
      64,
      65,
      66,
      67,
      68,
      69,
      70,
      71,
      72,
      75,
      76,
      77,
      78,
      85,
      90,
      93,
      94,
      96,
      101,
      102,
      104,
      105,
      106,
      107,
      108,
      109,
      113,
      114,
      115,
      126,
      127,
      128,
      131,
      132,
      134,
      135,
      136,
      139,
      141,
      142,
      143,
      144,
      145,
      146,
      147,
      148,
      149,
      150,
      151,
      154,
      156,
      157,
      158,
      160,
      163,
      164,
      171,
      175,
      176,
      177,
      180,
      183,
      184,
      185,
      186,
      187,
      188,
      189,
      190,
      191,
      192
   };
   private boolean isDamaged = false;
   private int oldSlot = -1;
   private static final Set<BlockPos> openedPos = ConcurrentHashMap.newKeySet();

   @Override
   public void onDisable() {
      this.stopDestroyAura();
      openedPos.clear();
      this.tick = 0;
      this.startTick = 0;
      this.closeTick = 0;
      this.stealing = false;
      this.lastWindowId = -1;
      this.contentsSeen = false;
      this.syncedWindowId = -1;
      this.resetOpenAttempts();
      this.resetClickTracking(-1);
      this.resetSilentChestView();
      this.openScreenWindowId = -1;
      this.openScreenRawTitle = null;
      this.openScreenBlockPos = null;
      super.onDisable();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.resetWorldState();
      if (event.oldWorld() != null && event.oldWorld() != event.newWorld()) {
         this.setEnabled(false);
      }
   }

   @EventTarget
   public void onRespawn(RespawnEvent event) {
      this.resetWorldState();
      this.setEnabled(false);
   }

   private void resetWorldState() {
      this.stopDestroyAura();
      this.openScreenWindowId = -1;
      this.openScreenRawTitle = null;
      this.openScreenBlockPos = null;
      openedPos.clear();
      this.syncedWindowId = -1;
      this.resetClickTracking(-1);
  // 同一连接内换世界保留 S32 支持检测结果和实测延迟；换服（新的 NetHandler）才重新探测。
      Object connection = mc.getConnection();
      if (connection != this.confirmConnection) {
         this.confirmConnection = connection;
         this.confirmSeen = false;
         this.confirmUnsupported = false;
         this.unconfirmedExpiries = 0;
         this.measuredRtt = -1L;
         this.measuredOpenRtt = -1L;
         this.shiftResyncSeen = false;
         this.shiftResyncMisses = 0;
         this.shiftResyncUnsupported = false;
      }

      this.resetOpenAttempts();
      this.resetSilentChestView();
   }

   private void resetOpenAttempts() {
      this.openAttemptPos = null;
      this.openAttempts = 0;
      this.lastOpenAttemptTime = 0L;
      this.lastOpenRequestPos = null;
      this.lastOpenRequestTime = 0L;
      this.firstOpenRequestTime = 0L;
      this.lastOpenRequestEyes = null;
      this.awaitingOpen = false;
      this.currentContainerPos = null;
      this.aimPos = null;
      this.aimTicks = 0;
      this.aimRotation = null;
      this.aimedThisTick = false;
      this.auraCooldown = 0;
      this.lastAuraState = null;
      this.failedOpens.clear();
   }

   private void resetClickTracking(int windowId) {
      this.pendingClicks.clear();
      this.pendingClickTimes.clear();
      this.slotRejects.clear();
      this.clickFingerprints.clear();
      this.slotNoProgress.clear();
      this.trackedWindowId = windowId;
      this.unverifiedClicks = 0;
      this.awaitingResync = false;
      this.shiftPaced = false;
      this.rejectPaced = false;
      this.lastStealClickTime = 0L;
      this.stolenItems.clear();
      this.lastStealSlot = -1;
      this.collectSlot = -1;
      this.cursorFromSteal = false;
      this.leftoverReported = -1;
      this.stallGaveUp = false;
      this.stallResynced = false;
      this.resyncAction = Short.MIN_VALUE;
      this.resyncProbe = false;
      this.progressSignature = 0L;
      this.lastProgressTime = System.currentTimeMillis();
      this.windowBlockPos = null;
   }

   private void resetSilentChestView() {
      this.clickedChestSlots.clear();
      this.manualContainerPos = null;
      this.manualContainerTime = 0L;
      this.silentChestContainer = null;
      this.silentChestDrawnItems.clear();
      this.silentChestContainerPos = null;
      this.silentChestWindowId = -1;
      this.popupValue = 0.0F;
      this.popupTime = 0.0F;
      this.popupFrom = 0.0F;
      this.popupOpening = false;
      this.popupLastFrame = 0L;
      this.popupLidValid = false;
      this.popupLidVisibility = 0.0F;
   }

  /** Capture before automated clicks mutate the live menu, including a complete transfer in one tick. */
   private void captureSilentChestView(ChestMenu chest) {
      if (!this.silent.get() || !this.silentChestView.get() || this.getStealableSize(chest) <= 0) {
         return;
      }
      boolean newWindow = this.silentChestWindowId != chest.containerId;
      if (newWindow) {
         this.popupValue = 0.0F;
         this.popupTime = 0.0F;
         this.popupFrom = 0.0F;
         this.popupOpening = true;
         this.popupLastFrame = 0L;
         this.popupLidValid = false;
         this.popupLidVisibility = 0.0F;
         this.clickedChestSlots.clear();
         this.silentChestWindowId = chest.containerId;
         this.silentChestContainerPos = this.requestedChestPos(chest);
      }
      this.silentChestContainer = chest;
      if (this.trackedWindowId == chest.containerId && this.windowBlockPos != null) {
         this.silentChestContainerPos = this.windowBlockPos;
      }
      if (newWindow) {
         this.debug("silent view: window " + chest.containerId + " -> "
            + (this.silentChestContainerPos != null ? this.silentChestContainerPos : "no chest bound"));
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.stealingIndicator.get() && this.stealing) {
         ScaledResolution sr = new ScaledResolution(mc);
         Interface hudMod = Client.INSTANCE.getModuleManager().getModule(Interface.class);
         RenderUtil.drawVanillaShadow(mc.font, 
               "§lStealing...",
               sr.getScaledWidth() / 2.0F - mc.font.width("§lStealing...") / 2.0F,
               sr.getScaledHeight() / 2.0F + 10.0F,
               hudMod.color(0)
            );
      }

      if (this.silentChestView.get()) {
  // 与 legacy（1.8.9 Moonlight）一致：只在真正拿取期间显示，固定尺寸，直接画容器当前内容（拿走就没了）。
  // legacy 还要求 currentScreen != null；26.2 的 Silent 不建界面（screen 为 null），这一条不搬。
         boolean visible = this.silent.get()
            && mc.player != null
            && mc.player.containerMenu instanceof ChestMenu
            && this.stealing;

         if (visible) {
            this.captureSilentChestView((ChestMenu)mc.player.containerMenu);
         }

         float dt = this.stepSilentChestPopup(visible);
         if (!visible && this.popupValue <= 0.0F) {
            this.silentChestContainer = null;
            this.silentChestContainerPos = null;
            this.silentChestWindowId = -1;
            this.clickedChestSlots.clear();
            return;
         }

         ChestMenu container = this.silentChestContainer;
         BlockPos containerPos = this.silentChestContainerPos;
         if (container == null || containerPos == null || container.slots.isEmpty()) {
            return;
         }

         ScaledResolution sr = event.scaledResolution();
         float[] rawLid = this.projectChestLid(containerPos, sr.getScaleFactor());
         if (rawLid != null) {
            if (!this.popupLidValid || this.popupValue < 0.02F) {
               this.popupLidX = rawLid[0];
               this.popupLidY = rawLid[1];
               this.popupLidValid = true;
            } else {
               float follow = 1.0F - (float)Math.exp(-dt * 22.0F);
               this.popupLidX += (rawLid[0] - this.popupLidX) * follow;
               this.popupLidY += (rawLid[1] - this.popupLidY) * follow;
            }
         }

         this.popupLidVisibility += ((rawLid != null ? 1.0F : 0.0F) - this.popupLidVisibility) * (1.0F - (float)Math.exp(-dt * 14.0F));
         if (!this.popupLidValid) {
            return;
         }

         float[] lid = new float[]{this.popupLidX, this.popupLidY};
         float popupProgress = this.popupValue;
  // 前半段（打开时）/ 后半段（关闭时）完成淡入淡出，中间保持不透明，避免整个过程都是半透明的。
         float fade = Math.max(0.0F, Math.min(1.0F, popupProgress / 0.5F));
         float popupAlpha = fade * fade * (3.0F - 2.0F * fade) * this.popupLidVisibility;
  // JS 脚本的弹出动画（View Animation 选了脚本模式）：{进度, 透明度, 缩放倍数, x 偏移, y 偏移}
         float[] custom = this.viewAnimation.is("Pop") ? null
            : wtf.moonlight.script.ScriptModes.chestView(popupProgress, popupAlpha, this.popupOpening, this.popupTime, lid[0], lid[1]);
         if (custom != null) {
            popupProgress = custom[0];
            popupAlpha = custom[1] * this.popupLidVisibility;
         }

         if (popupAlpha <= 0.01F || popupProgress <= 0.01F) {
            return;
         }

         int size = container.getContainer().getContainerSize();
         int chestRows = (size + 8) / 9;
         float popupWidth = 166.0F;
         float popupHeight = 4.0F + chestRows * 18.0F;
         float fullWidth = popupWidth * SILENT_CHEST_VIEW_SCALE;
         float fullHeight = popupHeight * SILENT_CHEST_VIEW_SCALE;
  // 完全展开后的位置：箱盖正上方，钉在箱子上；箱子转出屏幕时窗口跟着出屏，不夹在屏幕边上。
         float targetX = lid[0];
         float targetY = lid[1] - SILENT_CHEST_VIEW_GAP - fullHeight / 2.0F;
         if (targetX + fullWidth / 2.0F < 0.0F
            || targetX - fullWidth / 2.0F > sr.getScaledWidth()
            || targetY + fullHeight / 2.0F < 0.0F
            || targetY - fullHeight / 2.0F > sr.getScaledHeight()) {
            return;
         }
  // 窗口始终停在目标位置，只以离箱盖最近的那一点为原点缩放：像 popover 一样从箱子冒出来、缩回箱子。
         float originX = Math.max(targetX - fullWidth / 2.0F, Math.min(targetX + fullWidth / 2.0F, lid[0]));
         float originY = Math.max(targetY - fullHeight / 2.0F, Math.min(targetY + fullHeight / 2.0F, lid[1]));
         float growth = SILENT_CHEST_VIEW_MIN_SCALE + (1.0F - SILENT_CHEST_VIEW_MIN_SCALE) * popupProgress;
         float popupScale = growth * SILENT_CHEST_VIEW_SCALE * (custom != null ? custom[2] : 1.0F);
         float centerX = originX + (targetX - originX) * growth + (custom != null ? custom[3] : 0.0F);
         float centerY = originY + (targetY - originY) * growth + (custom != null ? custom[4] : 0.0F);
         float roundX = centerX - popupWidth / 2.0F;
         float roundY = centerY - popupHeight / 2.0F;
         float animatedX = centerX - popupWidth / 2.0F * popupScale;
         float animatedY = centerY - popupHeight / 2.0F * popupScale;
         RoundedUtil.drawRound(
            animatedX,
            animatedY,
            popupWidth * popupScale,
            popupHeight * popupScale,
            3.0F * popupScale,
            ColorUtil.applyOpacity(this.backGroundColor.get(), popupAlpha)
         );
         double startX = roundX + 3.0F;
         double startY = roundY + 3.0F;
         GuiGraphicsExtractor graphics = RenderContext.graphics();
         graphics.pose().pushMatrix();
         graphics.pose().translate(centerX, centerY);
         graphics.pose().scale(popupScale, popupScale);
         graphics.pose().translate(-centerX, -centerY);

         while (this.silentChestDrawnItems.size() < size) {
            this.silentChestDrawnItems.add(ItemStack.EMPTY);
         }

         for (int slot = 0; slot < size; slot++) {
            int x = (int)(startX + slot % 9 * 18);
            int y = (int)(startY + slot / 9 * 18);
            Long clickedAt = this.clickedChestSlots.get(slot);
            float slotScale = 1.0F;
            if (clickedAt != null) {
               long elapsed = System.currentTimeMillis() - clickedAt;
               float pressProgress = Math.min(1.0F, elapsed / 180.0F);
               slotScale -= 0.16F * (float)Math.sin(Math.PI * pressProgress);
            }

            ItemStack drawn = container.getSlot(slot).getItem();
            this.silentChestDrawnItems.set(slot, drawn);
            if (drawn.isEmpty()) {
               continue;
            }

            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 8.0F, y + 8.0F);
            graphics.pose().scale(slotScale, slotScale);
            graphics.pose().translate(-(x + 8.0F), -(y + 8.0F));
  // EdMoonlight-TODO: 1.21 GuiGraphicsExtractor.renderItem has no alpha/blend-colour input, items are drawn opaque
            graphics.item(drawn, x, y);
            graphics.pose().popMatrix();
         }

         graphics.pose().popMatrix();
         double effectStartX = centerX + (startX - centerX) * popupScale;
         double effectStartY = centerY + (startY - centerY) * popupScale;
         this.renderClickedSlotEffects(effectStartX, effectStartY, popupScale, popupAlpha);
      }
   }

  /**
  * 推进弹出动画一帧，返回本帧时长（秒）。按固定时长播放，不再用弹簧（弹簧的过冲会同时作用在位置、尺寸和透明度上，抖得很怪）：
  * 打开 SILENT_CHEST_VIEW_OPEN_TIME 秒，缓出并在结尾轻轻回弹一点；关闭 SILENT_CHEST_VIEW_CLOSE_TIME 秒，先慢后快地缩回箱子。
  * 半途换方向时从当前显示值接着播，不会跳变。
  */
   private float stepSilentChestPopup(boolean open) {
      long now = System.nanoTime();
      float dt = this.popupLastFrame == 0L ? 0.0F : Math.min(0.05F, (now - this.popupLastFrame) / 1.0E9F);
      this.popupLastFrame = now;
      if (open != this.popupOpening) {
         this.popupOpening = open;
         this.popupFrom = this.popupValue;
         this.popupTime = 0.0F;
      }

      if (open ? this.popupValue >= 1.0F && this.popupTime >= 1.0F : this.popupValue <= 0.0F) {
         return dt;
      }

      this.popupTime = Math.min(1.0F, this.popupTime + dt / (open ? SILENT_CHEST_VIEW_OPEN_TIME : SILENT_CHEST_VIEW_CLOSE_TIME));
      float t = this.popupTime;
      if (open) {
         float u = t - 1.0F;
         float back = 1.0F + 2.2F * u * u * u + 1.2F * u * u;
         this.popupValue = this.popupFrom + (1.0F - this.popupFrom) * back;
      } else {
         this.popupValue = this.popupFrom * (1.0F - t * t);
      }

      if (t >= 1.0F) {
         this.popupValue = open ? 1.0F : 0.0F;
      }

      return dt;
   }

  /** 箱盖顶面中心投影到屏幕上的坐标；大箱子取两半的中点。在相机背后时返回 null。 */
   private float[] projectChestLid(BlockPos pos, int factor) {
      try {
         double x = pos.getX() + 0.5;
         double z = pos.getZ() + 0.5;
         BlockPos partner = this.connectedChest(pos);
         if (partner != null) {
            x = (pos.getX() + partner.getX() + 1.0) / 2.0;
            z = (pos.getZ() + partner.getZ() + 1.0) / 2.0;
         }

         double dx = x - Projection.cameraPos().x;
         double dy = pos.getY() + 0.875 - Projection.cameraPos().y;
         double dz = z - Projection.cameraPos().z;
         float[] projected = project(dx, dy, dz, factor);
         return projected != null && projected[2] >= 0.0 && projected[2] < 1.0 ? projected : null;
      } catch (Exception e) {
         return null;
      }
   }

   private void renderClickedSlotEffects(double startX, double startY, float popupScale, float popupAlpha) {
      long now = System.currentTimeMillis();
      Iterator<Map.Entry<Integer, Long>> iterator = this.clickedChestSlots.entrySet().iterator();

      while (iterator.hasNext()) {
         Map.Entry<Integer, Long> entry = iterator.next();
         long elapsed = now - entry.getValue();
         if (elapsed >= CLICK_EFFECT_DURATION) {
            iterator.remove();
         } else {
            float progress = elapsed / (float)CLICK_EFFECT_DURATION;
            float slotSize = 18.0F * popupScale;
            float slotX = (float)(startX + entry.getKey() % 9 * slotSize) - popupScale;
            float slotY = (float)(startY + entry.getKey() / 9 * slotSize) - popupScale;
            float centerX = slotX + slotSize / 2.0F;
            float centerY = slotY + slotSize / 2.0F;
  // Click Effect：脚本模式由脚本画；Ripple = 原来的波纹（UiEffects.ripple，脚本里是 animation.ripple）
            ItemStack clickedStack = this.silentChestContainer == null || entry.getKey() >= this.silentChestContainer.slots.size()
               ? null
               : this.silentChestContainer.getSlot(entry.getKey()).getItem();
            if (this.clickEffect.is("Ripple")) {
               wtf.moonlight.util.render.animations.UiEffects.ripple(
                  centerX, centerY, slotSize, progress, new Color(255, 255, 255, Math.round(255.0F * Math.max(0.0F, Math.min(1.0F, popupAlpha))))
               );
            } else if (!this.clickEffect.is("None")) {
               wtf.moonlight.script.ScriptModes.chestClick(entry.getKey(), centerX, centerY, slotSize, progress, elapsed, popupAlpha, clickedStack);
            }
         }
      }
   }

   public float[] calculate(BlockPos blockPos, int factor) {
      try {
         float renderX = (float)Projection.cameraPos().x;
         float renderY = (float)Projection.cameraPos().y;
         float renderZ = (float)Projection.cameraPos().z;
         float x = blockPos.getX() + 0.5F - renderX;
         float y = blockPos.getY() + 0.5F - renderY;
         float z = blockPos.getZ() + 0.5F - renderZ;
         float[] projectedCenter = project(x, y, z, factor);
         return projectedCenter != null && projectedCenter[2] >= 0.0 && projectedCenter[2] < 1.0
            ? new float[]{projectedCenter[0], projectedCenter[1], projectedCenter[0], projectedCenter[1]}
            : null;
      } catch (Exception var10) {
         return null;
      }
   }

  /** 1.8 gluProject with ActiveRenderInfo matrices; x/y/z are camera-relative like 1.8, result in GUI coordinates (factor kept for the 1.8 signature). */
   private static float[] project(double x, double y, double z, int factor) {
      return Projection.project2D(x + Projection.cameraPos().x, y + Projection.cameraPos().y, z + Projection.cameraPos().z);
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.aimedThisTick = false;
      if (mc.player == null || mc.level == null || mc.gameMode == null) {
         this.stopDestroyAura();
         return;
      }
      boolean destroying = false;
      if (this.auraCooldown > 0) {
         this.auraCooldown--;
      }

  // Silent 拿箱子时没有界面（screen 为 null），但箱子窗口还开着：以前这时 Chest Aura 照样去开下一个箱子，
  // 服务器换成新窗口，上一个箱子没拿完的就漏了（再开一次才拿到）。有容器窗口开着时不开新箱子。
      boolean containerOpen = mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu;
      boolean waitingOpen = this.awaitingOpen
         && System.currentTimeMillis() - this.lastOpenRequestTime < this.openRetryDelay();
      if (this.chestAura.get() && containerOpen) {
         this.tick = 0;
         this.auraState("paused: container open");
      } else if (this.chestAura.get() && this.chestAuraMode.is("Open") && waitingOpen) {
         this.tick = 0;
         this.auraState("waiting for open response");
      } else if (this.chestAura.get()
         && (!this.noCombat.get() || this.getModule(KillAura.class).target == null)
         && mc.gui.screen() == null
         && PingSpoofComponent.packets.isEmpty()) {
         if (this.noScaffold.get() && this.isEnabled(Scaffold.class) || Clutch.isWorking() || this.getModule(InvManager.class).isMoved()) {
            this.stopDestroyAura();
            this.tick = 0;
            this.auraState(Clutch.isWorking() ? "paused: Clutch" : this.getModule(InvManager.class).isMoved() ? "paused: InvManager moving" : "paused: Scaffold");
            return;
         }

         BlockPos chestPos = this.getNearestChestPos();
         this.currentContainerPos = null;
         if (chestPos != null) {
            this.currentContainerPos = chestPos;
            String var3 = this.chestAuraMode.getValue();
            switch (var3) {
               case "Open":
                  if (!openedPos.contains(chestPos)) {
                     this.updateOpenAura(chestPos);
                  }
                  break;
               case "Destroy":
                  destroying = true;
                  this.updateDestroyAura(chestPos);
            }
         } else {
            this.tick = 0;
            this.auraState("no unopened chest in range (" + openedPos.size() + " marked opened)");
         }
      } else if (this.chestAura.get() && mc.gui.screen() == null) {
         this.auraState(this.noCombat.get() && this.getModule(KillAura.class).target != null ? "paused: combat" : "paused: packets held (PingSpoof/Blink)");
      }

      if (!destroying) {
         this.stopDestroyAura();
      }
      if (!this.aimedThisTick) {
         this.tick = 0;
      }
   }

   private void updateDestroyAura(BlockPos chestPos) {
      int bestSlot = this.autoTool.get() ? PlayerUtil.findTool(chestPos) : -1;
      if (bestSlot >= 0 && bestSlot < 9) {
         if (this.switchBack.get() && this.oldSlot == -1) {
            this.oldSlot = mc.player.getInventory().getSelectedSlot();
         }
         if (this.switchBack.get() && this.spoofItem.get()) {
            SpoofSlotComponent.startSpoofing(this, bestSlot);
         } else {
            mc.player.getInventory().setSelectedSlot(bestSlot);
         }
      }
      this.isDamaged = true;
      mc.gameMode.continueDestroyBlock(chestPos, Direction.UP);
   }

   private void stopDestroyAura() {
      if (this.isDamaged && mc.gameMode != null) {
         mc.gameMode.stopDestroyBlock();
      }
      this.isDamaged = false;
      if (this.oldSlot >= 0 && this.oldSlot < 9 && mc.player != null) {
         mc.player.getInventory().setSelectedSlot(this.oldSlot);
      }
      SpoofSlotComponent.stopSpoofing(this);
      this.oldSlot = -1;
   }

  /**
  * Chest Aura Open：每 AURA_CYCLE_TICKS tick 一次尝试。第 1 tick 转头（C03 把朝向发给服务器），
  * 下一 tick 在 UpdateEvent（玩家移动和本 tick C03 之前，与原版右键处理时机相同）用服务器已知的朝向/位置
  * 走 onPlayerRightClick 发 C08，然后停止转头冷却到下一次尝试。
  */
   private void updateOpenAura(BlockPos chestPos) {
      if (this.aimPos != null && (!this.aimPos.equals(chestPos) || this.lastAimTick != mc.player.tickCount - 1)) {
  // 目标箱子换了，或上一 tick 没转头（中途被打断）：服务器没收到对准的朝向，重新开始，不计数。
         this.aimPos = null;
         this.aimTicks = 0;
         this.aimRotation = null;
      }

      if (this.aimPos == null) {
         if (this.auraCooldown > 0 && !(this.awaitingOpen
            && System.currentTimeMillis() - this.lastOpenRequestTime >= this.openRetryDelay())) {
            this.auraState("cooldown");
            return;
         }

         if (this.openAttemptPos == null || !chestPos.equals(this.openAttemptPos)
            && !chestPos.equals(this.connectedChest(this.openAttemptPos))) {
            this.openAttemptPos = chestPos;
            this.openAttempts = 0;
            this.lastOpenAttemptTime = 0L;
            this.firstOpenRequestTime = 0L;
         }

         if (this.openAttempts >= MAX_OPEN_ATTEMPTS) {
            FailedOpen failure = new FailedOpen(mc.player.getEyePosition(1.0F), System.currentTimeMillis() + FAILED_OPEN_COOLDOWN);
            this.failedOpens.put(chestPos.immutable(), failure);
            BlockPos partner = this.connectedChest(chestPos);
            if (partner != null) this.failedOpens.put(partner.immutable(), failure);
            this.debug("chest aura: " + chestPos + " did not open after " + MAX_OPEN_ATTEMPTS + " attempts, retry after moving or cooldown");
            this.openAttemptPos = null;
            this.openAttempts = 0;
            return;
         }

  // 高延迟时上一次请求的回应还可能在路上，间隔不足时不重发（避免关箱后又被重复打开）。
         if (System.currentTimeMillis() - this.lastOpenAttemptTime < this.openRetryDelay()) {
            this.auraState("retry wait " + this.openRetryDelay() + "ms");
            return;
         }

         this.aimPos = chestPos;
         this.aimTicks = 0;
         this.aimRotation = null;
      }

      if (this.sneakingWithItem()) {
         this.auraState("sneaking with item");
         return;
      }

      if (this.aimTicks >= AURA_MIN_AIM_TICKS - 1 && this.clickChest(chestPos)) {
         return;
      }
      if (!this.aimAt(chestPos)) {
         this.endAuraCycle();
         this.auraState("no chest face in reach");
         return;
      }
      this.aimTicks++;
      this.auraState("aiming " + chestPos);
   }

   private boolean sneakingWithItem() {
      return mc.player.isShiftKeyDown()
         && (!mc.player.getMainHandItem().isEmpty() || !mc.player.getOffhandItem().isEmpty());
   }

  /** 中心有更大的移动容错；接近范围边缘时，再找对称内缩后的近点及其他可命中部位。 */
   private float[] chestAimRotation(BlockPos pos) {
      if (!(mc.level.getBlockState(pos).getBlock() instanceof ChestBlock)) return null;
      var shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
      if (shape.isEmpty()) return null;
      AABB box = shape.bounds().move(pos).deflate(0.1);
      Vec3 center = box.getCenter();
      float[] rotation = RotationUtil.getRotations(center);
      if (this.chestHit(pos, rotation) != null) return rotation;
      rotation = RotationUtil.getRotations(RotationUtil.getNearestPointBB(mc.player.getEyePosition(1.0F), box));
      if (this.chestHit(pos, rotation) != null) return rotation;
      for (double x : new double[]{box.minX, center.x, box.maxX}) {
         for (double y : new double[]{box.minY, center.y, box.maxY}) {
            for (double z : new double[]{box.minZ, center.z, box.maxZ}) {
               rotation = RotationUtil.getRotations(x, y, z);
               if (this.chestHit(pos, rotation) != null) return rotation;
            }
         }
      }
      return null;
   }

   private boolean aimAt(BlockPos chestPos) {
      float[] rot = this.chestAimRotation(chestPos);
      if (rot == null) return false;
      RotationUtil.setRotation(rot, this.moveFix.get() ? MovementCorrection.SILENT : MovementCorrection.OFF, false);
      this.aimRotation = rot;
      this.lastAimTick = mc.player.tickCount;
      this.aimedThisTick = true;
      this.tick = Math.max(1, this.aimTicks + 1);
      return true;
   }

  /**
  * 此时玩家还没移动、本 tick 的 C03 还没发：服务器认为的位置/朝向就是上一 tick 发出的，射线按它取 face/hitVec，
  * 与原版右键（runTick 里 rightClickMouse 先于 thePlayer.onUpdate）完全同序。
  */
   private boolean clickChest(BlockPos pos) {
  // 只用已实际派发的朝向。射线没命中就继续瞄准，不能用未发送的 aim/center 冒充命中。
      BlockHitResult hit = this.chestHit(pos, RotationUtil.serverRotation);
      if (hit == null || this.sneakingWithItem()) return false;
      BlockPos hitPos = hit.getBlockPos();
  // 本 tick 继续保持朝向：C08 之后的 C03 仍对着箱子，不在点击同一 tick 突然转回去。
      this.aimAt(pos);
  // 走原版右键流程（同步手持槽 + C08 + 挥手），与玩家手动右键箱子发出的包完全一致。
      boolean activated = mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), hitPos, hit.getDirection(), hit.getLocation());
      if (this.swing.get()) {
         mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
      } else {
         mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      }

      this.lastOpenRequestPos = hitPos.immutable();
      this.lastOpenRequestTime = System.currentTimeMillis();
      this.lastOpenRequestEyes = mc.player.getEyePosition(1.0F);
      this.awaitingOpen = true;
      this.openAttempts++;
      this.lastOpenAttemptTime = this.lastOpenRequestTime;
      this.aimTicks++;
      this.debug("chest aura: open " + hitPos + " face " + hit.getDirection() + " via server"
         + (activated ? "" : " (client not activated)") + " (attempt " + this.openAttempts + "/" + MAX_OPEN_ATTEMPTS + ")");
      this.lastAuraState = null;
      this.endAuraCycle();
      return true;
   }

  /** Debug：Chest Aura 当前在等什么，状态变化时才输出一次，方便看出为什么没发打开请求。 */
   private void auraState(String state) {
      if (!state.equals(this.lastAuraState)) {
         this.lastAuraState = state;
         this.debug("chest aura: " + state);
      }
   }

   private void endAuraCycle() {
  // 本次尝试从第 1 个转头 tick 到现在用了 aimTicks tick；冷却补足到两次尝试的开始正好相隔 AURA_CYCLE_TICKS tick。
      this.auraCooldown = Math.max(1, AURA_CYCLE_TICKS - this.aimTicks + 1);
      this.aimPos = null;
      this.aimTicks = 0;
      this.aimRotation = null;
   }

  /**
  * 先用世界射线；有遮挡时仍允许隔墙开箱，但命中点必须由同一朝向与目标真实形状求交，
  * 不能用未发送的朝向或固定点代替。沿用配置范围及原来的半格射线余量，不按原版距离截断。
  */
   private BlockHitResult chestHit(BlockPos pos, float[] rotation) {
      if (rotation == null || rotation.length < 2) return null;
      if (!(mc.level.getBlockState(pos).getBlock() instanceof ChestBlock)) return null;
      double reach = Math.max(this.range.getValue() + 0.5, mc.player.blockInteractionRange());
      Vec3 eyes = mc.player.getEyePosition(1.0F);
      Vec3 look = mc.player.getLookCustom(rotation[0], rotation[1]);
      Vec3 end = eyes.add(look.x * reach, look.y * reach, look.z * reach);
      BlockPos partner = this.connectedChest(pos);
      BlockHitResult ray = mc.level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
      if (ray.getType() == HitResult.Type.BLOCK
         && (ray.getBlockPos().equals(pos) || ray.getBlockPos().equals(partner))) return ray;

      BlockHitResult targetHit = mc.level.getBlockState(pos).getShape(mc.level, pos).clip(eyes, end, pos);
      if (partner != null) {
         BlockHitResult partnerHit = mc.level.getBlockState(partner).getShape(mc.level, partner).clip(eyes, end, partner);
         if (partnerHit != null && (targetHit == null
            || eyes.distanceToSqr(partnerHit.getLocation()) < eyes.distanceToSqr(targetHit.getLocation()))) {
            targetHit = partnerHit;
         }
      }
      return targetHit;
   }

   @EventTarget
   public void onContainerPacket(ContainerPacketEvent event) {
      var incoming = event.packet();
      if (incoming instanceof ClientboundOpenScreenPacket open) {
         String previousTitle = this.openScreenRawTitle;
         BlockPos previousPos = this.openScreenBlockPos;
         this.openScreenRawTitle = open.getTitle() == null ? null : open.getTitle().toString();
         this.openScreenWindowId = open.getContainerId();
         this.openScreenBlockPos = null;
         if (mc.player != null && mc.player.containerMenu.containerId == open.getContainerId()) {
            BlockPos requestedPos = this.recentRequestedChestPos();
  // 已消费的请求只能关联同箱、同标题的迟到重复回应，不能把随后打开的服务器选择器当箱子偷。
            if (this.awaitingOpen || requestedPos != null && requestedPos.equals(previousPos)
               && this.openScreenRawTitle != null && this.openScreenRawTitle.equals(previousTitle)) {
               this.openScreenBlockPos = requestedPos;
            }
            if (this.awaitingOpen && this.openScreenBlockPos != null) {
  // 原生 1.17+ 没有 S32；开箱往返也能反映 Tab 延迟尚未更新的网络波动。
               long rtt = this.openResponseLatency();
               this.recordOpenLatency(rtt);
               this.measuredRtt = this.measuredRtt < 0L ? rtt : (this.measuredRtt * 3L + rtt) / 4L;
            }
            this.awaitingOpen = false;
  // 不等首次渲染才锁鼠标：那之前玩家 tick 可能已开始拿取或走到下一个箱子。
            if (this.silent.get() && this.getStealableSize(mc.player.containerMenu) > 0
               && mc.gui.screen() instanceof AbstractContainerScreen<?> screen
               && screen.getMenu() == mc.player.containerMenu) {
               MouseGrab.grabForSilent();
            }
         }
      } else if (incoming instanceof ClientboundContainerSetContentPacket contents && contents.containerId() != 0) {
         this.markContentsSynced(contents.containerId());
      } else if (incoming instanceof ClientboundPingPacket ping
         && (legacyTransactions() ? (ping.getId() & LEGACY_REJECT_BIT) != 0 : isViaRejectPing(ping.getId()))) {
         if (legacyTransactions()) {
            this.onConfirmTransaction(ping.getId() >>> 16 & 0xFF, (short)ping.getId(), false);
         } else {
            this.onViaReject(ping.getId() >>> 16 & 0xFF);
         }
      }

      if (this.chestAura.get() && this.detectOtherOpened.get()
         && incoming instanceof ClientboundBlockEventPacket blockEvent
         && blockEvent.getBlock() instanceof ChestBlock && blockEvent.getB0() == 1 && blockEvent.getB1() > 0) {
         BlockPos position = blockEvent.getPos();
  // 自己的开盖事件可能先于窗口回应；尚未收到窗口不能因此跳过当前目标。
         if (!this.awaitingOpen || this.lastOpenRequestPos == null
            || !position.equals(this.lastOpenRequestPos) && !position.equals(this.connectedChest(this.lastOpenRequestPos))) {
            this.markOpenedChest(position);
         }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
  // 1.21 的 C08 总是带方块坐标（1.8 坐标为 -1 -1 -1 的"使用物品" C08 现在是 ServerboundUseItemPacket）。
      if (event.getState() == PacketEvent.State.OUTGOING && event.getPacket() instanceof ServerboundUseItemOnPacket packet) {
         BlockPos position = packet.getHitResult().getBlockPos().immutable();
         if (position != null
            && mc.level != null
            && mc.level.getBlockState(position).getBlock() instanceof ChestBlock) {
            long now = System.currentTimeMillis();
            if (!this.awaitingOpen || this.firstOpenRequestTime == 0L || this.lastOpenRequestPos == null
               || !position.equals(this.lastOpenRequestPos) && !position.equals(this.connectedChest(this.lastOpenRequestPos))) {
               this.firstOpenRequestTime = now;
            }
            this.currentContainerPos = position;
            this.manualContainerPos = position;
            this.manualContainerTime = now;
            this.lastOpenRequestPos = position;
            this.lastOpenRequestTime = this.manualContainerTime;
            this.lastOpenRequestEyes = mc.player == null ? null : mc.player.getEyePosition(1.0F);
            this.awaitingOpen = true;
         }
      }
   }

  /** ViaVersion 1.16.4->1.17：被拒绝的 S32 变成 id = 1<<30 | windowId<<16 | action 的 Ping（被接受的 S32 直接丢弃）。 */
   private static final int LEGACY_REJECT_BIT = 1 << 30;

  /**
  * 1.17+ 目标版本连 <= 1.16.4 后端（服务端 ViaVersion，如 1.8 小游戏服）：服务端 Via 同样把被拒绝的 S32 变成这种 Ping，
  * 而且它给每个点击写的 actionNumber 都是 0、点击物品取点击后的光标。合并到已有堆叠的放下点击光标变空、服务器算出的却是原堆叠，
  * 必然被拒绝锁窗，之后到 Pong 送达前的点击全被丢弃（客户端预测拿到了 = 假物品）。
  * 旧服 Grim 的负数 S32 经 Via 也带 1<<30 标记，不能只看最高两位；真正的点击拒绝 actionNumber 是 0。
  */
   public static boolean isViaRejectPing(int id) {
      return (id & 0xFF00FFFF) == LEGACY_REJECT_BIT;
   }

  /** 服务器 <= 1.16.4（ViaFabricPlus 翻译）：服务器仍有 S32/C0F 事务；1.17+ 服务器没有（即 1.8 版里的 "1.17+ 目标版本"）。 */
   private static boolean legacyTransactions() {
      return ProtocolUtil.targetVersion().olderThanOrEqualTo(ProtocolUtil.Version.v1_16_4);
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPost()) {
         return;
      }

      if (event.isPre()) {
  // Update 之后还会移动；发出的朝向必须对应移动后的眼睛位置，避免横向跑动时一直擦过箱边。
  // 只在朝向仍归 ChestStealer 时修正（KillAura 等后接手的不抢）；yaw 已经用于这 tick 的移动，发包时保持不变。
         if (this.aimedThisTick && this.aimPos != null && this.lastAimTick == mc.player.tickCount
            && RotationUtil.ownsRotation(this.aimRotation)) {
            this.aimAt(this.aimPos);
         }
         if (this.invManager == null) {
            this.invManager = Client.INSTANCE.getModuleManager().getModule(InvManager.class);
         }

         AbstractContainerMenu container = mc.player.containerMenu;
  // 优先标记真正发过开箱请求的箱子；按"当前最近箱子"标记时，开箱途中最近箱子变了会标错，导致同一个箱子被反复打开。
         if (container instanceof ChestMenu) {
            BlockPos opened = this.trackedWindowId == container.containerId && this.windowBlockPos != null
               ? this.windowBlockPos
               : this.requestedChestPos(container);
            if (opened != null && !openedPos.contains(opened)) {
               this.markOpenedChest(opened);
            }
         }

         int size = this.getStealableSize(container);
         if (size <= 0) {
  // 容器被服务器/他人关闭（S2E）或切到不支持的界面时，必须清掉 stealing，否则 Silent 视图和指示器会残留。
            this.lastWindowId = -1;
            this.contentsSeen = false;
            this.syncedWindowId = -1;
            this.stealing = false;
            if (this.trackedWindowId != -1) {
               this.resetClickTracking(-1);
            }

            return;
         }

         if (container.containerId != this.lastWindowId) {
            BlockPos requestedPos = this.requestedChestPos(container);
            this.lastWindowId = container.containerId;
            this.lastWaitReason = null;
            this.startTick = 0;
            this.closeTick = 0;
            this.startDelayRoll = this.humanize.get() ? wtf.moonlight.util.player.HumanDelay.reaction(this.startDelay.getValue()) : this.startDelay.getValue().longValue();
            this.closeDelayRoll = this.humanize.get() ? wtf.moonlight.util.player.HumanDelay.reaction(this.closeDelay.getValue()) : this.closeDelay.getValue().longValue();
            this.humanDelayRoll = this.rollHumanDelay();
            this.contentsSeen = false;
            this.chestOpenTime = System.currentTimeMillis();
            this.resetClickTracking(container.containerId);
  // 窗口已打开，Chest Aura 的重试计数作废。
            this.openAttemptPos = null;
            this.openAttempts = 0;
            if (container instanceof ChestMenu chest
               && requestedPos != null
               && !(this.rawTitle(chest) != null && this.rawTitle(chest).contains("container.enderchest"))) {
               this.windowBlockPos = requestedPos;
            }

  // 保留短期上下文：超时重试的回应可能在首窗关闭后才到达，自定义标题也必须能识别。
            this.debug("open window " + container.containerId + " (" + container.getClass().getSimpleName() + ", " + size + " slots"
               + (this.windowBlockPos != null ? ", at " + this.windowBlockPos : "")
               + ", mode " + this.mode.getValue() + ", screen " + (mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName()) + ")");
         }

  // 箱子在拿取途中被破坏/替换但服务器没发 S2E：之后的点击都会被服务器忽略，直接关闭，避免对着幽灵容器空等。
         if (this.windowBlockPos != null && !(mc.level.getBlockState(this.windowBlockPos).getBlock() instanceof ChestBlock)) {
            this.debug("container block at " + this.windowBlockPos + " is gone, close");
            this.windowBlockPos = null;
            this.stealing = false;
            mc.player.closeContainer();
            return;
         }

         if (!this.contentsSeen) {
            for (int i = 0; i < size; i++) {
               if (!container.getSlot(i).getItem().isEmpty()) {
                  this.contentsSeen = true;
                  break;
               }
            }
         }

         if (container instanceof ChestMenu chest) {
            this.captureSilentChestView(chest);
         }

  // 玩家手动拿起的物品归玩家处理；自动关箱会把放不下的光标物品丢到地上。
  // 但 Silent 时玩家根本拿不起东西：光标上的物品只可能是服务器重发/被拒点击留下的，
  // 以前一律当成"玩家手里的"原地等，窗口既不拿也不关，只能等 InvManager 10 秒后强关。现在当作本模块的光标放回背包。
  // Silent 时界面对象还在（ScreenMixin 只是不画它，鼠标也被锁住），玩家看不见也点不到。
         if (!container.getCarried().isEmpty() && !this.cursorFromSteal && this.silent.get()) {
            this.debug("cursor holds " + container.getCarried().getHoverName().getString() + " x" + container.getCarried().getCount()
               + " in Silent mode, treat as ours");
            this.cursorFromSteal = true;
         }

  // Normal 模式：拿起+放下同 tick 发出，服务器丢掉/拒绝了放下那一下，就把物品弹回光标（客户端预测时光标已空）。
  // 刚拿过这种物品、玩家这期间没在界面里点过，就是我们的，放回背包；否则 InvManager 和拿取都会卡在"玩家手里有东西"。
         if (!container.getCarried().isEmpty() && !this.cursorFromSteal && this.isBouncedSteal(container.getCarried())) {
            this.debug("cursor holds " + container.getCarried().getHoverName().getString() + " x" + container.getCarried().getCount()
               + " " + (System.currentTimeMillis() - this.lastStealClickTime) + "ms after our click (server bounced the place), treat as ours");
            this.cursorFromSteal = true;
         }

         if (!container.getCarried().isEmpty() && !this.cursorFromSteal) {
            this.waitReason("player holds " + container.getCarried().getHoverName().getString() + " on cursor");
            this.stealing = false;
            this.closeTick = 0;
            this.lastProgressTime = System.currentTimeMillis();
            return;
         }

  // 吃/喝/拉弓中：此时点击会被 Grim 吞掉（同 Edge 的 isHandActive 检查），暂停比点了白等确认+重发更快。
         if (this.noUsing.get() && isUsingSlowItem()) {
            this.waitReason("using " + mc.player.getUseItem().getHoverName().getString() + " (No Using)");
            this.stealing = false;
            this.closeTick = 0;
            this.lastProgressTime = System.currentTimeMillis();
            return;
         }

         if (this.startTick * 50 < this.startDelayRoll) {
            this.waitReason("start delay");
            this.startTick++;
            this.lastProgressTime = System.currentTimeMillis();
            return;
         }

         boolean tracking = this.isConfirmTracking();
         boolean verify = this.isResyncVerifying();
         this.expirePendingClicks(tracking, container);
         if (this.awaitingResync && (!tracking && !verify && !this.shiftPaced && !this.rejectPaced || System.currentTimeMillis() - this.resyncStart > this.resyncTimeout())) {
            this.debug("resync timeout, continue with client state");
            this.awaitingResync = false;
            this.rejectPaced = false;
            if (this.shiftPaced) {
               this.shiftPaced = false;
  // 从没等到过：服务器不会因 shift 点击重发（原生 1.17+），本连接不再等；等到过则只是这次点击被吞，看门狗/核对会兜底。
               if (!this.shiftResyncSeen && ++this.shiftResyncMisses >= 2) {
                  this.shiftResyncUnsupported = true;
                  this.debug("no resync after shift click, disable shift pacing for this connection");
               }
            }

            this.onResyncProbeTimeout();
         }

  // 看门狗：上一 tick 还有活要干，但容器/背包/光标内容已经很久没有任何变化。
  // 第一次先请服务器重发整窗（客户端看到的内容可能早已和服务器不一致，按它点永远没反应），再卡住才放弃剩余槽位。
         if (!this.stallGaveUp && System.currentTimeMillis() - this.lastProgressTime > this.stallTimeout()) {
            long stalled = System.currentTimeMillis() - this.lastProgressTime;
            if (!this.stallResynced && tracking) {
               this.stallResynced = true;
               this.slotNoProgress.clear();
               this.clickFingerprints.clear();
               this.requestResync(container);
               this.lastProgressTime = System.currentTimeMillis();
               this.debug("no progress for " + stalled + "ms, request resync");
            } else {
               this.stallGaveUp = true;
               this.pendingClicks.clear();
               this.pendingClickTimes.clear();
               this.awaitingResync = false;
               this.debug("no progress for " + stalled + "ms, give up remaining slots");
            }
         }

  // 光标上有物品时 mode 4 丢弃不会生效（原版 slotClick 要求光标为空），对这类槽位重试只会原地空转。
         boolean cursorBusy = !mc.player.containerMenu.getCarried().isEmpty();
  // 每 tick 重新扫描全部容器槽：他人拿走、服务器回滚、S2F 增量更新后都会自然重新识别剩余物品。
         List<Integer> slots = new ArrayList<>();
         List<Integer> unfit = new ArrayList<>();
         int locked = 0;

         for (int i = 0; i < size; i++) {
            ItemStack is = container.getSlot(i).getItem();
            if (!this.shouldSteal(is)) {
               continue;
            }

            if (this.stallGaveUp || this.isSlotLocked(i)) {
               locked++;
            } else if (this.isDropOnChest(is) ? !cursorBusy : this.canFitItem(container, size, is)) {
               slots.add(i);
            } else {
               unfit.add(i);
            }
         }

  // 先按实际保留价值排序；反向、就近和拟人顺序只影响同价值物品，不能让差装备抢占最后的空格。
         Comparator<Integer> order = (a, b) -> {
            ItemStack stackA = container.getSlot(a).getItem();
            ItemStack stackB = container.getSlot(b).getItem();
            int valueDiff = this.compareStealValue(stackA, stackB);
            if (valueDiff != 0) {
               return valueDiff;
            }

            if (this.distanceDelay.get() && this.nearestFirst.get() && this.lastStealSlot >= 0) {
               int distDiff = Double.compare(slotDistance(this.lastStealSlot, a), slotDistance(this.lastStealSlot, b));
               if (distDiff != 0) {
                  return distDiff;
               }
            }

            return this.reverse.get() ? Integer.compare(b, a) : Integer.compare(a, b);
         };

         slots.sort(order);
         unfit.sort(order);
         if (this.humanize.get() && slots.size() > 1 && wtf.moonlight.util.player.HumanDelay.chance(this.orderNoise.getValue())) {
  // 人不会每次点同一方向，但随机顺序不应让低分装备先于最终会保留的装备。
            int pick = 1 + java.util.concurrent.ThreadLocalRandom.current().nextInt(Math.min(2, slots.size() - 1));
            if (this.compareStealValue(container.getSlot(slots.get(pick)).getItem(), container.getSlot(slots.get(0)).getItem()) == 0) {
               Collections.swap(slots, 0, pick);
            }
         }

         boolean acted = false;
         if (cursorBusy && this.cursorFromSteal && !this.awaitingResync) {
  // 拿起后放下的点击被服务器丢掉（如物品经 Via 转换后 NBT 对不上被拒绝锁窗），重发后物品留在光标上：先放回背包再继续。
            this.debug("cursor still holds " + mc.player.containerMenu.getCarried().getHoverName().getString() + ", place it");
            this.placeCursor(container, size, -1);
            cursorBusy = !mc.player.containerMenu.getCarried().isEmpty();
            acted = true;
            this.stealing = true;
         } else if (!cursorBusy) {
            this.cursorFromSteal = false;
         }

         if (!this.awaitingResync && !(cursorBusy && this.cursorFromSteal)) {
  // 合并进背包已有堆叠的拿取（1.17+ 连服务端 Via 的旧服）每次都要等一次整窗重发（一个往返），等待期间不能再点。
  // 以前按价值排序遇到就停，排在后面的放空格的物品全被它挡住，Delay=0 也像有延迟。
  // 现在第一轮先把不用等的全部拿完，第二轮才做需要等重发的合并。
            List<Integer> deferred = new ArrayList<>();
  // Shift Double Click：第一下之后、第二下之前玩家不会去点别的格子。
            boolean holdForDoubleClick = false;
            if (this.collectSlot != -1) {
               long now = System.currentTimeMillis();
               if (container.containerId != this.collectWindow || cursorBusy || now - this.collectFirstTime >= 250L) {
                  this.collectSlot = -1;
               } else if (now < this.collectAt) {
                  holdForDoubleClick = true;
               } else {
                  if (this.shiftDoubleClickBurst(container, size)) {
                     acted = true;
                     this.stealing = true;
                     this.timer.reset();
                  }

                  this.collectSlot = -1;
                  holdForDoubleClick = acted;
               }
            }

            steal:
            for (int pass = holdForDoubleClick ? 2 : 0; pass < 2; pass++) {
            for (int s : pass == 0 ? slots : deferred) {
  // 同 tick 内前一次点击已改变客户端预测的背包，必须逐个重新判断，避免对放不下的物品发无效点击。
               ItemStack isx = container.getSlot(s).getItem();
               if (!this.shouldSteal(isx) || this.pendingClicks.containsValue(s)) {
                  continue;
               }

               boolean drop = this.isDropOnChest(isx);
               if (drop ? cursorBusy : !this.canFitItem(container, size, isx)) {
                  continue;
               }

               int hotbar = drop ? -1 : this.hotbarTarget(isx);
               boolean pickupPlace = !drop && hotbar == -1 && this.isPickupPlacing() && mc.player.containerMenu.getCarried().isEmpty();
  // 原生 1.17+ 服务器（shift 不被拒）：有同种物品时改用 shift，好接双击。
               boolean doubleClick = !drop && hotbar == -1 && this.shiftDoubleClick.get() && this.pacing() && !this.isShiftPacing()
                  && this.hasSameItemElsewhere(container, size, s, isx);
               if (doubleClick) {
                  pickupPlace = false;
               }

               if (pass == 0 && this.needsResyncAfterTake(container, size, s, isx, drop, hotbar, pickupPlace)) {
                  deferred.add(s);
                  continue;
               }

               if (this.pacing() && !this.timer.hasTimeElapsed(this.stealDelay(s), true)) {
                  break steal;
               }

               ItemStack firstClicked = isx.copy();
               this.debug("click slot " + s + " " + isx.getHoverName().getString() + " x" + isx.getCount()
                  + (drop ? " (drop)" : hotbar != -1 ? " -> hotbar " + (hotbar + 1) : pickupPlace ? " (pickup/place)" : ""));
               this.recordClickAttempt(s, isx);
               if (drop) {
                  InventoryUtil.windowClickNoSprint(container.containerId, s, 1, 4);
               } else if (hotbar != -1) {
  // 目标快捷栏槽为空：原版 mode 2 直接把整组移过去，与玩家按数字键相同。
                  InventoryUtil.windowClickNoSprint(container.containerId, s, hotbar, 2);
               } else if (pickupPlace) {
                  this.pickupPlace(container, size, s);
               } else {
                  InventoryUtil.windowClickNoSprint(container.containerId, s, 0, 1);
               }

               if (!pickupPlace) {
                  this.trackClick(container, s);
               }

               acted = true;
               this.stealing = true;
               this.onStealClick(s);
               if (this.silentChestView.get()) {
                  this.clickedChestSlots.put(s, System.currentTimeMillis());
               }

               if (doubleClick) {
                  long now = System.currentTimeMillis();
                  float lo = Math.min(this.doubleClickMin.getValue(), this.doubleClickMax.getValue());
                  float hi = Math.max(this.doubleClickMin.getValue(), this.doubleClickMax.getValue());
                  this.collectSlot = s;
                  this.collectWindow = container.containerId;
                  this.collectStack = firstClicked;
                  this.collectFirstTime = now;
                  this.collectAt = now + Math.round(lo + Math.random() * (hi - lo));
                  break steal;
               }

               if (!drop && hotbar == -1 && !pickupPlace && this.isShiftPacing()) {
                  this.shiftPaced = true;
                  this.awaitingResync = true;
                  this.resyncStart = System.currentTimeMillis();
                  break steal;
               }

  // pickupPlace 合并进已有堆叠后在等重发（见 placeCursorClicks）。
               if (this.awaitingResync) {
                  break steal;
               }

               if (this.pacing()) {
                  break steal;
               }
            }
            }

  // 1.17+ 没有点击确认：ViaBackwards 告诉服务器"这次点击没改任何槽"，点击被服务器/反作弊悄悄吞掉时
  // 服务器以为双方一致、不会发任何纠正，客户端预测拿到的就成了假物品。
  // 核对只在这两种"重发才有意义"的场合做：① 还有想要但放不下的物品（重发回来才能补拿）；
  // ② 即将丢背包物品腾位置（丢弃不可逆，不能基于可能被回滚的预测）。
  // 整箱拿完就直接关：探测点击本身会被服务端 Via 拒绝，还要再等一次整窗重发，
  // 实测日志里每个箱子 open→close 的 99ms 全是这一段空等。
            if (!acted
               && !this.hasStealableSlot(container, size)
               && !unfit.isEmpty()
               && verify
               && this.unverifiedClicks > 0
               && !this.awaitingResync
               && mc.player.containerMenu.getCarried().isEmpty()) {
               this.debug("verify " + this.unverifiedClicks + " clicks before make room, request resync");
               this.requestResync(container);
               this.resyncProbe = false;
               acted = true;
            }

  // 背包满且还有想要的物品放不下：先等所有点击被确认（丢弃不可逆，不能基于可能被回滚的预测），再丢一组垃圾腾位置。
            if (!acted
               && slots.isEmpty()
               && !unfit.isEmpty()
               && this.makeRoom.get()
               && !cursorBusy
               && this.pendingClicks.isEmpty()
               && this.unverifiedClicks == 0
               && !this.isTrash(container.getSlot(unfit.get(0)).getItem())
               && (!this.pacing() || this.timer.hasTimeElapsed(this.delay.getValue().longValue()))) {
               int trash = this.findTrashSlot(container, size);
               if (trash != -1) {
                  this.debug("make room: drop " + container.getSlot(trash).getItem().getHoverName().getString() + " for " + container.getSlot(unfit.get(0)).getItem().getHoverName().getString());
                  this.recordClickAttempt(trash, container.getSlot(trash).getItem());
                  InventoryUtil.windowClickNoSprint(container.containerId, trash, 1, 4);
                  this.trackClick(container, trash);
                  this.timer.reset();
                  acted = true;
                  this.stealing = true;
               }
            }
         }

  // 签名在本 tick 点击之后计算（含客户端预测），任何真实变化（拿到、被回滚、他人拿走、S30/S2F）都算进展。
         long signature = this.progressSignature(container);
         boolean pendingWork = acted || !slots.isEmpty() || this.awaitingResync || !this.pendingClicks.isEmpty();
         if (signature != this.progressSignature || !pendingWork) {
            this.progressSignature = signature;
            this.lastProgressTime = System.currentTimeMillis();
         }

         if (acted || !slots.isEmpty()) {
            this.lastWaitReason = null;
            this.closeTick = 0;
            return;
         }

         boolean contentsSynced = this.contentsSeen
            || this.syncedWindowId == container.containerId
            || System.currentTimeMillis() - this.chestOpenTime >= this.emptyChestTimeout();
  // 还有未确认/被拒绝等待重发的点击时不关：服务器回滚后物品会回到箱子里，下一 tick 重新拿取。
  // 核对只在"还有放不下的物品 / 要腾背包位置"时发起，整箱拿完的箱子不会发，因此这里也不会有多余的往返等待。
         boolean waitingServer = this.awaitingResync || tracking && !this.pendingClicks.isEmpty();
         if (!contentsSynced) {
            this.waitReason("contents not received yet");
            return;
         }

         if (this.closeTick < this.closeDelayRoll / 50.0F) {
            this.closeTick++;
         } else if (waitingServer || !container.getCarried().isEmpty()) {
            this.waitReason(waitingServer
               ? "server (" + (this.awaitingResync ? "resync" : this.pendingClicks.size() + " unconfirmed clicks") + ") before close"
               : "cursor " + container.getCarried().getHoverName().getString() + " before close");
         } else {
            this.debug("close window " + container.containerId + ", left:" + this.leftoverSummary(container, size));

            this.stealing = false;
            mc.player.closeContainer();
            this.closeTick = 0;
            this.startTick = 0;
         }
      }
   }

  /** 按客户端当前（含本 tick 点击预测）内容，容器里是否还有本模块会去拿的槽。 */
   private boolean hasStealableSlot(AbstractContainerMenu container, int size) {
      boolean cursorBusy = !mc.player.containerMenu.getCarried().isEmpty();
      for (int i = 0; i < size; i++) {
         ItemStack stack = container.getSlot(i).getItem();
         if (this.shouldSteal(stack)
            && !this.stallGaveUp
            && !this.isSlotLocked(i)
            && (this.isDropOnChest(stack) ? !cursorBusy : this.canFitItem(container, size, stack))) {
            return true;
         }
      }

      return false;
   }

   public final class SilentMode {
      public boolean get() {
         return ChestStealer.this.mode.is("Silent");
      }

      public void set(boolean silent) {
         ChestStealer.this.mode.setValue(silent ? "Silent" : "Normal");
      }
   }

  /** 一次只拿一格、按间隔等待（Delay > 0 或 Distance Delay 开着）。 */
   private boolean isBouncedSteal(ItemStack carried) {
      long now = System.currentTimeMillis();
      return this.lastStealClickTime > 0L
         && this.stolenItems.contains(carried.getItem())
         && now - this.lastStealClickTime <= Math.max(2000L, this.confirmTimeout() * 2L)
         && this.lastUserContainerClick < this.lastStealClickTime;
   }

  /** ContainerModuleControls：玩家在容器界面按下鼠标。 */
   public void onUserContainerClick() {
      this.lastUserContainerClick = System.currentTimeMillis();
   }

   private boolean pacing() {
      return this.delay.getValue() != 0.0F || this.distanceDelay.get() || this.humanize.get();
   }

  /** 下一次点击的基础间隔：Delay（Humanize 时按 ±Delay Jitter 正态抖动，偶尔加一段停顿）。 */
   private long rollHumanDelay() {
      float base = this.delay.getValue();
      if (!this.humanize.get()) {
         return (long)base;
      }

      return wtf.moonlight.util.player.HumanDelay.around(base, this.delayJitter.getValue())
         + wtf.moonlight.util.player.HumanDelay.pause(this.pauseChance.getValue(), this.pauseTime.getLow(), this.pauseTime.getHigh());
   }

  /** 下一次点击 slot 前要等的毫秒数：Delay + 距离 × 本轮掷出的每格毫秒（可为负，结果不小于 0）。 */
   private long stealDelay(int slot) {
      long base = this.humanDelayRoll;
      if (!this.distanceDelay.get() || this.lastStealSlot < 0) {
         return base;
      }

      return Math.max(0L, Math.round(base + slotDistance(this.lastStealSlot, slot) * this.distanceRoll));
   }

   private void onStealClick(int slot) {
      this.lastStealSlot = slot;
      this.humanDelayRoll = this.rollHumanDelay();
      float lo = Math.min(this.distanceMin.getValue(), this.distanceMax.getValue());
      float hi = Math.max(this.distanceMin.getValue(), this.distanceMax.getValue());
      this.distanceRoll = lo + Math.random() * (hi - lo);
   }

  /** 箱子界面每行 9 格，按格子中心的直线距离算。 */
   private static double slotDistance(int a, int b) {
      int dx = a % 9 - b % 9;
      int dy = a / 9 - b / 9;
      return Math.sqrt(dx * dx + dy * dy);
   }

   private boolean hasSameItemElsewhere(AbstractContainerMenu container, int size, int slot, ItemStack stack) {
      for (int i = 0; i < size; i++) {
         ItemStack other = container.getSlot(i).getItem();
         if (i != slot && !other.isEmpty() && ItemStack.isSameItemSameComponents(other, stack) && this.shouldSteal(other) && !this.isSlotLocked(i)) {
            return true;
         }
      }

      return false;
   }

  /**
  * 原版 AbstractContainerScreen 的 shift + 双击：第二下按下时对同一格再 shift 一次，松开时对容器里所有
  * 同物品同组件的格子各 shift 一次（canItemQuickReplace(..., true)），同一帧连发。返回是否发了点击。
  */
   private boolean shiftDoubleClickBurst(AbstractContainerMenu container, int size) {
      int first = this.collectSlot;
      List<Integer> targets = new ArrayList<>();
      for (int i = 0; i < size; i++) {
         ItemStack other = container.getSlot(i).getItem();
         if (i != first && !other.isEmpty() && ItemStack.isSameItemSameComponents(other, this.collectStack)
            && this.shouldSteal(other) && !this.isSlotLocked(i) && !this.pendingClicks.containsValue(i)) {
            targets.add(i);
         }
      }

      if (targets.isEmpty()) {
         return false;
      }

      this.debug("shift double click slot " + first + " " + this.collectStack.getHoverName().getString() + ", collect " + targets.size() + " slots");
      InventoryUtil.runNoSprint(() -> {
         ItemStack again = container.getSlot(first).getItem();
         boolean takeAgain = this.shouldSteal(again)
            && !this.isSlotLocked(first)
            && !this.pendingClicks.containsValue(first)
            && ItemStack.isSameItemSameComponents(again, this.collectStack)
            && this.canFitItem(container, size, again);
         if (takeAgain) {
            this.recordClickAttempt(first, again);
         }

  // 空槽的第二下保留原版双击节奏；有物品时仍须重新检查，避免首下之后已经达到保留上限。
         if (again.isEmpty() || takeAgain) {
            InventoryUtil.click(container.containerId, first, 0, ContainerInput.QUICK_MOVE);
         }
         if (takeAgain) {
            this.trackClick(container, first);
         }

         long now = System.currentTimeMillis();
         for (int i : targets) {
            ItemStack item = container.getSlot(i).getItem();
  // 每一下都会改变预测背包：不能沿用 targets 快照里的旧决定，否则双击会绕过水桶/组数上限。
            if (!this.shouldSteal(item) || !this.canFitItem(container, size, item)
               || this.isSlotLocked(i) || this.pendingClicks.containsValue(i)
               || !ItemStack.isSameItemSameComponents(item, this.collectStack)) {
               continue;
            }

            this.recordClickAttempt(i, item);
            InventoryUtil.click(container.containerId, i, 0, ContainerInput.QUICK_MOVE);
            this.trackClick(container, i);
            this.lastStealSlot = i;
            if (this.silentChestView.get()) {
               this.clickedChestSlots.put(i, now);
            }
         }
      });
      this.onStealClick(this.lastStealSlot);
      return true;
   }

   private void trackClick(AbstractContainerMenu container, int slot) {
      this.lastStealClickTime = System.currentTimeMillis();
      if (this.isResyncVerifying()) {
         this.unverifiedClicks++;
      }

      if (this.isConfirmTracking()) {
  // 1.8 Container.transactionID：ViaFabricPlus 发 1.16 点击包时自增的 actionNumber。
         short action = ProtocolUtil.actionId(container);
         this.pendingClicks.put(action, slot);
         this.pendingClickTimes.put(action, System.currentTimeMillis());
      }
   }

   private void expirePendingClicks(boolean tracking, AbstractContainerMenu container) {
      if (this.pendingClicks.isEmpty()) {
         return;
      }

      if (!tracking) {
         this.pendingClicks.clear();
         this.pendingClickTimes.clear();
         return;
      }

      long timeout = this.confirmTimeout();
      long now = System.currentTimeMillis();
      boolean expired = false;
      List<Integer> expiredSlots = new ArrayList<>();
      Iterator<Map.Entry<Short, Long>> iterator = this.pendingClickTimes.entrySet().iterator();

      while (iterator.hasNext()) {
         Map.Entry<Short, Long> entry = iterator.next();
         if (now - entry.getValue() > timeout) {
            Integer slot = this.pendingClicks.remove(entry.getKey());
            if (slot != null) {
               expiredSlots.add(slot);
            }

            iterator.remove();
            expired = true;
         }
      }

      if (expired && !this.acceptedConfirmVisible()) {
  // ViaVersion 把被接受的 S32 丢掉了，只有被拒绝的会到：一个往返内没被拒绝 = 已接受（或被反作弊吞掉，
  // 那种情况由拿完后的整窗重发核对兜底，见 isResyncVerifying）。
         this.debug("no reject within " + timeout + "ms on slots " + expiredSlots + ", treat as accepted");
      } else if (expired) {
  // 等不到确认多半是点击被反作弊直接吞了（Grim 疾跑中点击）：服务器根本没执行，物品还在箱子里，客户端却以为拿走了。
  // 以前按客户端预测继续，关箱时留下"看着拿完了其实没拿"的物品。现在请服务器重发整窗内容，按真实内容重拿；
  // 被吞的槽计一次拒绝，同一槽累计 MAX_SLOT_REJECTS 次后跳过，不会无限重试。
         for (int slot : expiredSlots) {
            this.slotRejects.merge(slot, 1, Integer::sum);
            this.clickFingerprints.remove(slot);
         }

         this.debug("click confirm timeout (" + timeout + "ms) on slots " + expiredSlots + ", request resync");
         this.requestResync(container);
      }
   }

  /** 清掉在途点击，向服务器请求整窗重发（S32(false) + S30），重发到达或超时前不再点击。 */
   private void requestResync(AbstractContainerMenu container) {
      this.pendingClicks.clear();
      this.pendingClickTimes.clear();
      this.resyncAction = sendResyncClick(container);
      if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_17)) {
  // 1.17.1+：ViaBackwards 每个点击都取走记下的 stateId，紧跟的第二个点击带 stateId=0，与服务器不符 → 服务器重发整窗（S30）。
  // 1.8 服务器（服务端 Via）上第一个就会被拒绝并重发整窗，第二个无害。
  // 1.21 原生客户端：sendResyncClick 本身就带着错误的 stateId，一次就够，不再发第二个。
      }

      this.unverifiedClicks = 0;
      this.resyncProbe = true;
      this.awaitingResync = true;
      this.resyncStart = System.currentTimeMillis();
   }

  /**
  * 点无操作槽 -1，却声称拿着一根木棍；不能用 -999，它会把服务器光标上的物品丢出去。
  * 服务器比对不一致 -> 重发整窗。返回这次点击的 actionNumber（只有 <= 1.16.4 服务器有）。
  * <= 1.16.4：直接写 1.16 点击包（ViaFabricPlus 自己翻译点击时 slot -999 总是写空物品，起不到作用），被拒绝的 S32 经 Via 变成 Ping 回来。
  * 1.17+：stateId 写成 -1（合法值是 0..32767），服务器发现不一致就整窗重发；服务端 Via 转给 1.8 服务器时光标木棍对不上同样被拒绝重发。
  */
   public static short sendResyncClick(AbstractContainerMenu container) {
      short[] action = {0};
      InventoryUtil.runNoSprint(() -> {
         ItemStack stick = new ItemStack(Items.STICK);
         try {
  // <= 1.21.4 (ViaFabricPlus): written straight into the older protocol, see ProtocolUtil.sendLegacyResyncClick
            if (!ProtocolUtil.sendLegacyResyncClick(container, stick, action)) {
               PacketUtils.sendPacket(new ServerboundContainerClickPacket(
                  container.containerId, -1, (short)-1, (byte)0, ContainerInput.PICKUP, new Int2ObjectOpenHashMap<>(),
                  HashedStack.create(stick, mc.getConnection().decoratedHashOpsGenenerator())
               ));
            }
         } catch (Exception ignored) {
  // 连接已断开 / 非 ViaFabricPlus 连接：放弃这次请求，调用方的超时会兜底
         }
      });
      return action[0];
   }

  /** 1.8 客户端每次点击都能收到 S32(true)；1.21 经 ViaVersion 时被接受的 S32 被丢弃，只能看到拒绝。 */
   private boolean acceptedConfirmVisible() {
      return false;
   }

  /** 重发探测也没有回应：服务器/代理确实不回 S32。连续两次才判定，避免一次延迟尖峰就把确认等待永久关掉。 */
   private void onResyncProbeTimeout() {
      if (this.resyncProbe && !this.confirmSeen && ++this.unconfirmedExpiries >= 2) {
         this.confirmUnsupported = true;
         this.debug("no S32 confirm received, disable confirm waiting for this connection");
      }

      this.resyncProbe = false;
   }

   private long resyncTimeout() {
      return Math.max(500L, this.confirmTimeout());
   }

  /** 正在吃/喝/拉弓（持续使用物品；剑格挡不算，避免 AutoBlock 期间永远暂停）。 */
   private static boolean isUsingSlowItem() {
      if (mc.player == null || !mc.player.isUsingItem()) {
         return false;
      }

      ItemStack use = mc.player.getUseItem();
      if (use.isEmpty()) {
         return false;
      }

      Item item = use.getItem();
      return InventoryUtil.isFood(use) || InventoryUtil.isPotion(use) || item instanceof BowItem;
   }

   private int tabPing() {
      if (mc.getConnection() == null || mc.player == null) {
         return 0;
      }

      PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
      return info == null ? 0 : Math.max(0, info.getLatency());
   }

  /** tab 延迟和实测 S32 往返取大者：tab 延迟更新慢，实测值能反映当前的网络波动。 */
   private long effectiveLatency() {
      return Math.max(this.tabPing(), this.measuredRtt);
   }

  /** 点击确认（S32）等待上限：正常一个往返内必到；等太久基本是点击被吞，尽快进重发恢复，别在原地干等。 */
   private long confirmTimeout() {
      return Math.max(300L, Math.min(2000L, this.effectiveLatency() * 2L + 200L));
   }

  /** 箱子打开后一直没收到内容（S30）时，多久把它当作空箱子关闭。 */
   private long emptyChestTimeout() {
      return Math.max(600L, Math.min(2000L, this.effectiveLatency() * 2L + 300L));
   }

   private long openResponseLatency() {
      long sent = this.firstOpenRequestTime > 0L ? this.firstOpenRequestTime : this.lastOpenRequestTime;
      return Math.max(0L, System.currentTimeMillis() - sent);
   }

   private void recordOpenLatency(long rtt) {
      long sample = Math.max(0L, rtt);
      this.measuredOpenRtt = this.measuredOpenRtt < 0L || sample < this.measuredOpenRtt
         ? sample : (this.measuredOpenRtt * 3L + sample) / 4L;
   }

   private long openLatency() {
      return Math.max(this.tabPing(), this.measuredOpenRtt);
   }

  /** 无回应时才重试；正常网络半秒即可重试，高延迟仍给在途窗口留出往返余量。 */
   private long openRetryInterval() {
      return Math.max(500L, Math.min(10000L, this.openLatency() * 2L + 250L));
   }

  /** 远处首包没打开、玩家已明显走近时，不继续空等原地重试的完整间隔。 */
   private long openRetryDelay() {
      long interval = this.openRetryInterval();
      if (mc.player == null || this.lastOpenRequestPos == null || this.lastOpenRequestEyes == null) return interval;
      Vec3 center = Vec3.atCenterOf(this.lastOpenRequestPos);
      double closer = this.lastOpenRequestEyes.distanceTo(center) - mc.player.getEyePosition(1.0F).distanceTo(center);
      return closer >= 0.75 ? Math.min(interval, Math.max(250L, this.openLatency() + 100L)) : interval;
   }

  /** 看门狗阈值：远大于单次点击确认/重发等待，正常拿取（每次点击都会改变签名）不会触发。 */
   private long stallTimeout() {
      return Math.max(3000L, this.confirmTimeout() * 2L + this.delay.getValue().longValue() * 3L);
   }

   private void recordClickAttempt(int slot, ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         this.stolenItems.add(stack.getItem());
      }

      long fingerprint = this.fingerprint(stack);
      Long previous = this.clickFingerprints.put(slot, fingerprint);
      if (previous != null && previous == fingerprint) {
         int count = this.slotNoProgress.merge(slot, 1, Integer::sum);
         this.debug("slot " + slot + " unchanged since last click (" + count + "/" + MAX_SLOT_NO_PROGRESS + ")");
      } else {
         this.slotNoProgress.remove(slot);
      }
   }

   private boolean isSlotLocked(int slot) {
      return this.slotRejects.getOrDefault(slot, 0) >= MAX_SLOT_REJECTS || this.slotNoProgress.getOrDefault(slot, 0) >= MAX_SLOT_NO_PROGRESS;
   }

   private long fingerprint(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return 0L;
      }

      long hash = Item.getId(stack.getItem());
      hash = hash * 31L + stack.getDamageValue();
      hash = hash * 31L + stack.getCount();
  // 1.8 NBT 标签 -> 1.21 数据组件补丁
      return hash * 31L + (stack.getComponentsPatch().isEmpty() ? 0 : stack.getComponentsPatch().hashCode());
   }

   private long progressSignature(AbstractContainerMenu container) {
      long signature = this.fingerprint(mc.player.containerMenu.getCarried());

      for (Slot slot : container.slots) {
         signature = signature * 31L + this.fingerprint(slot.getItem());
      }

      return signature;
   }

   private boolean isConfirmTracking() {
  // 1.17+ 目标版本没有点击确认；InvMove 扣住点击包时确认要等关箱子后才会到，等待会死锁。
  // <= 1.16.4（ViaFabricPlus）：只能看到被拒绝的 S32，在途点击等一个往返看有没有被拒绝。
      return this.waitConfirm.get()
         && !this.confirmUnsupported
         && legacyTransactions()
         && InvMove.InvPacketList.isEmpty();
   }

  /** 1.17+ 目标版本：没有 S32，改为拿完后整窗重发核对（Wait Confirm 开着、InvMove 没扣住点击包时）。 */
   private boolean isResyncVerifying() {
  // <= 1.16.4 也要核对：被接受的 S32 被 ViaVersion 丢掉，被反作弊吞掉的点击和被接受的点击看起来一样。
      return this.waitConfirm.get()
         && (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_17) || !this.acceptedConfirmVisible())
         && InvMove.InvPacketList.isEmpty();
   }

  /**
  * 1.17+ 目标版本连低版本服务器（服务端 Via）：Via 把 shift 点击（mode 1）的点击物品写成空，1.8 服务器比对必然不一致，
  * 点击照常执行，但回 S32(false) 锁住窗口并重发整窗（S30），直到 Ping/Pong 换回的确认到达前后续点击全被丢弃。
  * 所以每次 shift 拿取后等 S30 到达再点下一个：S30 到达时 Pong 已发出，之后的点击一定排在它后面。
  */
   private boolean isShiftPacing() {
      return !this.shiftResyncUnsupported
         && ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_17)
         && InvMove.InvPacketList.isEmpty();
   }

  /**
  * 1.17+ 目标版本：普通物品用"左键拿起 + 左键放进背包"代替 shift 点击。这两种点击经 Via 转换后携带的物品与
  * 1.8 服务器算出的结果一致，不会被拒绝锁窗，可以和 1.8 原生客户端一样连点；shift 点击只在光标被占用时作为后备（见 isShiftPacing）。
  */
   private boolean isPickupPlacing() {
      return (this.clickMode.is("Pickup") || this.clickMode.is("Auto") && !this.shiftIsFree())
         && ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_17)
         && InvMove.InvPacketList.isEmpty();
   }

  /** Auto：shift 不会比 Pickup 慢（服务器不拒绝 shift，或下一次点击本来就要等超过一个往返）。 */
   private boolean shiftIsFree() {
      return !this.isShiftPacing() || this.pacing() && this.humanDelayRoll >= this.effectiveLatency() + 30L;
   }

  /** 这次拿取之后要等服务器整窗重发才能点下一个：shift 点击被 Via 拒绝，或拿起后放下要合并进背包已有堆叠（见 placeCursorClicks）。 */
   private boolean needsResyncAfterTake(AbstractContainerMenu container, int size, int slot, ItemStack stack, boolean drop, int hotbar, boolean pickupPlace) {
      if (drop || hotbar != -1 || !this.isShiftPacing()) {
         return false;
      }

      if (!pickupPlace) {
         return true;
      }

      if (ProtocolUtil.canSendLegacyCarriedClick()) {
         return false;
      }

      int target = this.placeTarget(container, size, stack, slot);
      return target != -1 && target != slot && container.getSlot(target).hasItem();
   }

  /**
  * 左键单击（拿起 / 放下 / 合并），点击包按 legacy（1.8 客户端经 ViaMCP/ViaBackwards）的写法发：携带物品 = 点击前该槽的物品。
  * 原版 1.17+ 包写的是点击后的光标，服务端 Via 把它当成 1.8 的"点击物品"去比对，合并进已有堆叠时必然对不上，
  * 1.8 服务器拒绝并锁窗一个往返（之前每个合并都要等一次重发，Delay=0 也很慢）。legacy 写法比对一致，可以连点。
  * 只在 1.17 – 1.21.4 目标版本（ViaFabricPlus 能直接写 1.21.4 包）时这样发，否则走原版。
  */
   private void pickupClick(AbstractContainerMenu container, int slot) {
      if (!ProtocolUtil.canSendLegacyCarriedClick() || mc.player.containerMenu != container) {
         InventoryUtil.click(container.containerId, slot, 0, ContainerInput.PICKUP);
         return;
      }

      int count = container.slots.size();
      List<ItemStack> before = new ArrayList<>(count);
      ItemStack cursorBefore = container.getCarried().copy();
      for (Slot s : container.slots) {
         before.add(s.getItem().copy());
      }

      ItemStack clicked = slot >= 0 && slot < count ? before.get(slot).copy() : ItemStack.EMPTY;
      container.clicked(slot, 0, ContainerInput.PICKUP, mc.player);
      Map<Integer, ItemStack> changed = new java.util.LinkedHashMap<>();
      for (int i = 0; i < count; i++) {
         ItemStack after = container.getSlot(i).getItem();
         if (!ItemStack.matches(before.get(i), after)) {
            changed.put(i, after.copy());
         }
      }

      if (ProtocolUtil.sendLegacyCarriedClick(container.containerId, container.getStateId(), slot, 0, 0, changed, clicked)) {
         wtf.moonlight.component.BadPacketsComponent.markInventory();
         return;
      }

  // 写不了 legacy 包：撤销本地预测，交给原版 handleContainerInput（ViaFabricPlus 会按它自己的格式发）。
  // 不能自己拼原版点击包补发：ViaFabricPlus 会直接丢掉手搓的 1.21.5+ 点击包，物品就成了假的。
      this.debug("legacy click on slot " + slot + " could not be sent, use vanilla click");
      for (int i = 0; i < count; i++) {
         container.getSlot(i).set(before.get(i));
      }
      container.setCarried(cursorBefore);
      InventoryUtil.click(container.containerId, slot, 0, ContainerInput.PICKUP);
   }

  /** 拿起容器槽 slot 的整组物品，再按 shift 点击的规则放进背包；放不完的放回原槽。 */
   private void pickupPlace(AbstractContainerMenu container, int size, int slot) {
      InventoryUtil.runNoSprint(() -> {
         this.pickupClick(container, slot);
         this.trackClick(container, slot);
         this.cursorFromSteal = !mc.player.containerMenu.getCarried().isEmpty();
         this.placeCursorClicks(container, size, slot);
      });
   }

   private void placeCursor(AbstractContainerMenu container, int size, int fallbackSlot) {
      InventoryUtil.runNoSprint(() -> this.placeCursorClicks(container, size, fallbackSlot));
   }

   private void placeCursorClicks(AbstractContainerMenu container, int size, int fallbackSlot) {
      for (int guard = 0; guard < 40; guard++) {
         ItemStack cursor = mc.player.containerMenu.getCarried();
         if (cursor.isEmpty()) {
            this.cursorFromSteal = false;
            return;
         }

  // 与原版 shift 点击同序：先填同类未满堆，再放空格。1.17+ 连服务端 Via 的旧服时合并会被拒绝锁窗，下面等一次重发。
         int target = this.placeTarget(container, size, cursor, fallbackSlot);
         if (target == -1) {
            this.debug("no slot for cursor " + cursor.getHoverName().getString() + " x" + cursor.getCount());
            return;
         }

         int before = cursor.getCount();
         String name = cursor.getHoverName().getString();
         boolean merge = container.getSlot(target).hasItem();
         int had = container.getSlot(target).getItem().getCount();
         this.pickupClick(container, target);
         this.trackClick(container, target);
         this.debug("place " + name + " x" + before + " -> slot " + target + (merge ? " (merge into x" + had + ")" : " (empty)"));
         if (merge && this.isShiftPacing() && !ProtocolUtil.canSendLegacyCarriedClick()) {
  // 合并进已有堆叠：服务端 Via 写的点击物品（点击后的光标）与 <= 1.16 服务器算出的原堆叠不同，必定被拒绝锁窗。
  // 点击本身已执行；等 S30 到了（Pong 已发出）再点下一个，否则这之后的点击全被丢弃变成假物品。
            this.debug("merged into slot " + target + ", wait for server resync before next click");
            this.shiftPaced = true;
            this.awaitingResync = true;
            this.resyncStart = System.currentTimeMillis();
            return;
         }

         ItemStack after = mc.player.containerMenu.getCarried();
         if (!after.isEmpty() && after.getCount() == before) {
  // 目标槽没收下（客户端预测与预期不符），别在同一 tick 里反复点。
            return;
         }
      }
   }

  /**
  * 光标物品的放置位置，与 ChestMenu/Hopper/Dispenser.transferStackInSlot（mergeItemStack 倒序）一致：
  * 先从后往前找能合并的同类未满堆，再从后往前找空槽；背包都放不下时放回 fallbackSlot，再不行找容器里的空槽。
  */
   private int placeTarget(AbstractContainerMenu container, int size, ItemStack cursor, int fallbackSlot) {
      int total = container.slots.size();
  // 能一整个吃下的同类半堆优先于空格，即使 preferEmpty：放到空格里会多占一个槽，同一物品散成两组，
  // 关箱后没有任何机会再合并（InvManager 的 Stack Merge 只在 OpenInv 模式跑，Basic 模式是死代码），
  // 用户看到的就是"拿进来的物品不会堆叠"。只在"整组都放得下"时这么做：放不下的合并会留下光标余量，
  // 反而要比放空格多一次点击。preferEmpty 原本要躲的是合并被拒后等一次重发（见 placeCursorClicks），
  // 那条路本来就写好了，只是被这里绕开从来没走到。
      int absorb = this.absorbTarget(container, size, cursor);
      if (absorb != -1) {
         return absorb;
      }

  // 不再"优先空格"：原版 shift 点击（mergeItemStack）先把同类未满堆填满，剩下的才放空格。
  // 跳过半堆直接放空格时，比如 15 颗珍珠 + 箱子里 3 颗，会变成 15 + 3 两堆而不是 16 + 2，
  // 背包里就一直留着没填满的同类堆。合并被服务端 Via 拒绝那次往返由 placeCursorClicks 等重发处理，
  // 光标剩下的余量下一 tick 由 "cursor still holds" 分支放好。
      if (cursor.isStackable()) {
         for (int i = total - 1; i >= size; i--) {
            Slot slot = container.getSlot(i);
            ItemStack stack = slot.getItem();
            if (slot.container == mc.player.getInventory()
               && !stack.isEmpty()
               && stack.getItem() == cursor.getItem()
               && stack.getDamageValue() == cursor.getDamageValue()
               && ItemStack.isSameItemSameComponents(stack, cursor)
               && stack.getCount() < Math.min(cursor.getMaxStackSize(), slot.getMaxStackSize(cursor))) {
               return i;
            }
         }
      }

      int empty = this.emptyInventorySlot(container, size, cursor);
      if (empty != -1) {
         return empty;
      }

      if (fallbackSlot >= 0 && fallbackSlot < size && !container.getSlot(fallbackSlot).hasItem()) {
         return fallbackSlot;
      }

      for (int i = 0; i < size; i++) {
         Slot slot = container.getSlot(i);
         if (!slot.hasItem() && slot.mayPlace(cursor)) {
            return i;
         }
      }

      return -1;
   }

  /**
  * 玩家背包里能整个吃下这组物品的同类未满堆（从后往前，与 mergeItemStack 一致）。
  * 只返回"整组放得下"的槽：放不下的合并会剩光标，要多一次点击，不如直接放空格。
  */
   private int absorbTarget(AbstractContainerMenu container, int size, ItemStack cursor) {
      if (!cursor.isStackable()) {
         return -1;
      }

      int total = container.slots.size();
      for (int i = total - 1; i >= size; i--) {
         Slot slot = container.getSlot(i);
         if (slot.container != mc.player.getInventory() || !slot.mayPlace(cursor)) {
            continue;
         }

         ItemStack stack = slot.getItem();
         if (stack.isEmpty() || stack.getItem() != cursor.getItem()) {
            continue;
         }

         int max = Math.min(cursor.getMaxStackSize(), slot.getMaxStackSize(cursor));
         if (stack.getCount() + cursor.getCount() <= max && ItemStack.isSameItemSameComponents(stack, cursor)) {
            return i;
         }
      }

      return -1;
   }

   private int emptyInventorySlot(AbstractContainerMenu container, int size, ItemStack cursor) {      for (int i = container.slots.size() - 1; i >= size; i--) {
         Slot slot = container.getSlot(i);
         if (slot.container == mc.player.getInventory() && !slot.hasItem() && slot.mayPlace(cursor)) {
            return i;
         }
      }

      return -1;
   }

   public void onConfirmTransaction(int windowId, short action, boolean accepted) {
      if (windowId != this.trackedWindowId) {
         return;
      }

      if (action == this.resyncAction) {
  // 重发请求的回应：服务器在线、会回确认（之前的超时是点击被吞，不是不支持 S32）；S30 随后到，由 markContentsSynced 结束等待。
         this.resyncAction = Short.MIN_VALUE;
         this.resyncProbe = false;
         this.confirmSeen = true;
         this.unconfirmedExpiries = 0;
         if (accepted) {
  // 服务器内容恰好与"拿着木棍"一致不可能发生；被接受说明请求没起作用，别干等。
            this.awaitingResync = false;
         }

         return;
      }

      Integer slot = this.pendingClicks.remove(action);
      Long sentAt = this.pendingClickTimes.remove(action);
      if (slot == null) {
         return;
      }

  // 服务器按顺序处理点击：比这个 action 更早、却还没收到 S32 的点击不会再有回应（被拒绝后服务器静默丢弃），
  // 继续等只会卡到超时才关箱。
      Iterator<Map.Entry<Short, Integer>> older = this.pendingClicks.entrySet().iterator();
      while (older.hasNext()) {
         short pending = older.next().getKey();
         if ((short)(pending - action) < 0) {
            older.remove();
            this.pendingClickTimes.remove(pending);
         }
      }

      if (sentAt != null) {
         long rtt = System.currentTimeMillis() - sentAt;
         this.measuredRtt = this.measuredRtt < 0L ? rtt : (this.measuredRtt * 3L + rtt) / 4L;
      }

      this.confirmSeen = true;
      this.unconfirmedExpiries = 0;
      if (!accepted) {
  // 服务器拒绝后会忽略后续点击直到收到 C0F，并用 S30 重发整窗内容：在途点击全部作废，等重发后按真实内容重拿。
         int rejects = this.slotRejects.merge(slot, 1, Integer::sum);
  // 拒绝已由 slotRejects 计数，重发后的再次点击不再算一次"无进展"，避免同一原因被计两次而提前锁槽。
         this.clickFingerprints.remove(slot);
         this.pendingClicks.clear();
         this.pendingClickTimes.clear();
         this.awaitingResync = true;
         this.resyncStart = System.currentTimeMillis();
         this.debug("click on slot " + slot + " rejected (" + rejects + "/" + MAX_SLOT_REJECTS + "), waiting resync");
      }
   }

  /**
  * 1.17+ 目标版本收到服务端 Via 的拒绝 Ping：服务器已执行被拒绝的那次点击，但锁住窗口直到我们的 Pong 到达，
  * 期间的点击全被丢弃；它紧接着发 S30 重发整窗。停下来等这个 S30，按真实内容继续拿，别带着预测的假物品关箱。
  */
   private void onViaReject(int windowId) {
      if (windowId != this.trackedWindowId || mc.player == null || mc.player.containerMenu.containerId != windowId) {
         return;
      }

      this.pendingClicks.clear();
      this.pendingClickTimes.clear();
      this.unverifiedClicks = 0;
      this.resyncProbe = false;
      this.confirmSeen = true;
      this.rejectPaced = true;
      this.awaitingResync = true;
      this.resyncStart = System.currentTimeMillis();
      this.debug("server rejected a click (server-side Via), waiting resync");
   }


   public void markContentsSynced(int windowId) {
      if (mc.player != null && mc.player.containerMenu != null && mc.player.containerMenu.containerId == windowId) {
         if (mc.player.containerMenu instanceof ChestMenu chest) {
            this.captureSilentChestView(chest);
         }
         this.syncedWindowId = windowId;
         this.rejectPaced = false;
         if (this.shiftPaced) {
            this.shiftPaced = false;
            this.shiftResyncSeen = true;
            this.shiftResyncMisses = 0;
         }

         if (this.awaitingResync) {
            this.awaitingResync = false;
            this.debug("resync received");
         }
      }
   }

   private int stealPriority(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return 5;
      } else {
         Item item = stack.getItem();
         if (InventoryUtil.isSword(stack)) {
            return 0;
         } else if (InventoryUtil.isGoldenApple(stack)) {
            return 1;
         } else if (InventoryUtil.isArmor(stack)) {
            return 2;
         } else if (item instanceof BowItem || InventoryUtil.isTool(stack) || item instanceof FishingRodItem
            || stack.is(Items.SHIELD) || stack.is(Items.CROSSBOW) || stack.is(Items.TRIDENT) || stack.is(Items.MACE)) {
            return 3;
         } else {
            return item instanceof BlockItem ? 4 : 5;
         }
      }
   }

   private double stealScore(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return 0.0;
      } else if (InventoryUtil.isSword(stack)) {
  // 与 InvManager 的最终保留评分一致，避免先拿回去就会被更高分剑替换的那把。
         return InventoryUtil.getItemDamage(stack);
      } else if (InventoryUtil.isArmor(stack)) {
         return InventoryUtil.getArmorScore(stack);
      } else if (stack.getItem() instanceof BowItem) {
         return InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(48), stack) * 5
            + (stack.getMaxDamage() <= 0 ? 0.0 : (double)(stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
      } else if (InventoryUtil.isTool(stack)) {
         return InventoryUtil.getToolScore(stack);
      } else if (stack.getItem() instanceof FishingRodItem) {
         return stack.isDamageableItem() ? stack.getMaxDamage() - stack.getDamageValue() : Integer.MAX_VALUE;
      } else if (stack.is(Items.SHIELD) || stack.is(Items.CROSSBOW) || stack.is(Items.TRIDENT) || stack.is(Items.MACE)) {
         return InvManager.modernScore(stack);
      } else {
  // 1.8 金苹果 damage 1 = 附魔金苹果
         return stack.is(Items.ENCHANTED_GOLDEN_APPLE) ? 2.0 : 0.0;
      }
   }

  /** 负数表示 a 更值得先拿；分数与 InvManager 的最终保留规则一致。 */
   private int compareStealValue(ItemStack a, ItemStack b) {
      int validDiff = Boolean.compare(this.isTrash(a), this.isTrash(b));
      if (validDiff != 0) {
         return validDiff;
      }

      int priorityDiff = Integer.compare(this.stealPriority(a), this.stealPriority(b));
      if (priorityDiff != 0) {
         return priorityDiff;
      }

      int scoreDiff = Double.compare(this.stealScore(b), this.stealScore(a));
      if (scoreDiff != 0) {
         return scoreDiff;
      }

  // 剑伤害相同的时候，InvManager 会保留剩余耐久更多的那把。
      return InventoryUtil.isSword(a) && InventoryUtil.isSword(b)
         ? Integer.compare(b.getMaxDamage() - b.getDamageValue(), a.getMaxDamage() - a.getDamageValue()) : 0;
   }

   private boolean shouldSteal(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return false;
      } else if (this.skipRules.matches(stack)) {
         return false;
      } else if (this.takeRules.matches(stack)) {
  // 设了数量的白名单规则：背包里已经有这么多就不再拿（拿取时客户端会先预测背包，同一 tick 里连拿也能停住）
         return !this.takeAmountReached(stack);
      } else if (this.onlyListed.get()) {
         return false;
      } else if (this.invManager != null && this.invManager.shouldKeepArmor(stack)) {
         return true;
      }

  // Ignore Trash=false 时全都拿（包括垃圾），其中垃圾走 isDropOnChest 的 mode 4 丢到箱子旁；
  // Ignore Trash=true 时垃圾不进候选表，留在箱子里（1.8.9 行为）。以前额外放行了 dropOnChest，
  // 结果 Ignore Trash 开着也照样把垃圾拿出来丢掉，和用户预期不符。
      return !this.ignoreTrash.get() || !this.isTrash(stack);
   }

  /**
  * 垃圾 = InvManager 的物品保留规则判无用，或拿进来后会丢掉（普通食物、铲子、矿物、超额桶/方块/箭/珍珠、多余的剑）。
  * 后者让拿取和 InvManager 的丢弃规则一致，省掉"拿进来 -> 关箱后又丢出去"的两次点击。
  */
   private boolean isTrash(ItemStack stack) {
      if (stack == null || stack.isEmpty() || this.invManager != null && this.invManager.shouldKeepArmor(stack)) {
         return false;
      }

  // 用户点名要拿的东西不算垃圾（不会被 Drop On Chest 丢在箱子旁）
      if (!this.skipRules.matches(stack) && (this.takeRules.matches(stack))) {
         return false;
      }

      boolean useful = this.invManager != null ? this.invManager.isUsefulForLoot(stack) : InventoryUtil.isValid(stack);
      return !useful || this.invManager != null && this.invManager.wouldDiscard(stack);
   }

   private boolean isDropOnChest(ItemStack stack) {
      return this.dropOnChest.get() && this.isTrash(stack);
   }

  /** Hotbar Sort：InvManager 之后会把这组物品换到的快捷栏槽当前为空时，直接用数字键交换（mode 2）放进去，省掉关箱后的换槽点击。 */
   private int hotbarTarget(ItemStack stack) {
      return this.hotbarSort.get() && this.invManager != null ? this.invManager.preferredHotbarSlot(stack) : -1;
   }

  /** 与 AbstractContainerMenu.mergeItemStack 的规则保持一致：先找可合并的同类未满堆，再找空槽（只看玩家背包 36 格，不含盔甲栏）。 */
   private boolean canFitItem(AbstractContainerMenu container, int size, ItemStack stack) {
      for (int i = size; i < container.slots.size(); i++) {
         Slot slot = container.getSlot(i);
         if (slot.container != mc.player.getInventory() || !slot.mayPlace(stack)) {
            continue;
         }

         ItemStack invStack = slot.getItem();
         if (invStack.isEmpty()) {
            return true;
         }

  // 1.8 getHasSubtypes/metadata + NBT 比较 -> 1.21 物品 + 数据组件（耐久也是组件）一致
         if (stack.isStackable()
            && invStack.getItem() == stack.getItem()
            && ItemStack.isSameItemSameComponents(invStack, stack)
            && invStack.getCount() < Math.min(invStack.getMaxStackSize(), slot.getMaxStackSize())) {
            return true;
         }
      }

      return false;
   }

  /** 找一组按保留规则可丢弃的垃圾：非改名物品、非当前手持（含 SpoofSlot 真实槽）、非 Save Armor 保留盔甲。 */
   private int findTrashSlot(AbstractContainerMenu container, int size) {
      int held = mc.player.getInventory().getSelectedSlot();
      int visibleSlot = SpoofSlotComponent.getSpoofedSlot();

      for (int i = size; i < container.slots.size(); i++) {
         Slot slot = container.getSlot(i);
         if (slot.container != mc.player.getInventory()) {
            continue;
         }

         int invIndex = slot.getContainerSlot();
         ItemStack stack = slot.getItem();
         if (stack.isEmpty() || invIndex == held || invIndex == visibleSlot || SelectorDetectionComponent.selector(stack) || this.isSlotLocked(i)) {
            continue;
         }

  // 背包里已有的物品只按与现状无关的规则判垃圾（isJunk）；组数类规则（wouldDiscard）是针对"再拿一组进来"的，不能用来丢已有的。
         boolean useful = this.invManager != null ? this.invManager.isUsefulForLoot(stack) : InventoryUtil.isValid(stack);
         if ((!useful || this.invManager != null && this.invManager.isJunk(stack))
            && (this.invManager == null || !this.invManager.shouldKeepArmor(stack))) {
            return i;
         }
      }

      return -1;
   }

  /**
  * 返回可拿取容器的槽数（容器槽固定在 inventorySlots 的前 N 个），不可拿取返回 0。
  * 支持：箱子/大箱子/陷阱箱（container.chest*）、末影箱、漏斗、发射器/投掷器；熔炉/酿造台等有特殊槽位规则的不处理。
  */
   public int getStealableSize(AbstractContainerMenu container) {
      if (mc.player == null || container == null || container == mc.player.inventoryMenu) {
         return 0;
      }

      Container inv;
      if (container instanceof ChestMenu chest) {
         inv = chest.getContainer();
      } else if (container instanceof HopperMenu || container instanceof DispenserMenu) {
         if (container.slots.isEmpty()) {
            return 0;
         }

         inv = container.getSlot(0).container;
      } else {
         return 0;
      }

      String title = this.rawTitle(container);
      boolean ender = title != null && title.contains("container.enderchest");
      if (container instanceof ChestMenu) {
         if (ender) {
            if (!this.stealEnderChest.get() && this.titleCheck.get()) {
               return 0;
            }
         } else if (this.titleCheck.get()
            && (title == null || !title.contains("container.chest"))
            && !this.isOpenedFromChestBlock(container)) {
  // 改过名的箱子标题不含 container.chest；只有确认是刚右键的真实箱子方块打开的窗口才放行，否则界面一直开着不拿也不关。
            return 0;
         }
      } else if (container instanceof HopperMenu) {
         if (!this.stealHopper.get() || this.titleCheck.get() && (title == null || !title.contains("container.hopper"))) {
            return 0;
         }
      } else if (!this.stealDispenser.get()
         || this.titleCheck.get() && (title == null || !title.contains("container.dispenser") && !title.contains("container.dropper"))) {
         return 0;
      }

      return inv.getContainerSize();
   }

  /** 1.8 ContainerLocalMenu.rawTitle（IChatComponent.toString()，含翻译键）；1.21 Component.toString() 同样带 key='...'。 */
   private String rawTitle(AbstractContainerMenu container) {
      if (container.containerId == this.openScreenWindowId && this.openScreenRawTitle != null) {
         return this.openScreenRawTitle;
      }

      return mc.gui.screen() instanceof AbstractContainerScreen<?> screen && screen.getMenu() == container ? screen.getTitle().toString() : null;
   }

   private BlockPos recentRequestedChestPos() {
      return mc.level != null && this.lastOpenRequestPos != null
         && System.currentTimeMillis() - this.lastOpenRequestTime <= Math.max(OPEN_REQUEST_TRACK_TIME, this.openRetryInterval() * 2L)
         && mc.level.getBlockState(this.lastOpenRequestPos).getBlock() instanceof ChestBlock
            ? this.lastOpenRequestPos : null;
   }

   private BlockPos requestedChestPos(AbstractContainerMenu container) {
      return container.containerId == this.openScreenWindowId
         ? this.openScreenBlockPos : this.awaitingOpen ? this.recentRequestedChestPos() : null;
   }

  /** 已绑定的窗口保留来源；迟到的重复窗口从短期请求上下文恢复，不依赖当前最近的箱子。 */
   private boolean isOpenedFromChestBlock(AbstractContainerMenu container) {
      if (mc.level == null) {
         return false;
      }

      if (this.windowBlockPos != null && this.trackedWindowId == container.containerId) {
         return true;
      }

      return container.containerId != this.lastWindowId
         && this.requestedChestPos(container) != null;
   }

   public boolean canSteal() {
      return this.isEnabled()
         && mc.player != null
         && (mc.gui.screen() instanceof AbstractContainerScreen
            || this.silent.get() && this.silentChestView.get())
         && this.getStealableSize(mc.player.containerMenu) > 0;
   }

  /** 上一次记录的"窗口开着但本 tick 什么都没做"的原因；只在原因变化时写日志，避免每 tick 刷屏。 */
   private String lastWaitReason;

   private void waitReason(String reason) {
      if (reason != null && !reason.equals(this.lastWaitReason)) {
         this.debug("window " + mc.player.containerMenu.containerId + " waiting: " + reason);
      }

      this.lastWaitReason = reason;
   }

   private void debug(String message) {
  // 不开 Debug 也写进 latest.log（[ChestSteal]），查"漏拿"用
      Client.LOGGER.info("[ChestSteal] {}", message);
      if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.CHEST_STEALER)) {
         DebugUtil.sendMessage("[ChestStealer] " + message);
      }
   }

  /** 关箱时箱子里还剩的东西和没拿的原因（trash = Ignore Trash 跳过 / no space / locked = 点了多次没反应 / stall）。 */
   private String leftoverSummary(AbstractContainerMenu container, int size) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < size; i++) {
         ItemStack stack = container.getSlot(i).getItem();
         if (stack.isEmpty()) {
            continue;
         }

         String why;
         if (!this.shouldSteal(stack)) {
            boolean useful = this.invManager != null ? this.invManager.isUsefulForLoot(stack) : InventoryUtil.isValid(stack);
            why = this.invManager != null && this.invManager.wouldDiscard(stack) && useful ? "trash(InvManager keep limit)" : "trash";
         } else if (this.stallGaveUp) {
            why = "stall";
         } else if (this.isSlotLocked(i)) {
            why = "locked";
         } else if (!this.isDropOnChest(stack) && !this.canFitItem(container, size, stack)) {
            why = "no space";
         } else {
            why = "?";
         }

         sb.append(" [").append(i).append(' ').append(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath())
            .append(" x").append(stack.getCount()).append(": ").append(why).append(']');
      }

      return sb.length() == 0 ? " (empty)" : sb.toString();
   }

  /** Only the actual joined half belongs to the same chest; adjacent single chests stay independent. */
   private BlockPos connectedChest(BlockPos pos) {
      if (mc.level == null) {
         return null;
      }
      var state = mc.level.getBlockState(pos);
      if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
         return null;
      }
      BlockPos partner = pos.relative(ChestBlock.getConnectedDirection(state));
      var other = mc.level.getBlockState(partner);
      return other.getBlock() == state.getBlock()
         && other.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING)
         && other.getValue(ChestBlock.TYPE) == state.getValue(ChestBlock.TYPE).getOpposite()
         && ChestBlock.getConnectedDirection(other) == ChestBlock.getConnectedDirection(state).getOpposite()
         ? partner : null;
   }

   private void markOpenedChest(BlockPos pos) {
      this.failedOpens.remove(pos);
      openedPos.add(pos.immutable());
      BlockPos partner = this.connectedChest(pos);
      if (partner != null) {
         this.failedOpens.remove(partner);
         openedPos.add(partner.immutable());
      }
   }

   public BlockPos getNearestChestPos() {
      if (mc.player == null || mc.level == null) {
         return null;
      }
      BlockPos NearestPos = null;
      boolean opening = this.chestAuraMode.is("Open");
      double nearestDistance = this.range.getValue();
      BlockPos preferred = this.aimPos != null ? this.aimPos : this.awaitingOpen ? this.lastOpenRequestPos : null;

      Vec3 eyes = mc.player.getEyePosition(1.0F);
      long now = System.currentTimeMillis();
      this.failedOpens.values().removeIf(failure -> now >= failure.retryAfter() || eyes.distanceToSqr(failure.eyes()) >= 1.0);
      int minChunkX = (int)Math.floor(mc.player.getX() - nearestDistance) >> 4;
      int maxChunkX = (int)Math.floor(mc.player.getX() + nearestDistance) >> 4;
      int minChunkZ = (int)Math.floor(mc.player.getZ() - nearestDistance) >> 4;
      int maxChunkZ = (int)Math.floor(mc.player.getZ() + nearestDistance) >> 4;

      for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
         for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
            var chunk = mc.level.getChunkSource().getChunk(
               chunkX, chunkZ, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false
            );
            if (chunk == null) {
               continue;
            }

            for (BlockEntity tileEntity : chunk.getBlockEntities().values()) {
               if (!(tileEntity instanceof ChestBlockEntity) || tileEntity.isRemoved()) {
                  continue;
               }

               BlockPos chestPos = tileEntity.getBlockPos();
               BlockPos partner = this.connectedChest(chestPos);
  // 原版同时检查大箱子的两半以及坐在箱子上的猫。
               if (!ChestBlock.isChestBlockedAt(mc.level, chestPos)
                  && (partner == null || !ChestBlock.isChestBlockedAt(mc.level, partner))) {
                  AABB box = mc.level.getBlockState(chestPos).getShape(mc.level, chestPos).bounds().move(chestPos);
                  double distance = RotationUtil.getNearestPointBB(eyes, box).distanceTo(eyes);
  // 一次瞄准/重试完成前保留仍有效的目标，避免两箱中线附近每 tick 换目标而永远瞄不完。
                  if (opening && chestPos.equals(preferred) && distance < this.range.getValue()
                     && !openedPos.contains(chestPos) && !this.failedOpens.containsKey(chestPos)
                     && this.chestAimRotation(chestPos) != null) return chestPos;
                  if (distance < nearestDistance && !openedPos.contains(chestPos)
                     && (!opening || !this.failedOpens.containsKey(chestPos) && this.chestAimRotation(chestPos) != null)) {
                     nearestDistance = distance;
                     NearestPos = chestPos;
                  }
               }
            }
         }
      }

      return NearestPos;
   }

   public static Set<BlockPos> getOpenedChest() {
      return openedPos;
   }

   /** 命中的 Take 规则设了数量，背包里匹配的物品已经够了。 */
   public boolean takeAmountReached(ItemStack stack) {
      wtf.moonlight.module.impl.player.loadout.LoadoutRule rule = this.takeRules.ruleFor(stack);
      int limit = rule == null ? 0 : this.takeRules.amount(rule);
      if (limit <= 0 || mc.player == null) {
         return false;
      }
      int total = 0;
      for (int i = 0; i < 36; i++) {
         ItemStack own = mc.player.getInventory().getItem(i);
         if (own != stack && rule.matches(own)) {
            total += own.getCount();
         }
      }
  // 身上穿着的甲也算已拿到的数量：白名单写了头盔 2，戴着钻石头再拿一件就该停。
      if (this.invManager != null && this.invManager.ruleIncludesArmor(rule)) {
         for (int i = 36; i <= 39; i++) {
            ItemStack own = mc.player.getInventory().getItem(i);
            if (own != stack && rule.matches(own)) {
               total += own.getCount();
            }
         }
      }
      return total >= limit;
   }
}
