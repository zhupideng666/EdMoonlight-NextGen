package wtf.moonlight.module.impl.player;

import com.cubk.EventTarget;
import com.viaversion.viafabricplus.injection.access.interaction.container_clicking.IAbstractContainerMenu;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import com.viaversion.viafabricplus.protocoltranslator.ProtocolTranslator;
import com.viaversion.viafabricplus.protocoltranslator.translator.ItemTranslator;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.protocols.v1_16_1to1_16_2.packet.ServerboundPackets1_16_2;
import com.viaversion.viaversion.protocols.v1_16_4to1_17.Protocol1_16_4To1_17;
import com.viaversion.viaversion.protocols.v1_21_2to1_21_4.packet.ServerboundPackets1_21_4;
import com.viaversion.viaversion.protocols.v1_21_4to1_21_5.Protocol1_21_4To1_21_5;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.component.SelectorDetectionComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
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
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.BlockUtil;
import wtf.moonlight.util.player.InventoryUtil;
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
   private final SliderValue delay = new SliderValue("Delay", 80.0F, 0.0F, 300.0F, 5.0F, this);
   private final SliderValue startDelay = new SliderValue("Start Delay", 50.0F, 0.0F, 1000.0F, 50.0F, this);
   private final SliderValue closeDelay = new SliderValue("Close Delay", 50.0F, 0.0F, 1000.0F, 50.0F, this);
   public final BoolValue titleCheck = new BoolValue("Title Check", true, this);
   public final BoolValue freeLook = new BoolValue("Free Look", true, this);
   private final BoolValue reverse = new BoolValue("Reverse", false, this);
   /** 吃/喝/拉弓时暂停拿取：这些状态下 Grim MultiActions 会直接吞掉背包点击（不执行也不回 S32），点了只会白等一次确认+重发。 */
   private final BoolValue noUsing = new BoolValue("No Using", true, this);
   public final BoolValue silent = new BoolValue("Silent", false, this);
   public final BoolValue stealingIndicator = new BoolValue("Stealing Indicator", false, this, this.silent::get);
   public final BoolValue silentChestView = new BoolValue("Silent Chest View", false, this, this.silent::get);
   public final ColorValue backGroundColor = new ColorValue(
      "BackGround Color", new Color(0, 0, 0, 120), this, () -> this.silentChestView.get() && this.silentChestView.canDisplay()
   );
   private final BoolValue ignoreTrash = new BoolValue("Ignore Trash", true, this);
   private final BoolValue dropOnChest = new BoolValue("Drop On Chest", false, this);
   /** 背包已满、仍有想要的物品放不下时，丢掉背包里一组垃圾（InventoryUtil.isValid 判定无用、非改名物品）腾位置。 */
   private final BoolValue makeRoom = new BoolValue("Make Room", true, this);
   /** 等待服务器 S32 确认：未确认的点击不关箱子，被拒绝时等服务器重发内容再继续，避免回滚漏拿。 */
   private final BoolValue waitConfirm = new BoolValue("Wait Confirm", true, this);
   /** 按 InvManager 的槽位设置，把物品直接放进对应的空快捷栏槽（数字键交换），关箱后不用再整理。 */
   private final BoolValue hotbarSort = new BoolValue("Hotbar Sort", true, this);
   private final BoolValue stealEnderChest = new BoolValue("Ender Chest", false, this);
   private final BoolValue stealHopper = new BoolValue("Hopper", false, this);
   private final BoolValue stealDispenser = new BoolValue("Dispenser", false, this);
   private final BoolValue debug = new BoolValue("Debug", false, this);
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
   /** 光标上的物品是本模块拿起来的（拿起/放下模式），还没放进背包。 */
   private boolean cursorFromSteal;
   private int leftoverReported = -1;
   /** 同一槽位连续点击后内容完全没变（服务器 S32 "接受" 却又用 S2F 还原，如插件取消点击）达到此次数视为锁定。 */
   private static final int MAX_SLOT_NO_PROGRESS = 3;
   /** Chest Aura 对同一个箱子发打开请求的上限，仍没打开（插件保护/被遮挡/反作弊拦截）就跳过这个箱子。 */
   private static final int MAX_OPEN_ATTEMPTS = 4;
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
   private int unconfirmedExpiries;
   /** 当前窗口对应的箱子方块；方块被破坏而服务器没发 S2E 时据此关闭界面。 */
   private BlockPos windowBlockPos;
   private BlockPos lastOpenRequestPos;
   private long lastOpenRequestTime;
   private BlockPos openAttemptPos;
   private int openAttempts;
   private long lastOpenAttemptTime;
   /** 本次尝试正在瞄的箱子、已转头的 tick 数、上一 tick 的目标朝向；aimedThisTick 由 onUpdate 置位，onMotion post 消费。 */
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
   /** 1.8 ContainerLocalMenu.rawTitle：S2D 标题组件的原始字符串（含翻译键），按窗口号记下。 */
   private volatile int openScreenWindowId = -1;
   private volatile String openScreenRawTitle;
   /**
    * 1.8 由 NetHandlerPlayClient 在主线程处理完 S32 / S30 后调用 onConfirmTransaction / markContentsSynced。
    * 1.21 的 PacketEvent 在网络线程、包被处理之前触发，所以先按到达顺序排队，主线程在包已生效后再处理。
    */
   private final ConcurrentLinkedQueue<Packet<?>> deferredPackets = new ConcurrentLinkedQueue<>();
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
   private static final ArrayList<BlockPos> openedPos = new ArrayList<>();

   @Override
   public void onDisable() {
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
      super.onDisable();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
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
      this.aimPos = null;
      this.aimTicks = 0;
      this.aimRotation = null;
      this.aimedThisTick = false;
      this.auraCooldown = 0;
      this.lastAuraState = null;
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
         boolean visible = mc.player != null
            && mc.player.containerMenu instanceof ChestMenu
            && mc.gui.screen() != null
            && this.stealing;

         if (visible) {
            ChestMenu chest = (ChestMenu)mc.player.containerMenu;
            boolean newWindow = this.silentChestWindowId != chest.containerId;
            if (newWindow) {
               // 新窗口一律从箱子里重新弹出：连续开箱时上一个箱子的缩回动画可能还没播完，
               // 不重置就会接着那段进度直接在新箱子上半展开，看不出是从新箱子里冒出来的。
               this.popupValue = 0.0F;
               this.popupTime = 0.0F;
               this.popupFrom = 0.0F;
               this.popupOpening = true;
               this.popupLidValid = false;
               this.clickedChestSlots.clear();
            }

            this.silentChestWindowId = chest.containerId;
            this.silentChestContainer = chest;
            // 位置只认本窗口绑定的箱子（windowBlockPos 在窗口打开时由本次开箱请求的坐标绑定）。
            // 不能用 currentContainerPos：它是 Chest Aura 的"最近未开启箱子"，正在开的箱子被标记为已开启后就会指向别的箱子。
            BlockPos boundPos = this.trackedWindowId == chest.containerId ? this.windowBlockPos : null;
            if (boundPos != null) {
               this.silentChestContainerPos = boundPos;
            } else if (newWindow) {
               this.silentChestContainerPos = this.manualContainerPos != null
                     && System.currentTimeMillis() - this.manualContainerTime <= MANUAL_CONTAINER_TRACK_TIME
                  ? this.manualContainerPos
                  : null;
            }

            if (newWindow) {
               this.debug("silent view: window " + chest.containerId + " -> " + (this.silentChestContainerPos != null ? this.silentChestContainerPos : "no chest bound"));
               this.manualContainerPos = null;
               this.manualContainerTime = 0L;
            }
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
         if (popupAlpha <= 0.01F || popupProgress <= 0.01F) {
            return;
         }

         int chestRows = (container.getContainer().getContainerSize() + 8) / 9;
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
         // 窗口始终停在目标位置，只以"离箱盖最近的那一点"为原点缩放：像 popover 一样从箱子冒出来、缩回箱子。
         // 不再让中心沿直线飞、也不再按箱盖高度裁剪（整屏横切一刀会把窗口切成半截）。
         float originX = Math.max(targetX - fullWidth / 2.0F, Math.min(targetX + fullWidth / 2.0F, lid[0]));
         float originY = Math.max(targetY - fullHeight / 2.0F, Math.min(targetY + fullHeight / 2.0F, lid[1]));
         float growth = SILENT_CHEST_VIEW_MIN_SCALE + (1.0F - SILENT_CHEST_VIEW_MIN_SCALE) * popupProgress;
         float popupScale = growth * SILENT_CHEST_VIEW_SCALE;
         float centerX = originX + (targetX - originX) * growth;
         float centerY = originY + (targetY - originY) * growth;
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

         for (Slot slot : container.slots) {
            if (!slot.container.equals(mc.player.getInventory())) {
               int x = (int)(startX + slot.index % 9 * 18);
               int y = (int)(startY + slot.index / 9 * 18);
               Long clickedAt = this.clickedChestSlots.get(slot.index);
               float slotScale = 1.0F;
               float slotAlpha = popupAlpha;
               if (clickedAt != null) {
                  long elapsed = System.currentTimeMillis() - clickedAt;
                  float pressProgress = Math.min(1.0F, elapsed / 180.0F);
                  float press = (float)Math.sin(Math.PI * pressProgress);
                  slotScale -= 0.16F * press;
                  slotAlpha *= 1.0F - 0.35F * Math.min(1.0F, elapsed / (float)CLICK_EFFECT_DURATION);
               }

               graphics.pose().pushMatrix();
               graphics.pose().translate(x + 8.0F, y + 8.0F);
               graphics.pose().scale(slotScale, slotScale);
               graphics.pose().translate(-(x + 8.0F), -(y + 8.0F));
               // 物品渲染无视 GL 颜色的 alpha（顶点色固定不透明），否则背景淡入淡出时物品是硬显示/硬消失的。
               // 1.8 用常量混合色 (GL_CONSTANT_ALPHA) 把整件物品按 slotAlpha 混合。
               // EdMoonlight-TODO: 1.21 GuiGraphicsExtractor.renderItem has no alpha/blend-colour input, items are drawn opaque (slotAlpha unused)
               graphics.item(slot.getItem(), x, y);
               graphics.pose().popMatrix();
            }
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
         Block block = mc.level.getBlockState(pos).getBlock();
         if (block instanceof ChestBlock) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
               if (mc.level.getBlockState(pos.offset(facing)).getBlock() == block) {
                  x += facing.getStepX() * 0.5;
                  z += facing.getStepZ() * 0.5;
                  break;
               }
            }
         }

         float[] projected = project(
            x - Projection.cameraPos().x, pos.getY() + 0.875 - Projection.cameraPos().y, z - Projection.cameraPos().z, factor
         );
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
            float easeOut = 1.0F - (float)Math.pow(1.0F - progress, 3.0F);
            float rippleOpacity = (float)Math.sin(Math.PI * Math.min(1.0F, progress * 1.12F));
            float slotSize = 18.0F * popupScale;
            float slotX = (float)(startX + entry.getKey() % 9 * slotSize) - popupScale;
            float slotY = (float)(startY + entry.getKey() / 9 * slotSize) - popupScale;
            float centerX = slotX + slotSize / 2.0F;
            float centerY = slotY + slotSize / 2.0F;
            int rippleAlpha = Math.round(85.0F * rippleOpacity * popupAlpha);
            if (rippleAlpha > 0) {
               float rippleSize = (3.0F + 15.0F * easeOut) * popupScale;
               float rippleX = centerX - rippleSize / 2.0F;
               float rippleY = centerY - rippleSize / 2.0F;
               float cornerRadius = Math.min(rippleSize / 2.0F, (9.0F - 6.5F * easeOut) * popupScale);
               RoundedUtil.drawRound(rippleX, rippleY, rippleSize, rippleSize, cornerRadius, new Color(255, 255, 255, rippleAlpha));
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
      this.drainDeferredPackets();
      this.aimedThisTick = false;
      if (this.auraCooldown > 0) {
         this.auraCooldown--;
      }

      if (this.chestAura.get()
         && (!this.noCombat.get() || this.getModule(KillAura.class).target == null)
         && mc.gui.screen() == null
         && PingSpoofComponent.packets.isEmpty()) {
         if (this.noScaffold.get() && this.isEnabled(Scaffold.class) || Clutch.isWorking() || this.getModule(InvManager.class).isMoved()) {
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
                  if (this.getNearestChestPos() != null) {
                     int BestSlot = PlayerUtil.findTool(this.getNearestChestPos());
                     if (this.autoTool.get()) {
                        if (BestSlot != -1 && !this.isDamaged) {
                           if (this.switchBack.get()) {
                              this.oldSlot = mc.player.getInventory().getSelectedSlot();
                              if (this.spoofItem.get()) {
                                 SpoofSlotComponent.startSpoofing(this, BestSlot);
                              }
                           }

                           this.isDamaged = true;
                        }

                        if (this.isDamaged) {
                           mc.player.getInventory().setSelectedSlot(BestSlot);
                        }
                     }

                     mc.gameMode.continueDestroyBlock(this.getNearestChestPos(), Direction.UP);
                  }
            }
         } else {
            this.tick = 0;
            this.auraState("no unopened chest in range (" + openedPos.size() + " marked opened)");
            if (this.chestAuraMode.is("Destroy")) {
               this.isDamaged = false;
               if (this.oldSlot != -1) {
                  mc.player.getInventory().setSelectedSlot(this.oldSlot);
                  if (this.spoofItem.get()) {
                     SpoofSlotComponent.stopSpoofing(this);
                  }

                  this.oldSlot = -1;
               }
            }
         }
      } else if (this.chestAura.get() && mc.gui.screen() == null) {
         this.auraState(this.noCombat.get() && this.getModule(KillAura.class).target != null ? "paused: combat" : "paused: packets held (PingSpoof/Blink)");
      }

      if (!this.aimedThisTick) {
         this.tick = 0;
      }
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

      if (this.aimPos != null && this.aimTicks >= AURA_MIN_AIM_TICKS - 1) {
         this.clickChest(chestPos);
         return;
      }

      if (this.aimPos == null) {
         if (this.auraCooldown > 0) {
            this.auraState("cooldown");
            return;
         }

         if (!chestPos.equals(this.openAttemptPos)) {
            this.openAttemptPos = chestPos;
            this.openAttempts = 0;
            this.lastOpenAttemptTime = 0L;
         }

         if (this.openAttempts >= MAX_OPEN_ATTEMPTS) {
            // 多次请求都没打开：箱子被保护/遮挡或请求被拦截，标记为已处理，避免对着它无限转头重发。
            openedPos.add(chestPos);
            this.debug("chest aura: " + chestPos + " did not open after " + MAX_OPEN_ATTEMPTS + " attempts, skip");
            this.openAttemptPos = null;
            this.openAttempts = 0;
            return;
         }

         // 高延迟时上一次请求的回应还可能在路上，间隔不足时不重发（避免关箱后又被重复打开）。
         if (System.currentTimeMillis() - this.lastOpenAttemptTime < this.openRetryInterval()) {
            this.auraState("retry wait " + this.openRetryInterval() + "ms");
            return;
         }

         // 潜行 + 手持物品时服务器会把右键当成放置/使用物品而不是开箱，转头也没用。
         if (mc.player.isShiftKeyDown() && !mc.player.getMainHandItem().isEmpty()) {
            this.auraState("sneaking with item");
            return;
         }

         this.aimPos = chestPos;
         this.aimTicks = 0;
         this.aimRotation = null;
      }

      this.aimAt(chestPos);
      this.aimTicks++;
      this.auraState("aiming " + chestPos);
   }

   /** 瞄向箱子碰撞箱内缩后的最近点，避免瞄在边/角上，GCD 取整后射线擦边打空。 */
   private void aimAt(BlockPos chestPos) {
      AABB box = mc.level.getBlockState(chestPos).getShape(mc.level, chestPos).bounds().move(chestPos).contract(0.1, 0.1, 0.1);
      float[] rot = RotationUtil.getRotations(RotationUtil.getNearestPointBB(mc.player.getEyePosition(1.0F), box));
      RotationUtil.setRotation(rot, this.moveFix.get() ? MovementCorrection.SILENT : MovementCorrection.OFF, false);
      this.aimRotation = rot;
      this.lastAimTick = mc.player.tickCount;
      this.aimedThisTick = true;
      this.tick = Math.max(1, this.aimTicks + 1);
   }

   /**
    * 此时玩家还没移动、本 tick 的 C03 还没发：服务器认为的位置/朝向就是上一 tick 发出的，射线按它取 face/hitVec，
    * 与原版右键（runTick 里 rightClickMouse 先于 thePlayer.onUpdate）完全同序。
    */
   private void clickChest(BlockPos pos) {
      float[] server = RotationUtil.serverRotation.length >= 2 ? RotationUtil.serverRotation : this.aimRotation;
      String source = "server";
      HitResult hit = server != null ? this.chestHit(pos, server) : null;
      if (hit == null && this.aimRotation != null) {
         hit = this.chestHit(pos, this.aimRotation);
         source = "aim";
      }

      if (hit == null) {
         hit = this.chestHit(pos, RotationUtil.getRotations(pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5));
         source = "center";
      }

      Direction face = hit != null ? hit.getDirection() : Direction.UP;
      Vec3 hitVec = hit != null && hit.getLocation() != null ? hit.getLocation() : new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
      hitVec = new Vec3(
         Math.max(pos.getX(), Math.min(pos.getX() + 1.0, hitVec.x)),
         Math.max(pos.getY(), Math.min(pos.getY() + 1.0, hitVec.y)),
         Math.max(pos.getZ(), Math.min(pos.getZ() + 1.0, hitVec.z))
      );
      // 本 tick 继续保持朝向：C08 之后的 C03 仍对着箱子，不在点击同一 tick 突然转回去。
      this.aimAt(pos);
      // 走原版右键流程（同步手持槽 + C08 + 挥手），与玩家手动右键箱子发出的包完全一致。
      boolean activated = mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), pos, face, hitVec);
      if (this.swing.get()) {
         mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
      } else {
         mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      }

      this.lastOpenRequestPos = pos;
      this.lastOpenRequestTime = System.currentTimeMillis();
      this.openAttempts++;
      this.lastOpenAttemptTime = this.lastOpenRequestTime;
      this.aimTicks++;
      this.debug("chest aura: open " + pos + " face " + face + " via " + (hit != null ? source : "fallback")
         + (activated ? "" : " (client not activated)") + " (attempt " + this.openAttempts + "/" + MAX_OPEN_ATTEMPTS + ")");
      this.lastAuraState = null;
      this.endAuraCycle();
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
    * 按服务器朝向从眼睛发射线：先用真实射线（命中箱子或大箱子另一半），被别的方块挡住时退回到只和箱子碰撞箱求交，
    * 这样 face / hitVec 始终与朝向一致；射线根本不经过箱子时返回 null。
    */
   private HitResult chestHit(BlockPos pos, float[] rotation) {
      double reach = Math.max(this.range.getValue() + 0.5, mc.player.blockInteractionRange());
      Vec3 eyes = mc.player.getEyePosition(1.0F);
      Vec3 look = mc.player.getLookCustom(rotation[0], rotation[1]);
      Vec3 end = eyes.add(look.x * reach, look.y * reach, look.z * reach);
      HitResult ray = mc.level.rayTraceBlocks(eyes, end, false, false, false);
      if (ray != null
         && ray.getType() == HitResult.Type.BLOCK
         && ray.getBlockPos() != null
         && ray.getDirection() != null
         && mc.level.getBlockState(ray.getBlockPos()).getBlock() instanceof ChestBlock
         && ray.getBlockPos().distSqr(pos) <= 1.0) {
         return ray;
      }

      net.minecraft.world.phys.shapes.VoxelShape shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
      HitResult intercept = shape.isEmpty() ? null : AABB.clip(List.of(shape.bounds()), eyes, end, pos);
      return intercept != null && intercept.getDirection() != null ? intercept : null;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING) {
         Packet<?> incoming = event.getPacket();
         if (incoming instanceof ClientboundOpenScreenPacket open) {
            this.openScreenRawTitle = open.getTitle() == null ? null : open.getTitle().toString();
            this.openScreenWindowId = open.getContainerId();
         } else if (incoming instanceof ClientboundContainerSetContentPacket contents && contents.containerId() != 0) {
            this.deferredPackets.add(contents);
         } else if (incoming instanceof ClientboundPingPacket ping && legacyTransactions() && (ping.getId() & LEGACY_REJECT_BIT) != 0) {
            this.deferredPackets.add(ping);
         }
      }

      // 1.21 的 C08 总是带方块坐标（1.8 坐标为 -1 -1 -1 的"使用物品" C08 现在是 ServerboundUseItemPacket）。
      if (event.getState() == PacketEvent.State.OUTGOING && event.getPacket() instanceof ServerboundUseItemOnPacket packet) {
         BlockPos position = packet.getHitResult().getBlockPos();
         if (position != null
            && mc.level != null
            && mc.level.getBlockState(position).getBlock() instanceof ChestBlock) {
            this.currentContainerPos = position;
            this.manualContainerPos = position;
            this.manualContainerTime = System.currentTimeMillis();
            this.lastOpenRequestPos = position;
            this.lastOpenRequestTime = this.manualContainerTime;
         }
      }

      if (this.chestAura.get() && this.detectOtherOpened.get()) {
         if (event.getPacket() instanceof ClientboundBlockEventPacket s24
            && s24.getPos().getBlock() instanceof ChestBlock
            && !openedPos.contains(s24.getPos())) {
            openedPos.add(s24.getPos());
         }
      }
   }

   /** ViaVersion 1.16.4->1.17：被拒绝的 S32 变成 id = 1<<30 | windowId<<16 | action 的 Ping（被接受的 S32 直接丢弃）。 */
   private static final int LEGACY_REJECT_BIT = 1 << 30;

   /** 服务器 <= 1.16.4（ViaFabricPlus 翻译）：服务器仍有 S32/C0F 事务；1.17+ 服务器没有（即 1.8 版里的 "1.17+ 目标版本"）。 */
   private static boolean legacyTransactions() {
      return ProtocolUtil.targetVersion().olderThanOrEqualTo(ProtocolVersion.v1_16_4);
   }

   /** 主线程：按到达顺序处理网络线程排队的 S32(Ping)/S30；S30 还没被游戏处理（stateId 未更新）就留到下一 tick。 */
   private void drainDeferredPackets() {
      Packet<?> packet;
      while ((packet = this.deferredPackets.peek()) != null) {
         if (packet instanceof ClientboundContainerSetContentPacket contents) {
            AbstractContainerMenu menu = mc.player == null ? null : mc.player.containerMenu;
            if (menu != null && menu.containerId == contents.containerId() && menu.getStateId() != contents.stateId()) {
               return;
            }

            this.deferredPackets.poll();
            this.markContentsSynced(contents.containerId());
         } else {
            this.deferredPackets.poll();
            int id = ((ClientboundPingPacket)packet).getId();
            this.onConfirmTransaction(id >>> 16 & 0xFF, (short)id, false);
         }
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPost()) {
         return;
      }

      this.drainDeferredPackets();

      if (event.isPre()) {
         if (this.invManager == null) {
            this.invManager = Client.INSTANCE.getModuleManager().getModule(InvManager.class);
         }

         AbstractContainerMenu container = mc.player.containerMenu;
         // 优先标记真正发过开箱请求的箱子；按"当前最近箱子"标记时，开箱途中最近箱子变了会标错，导致同一个箱子被反复打开。
         if (container instanceof ChestMenu) {
            BlockPos opened = this.windowBlockPos != null
               ? this.windowBlockPos
               : this.lastOpenRequestPos != null && System.currentTimeMillis() - this.lastOpenRequestTime <= OPEN_REQUEST_TRACK_TIME
                  ? this.lastOpenRequestPos
                  : this.currentContainerPos;
            if (opened != null && !openedPos.contains(opened)) {
               openedPos.add(opened);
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
            this.lastWindowId = container.containerId;
            this.startTick = 0;
            this.closeTick = 0;
            this.contentsSeen = false;
            this.chestOpenTime = System.currentTimeMillis();
            this.resetClickTracking(container.containerId);
            // 窗口已打开，Chest Aura 的重试计数作废。
            this.openAttemptPos = null;
            this.openAttempts = 0;
            if (container instanceof ChestMenu chest
               && this.lastOpenRequestPos != null
               && this.chestOpenTime - this.lastOpenRequestTime <= OPEN_REQUEST_TRACK_TIME
               && !(this.rawTitle(chest) != null && this.rawTitle(chest).contains("container.enderchest"))
               && mc.level.getBlockState(this.lastOpenRequestPos).getBlock() instanceof ChestBlock) {
               this.windowBlockPos = this.lastOpenRequestPos;
            }

            this.lastOpenRequestPos = null;
            this.debug("open window " + container.containerId + " (" + container.getClass().getSimpleName() + ", " + size + " slots"
               + (this.windowBlockPos != null ? ", at " + this.windowBlockPos : "") + ")");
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

         // 吃/喝/拉弓中：此时点击会被 Grim 吞掉（同 Southside 的 isHandActive 检查），暂停比点了白等确认+重发更快。
         if (this.noUsing.get() && isUsingSlowItem()) {
            return;
         }

         if (this.startTick * 50 < this.startDelay.getValue()) {
            this.startTick++;
            this.lastProgressTime = System.currentTimeMillis();
            return;
         }

         boolean tracking = this.isConfirmTracking();
         boolean verify = this.isResyncVerifying();
         this.expirePendingClicks(tracking, container);
         if (this.awaitingResync && (!tracking && !verify && !this.shiftPaced || System.currentTimeMillis() - this.resyncStart > this.resyncTimeout())) {
            this.debug("resync timeout, continue with client state");
            this.awaitingResync = false;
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

         // 有用物品排在垃圾前面：背包快满时先拿有用的，Make Room 也以第一个放不下的有用物品为准。
         Comparator<Integer> order = (a, b) -> {
            ItemStack stackA = container.getSlot(a).getItem();
            ItemStack stackB = container.getSlot(b).getItem();
            int validDiff = Boolean.compare(this.isTrash(stackA), this.isTrash(stackB));
            if (validDiff != 0) {
               return validDiff;
            }

            int priorityDiff = Integer.compare(this.stealPriority(stackA), this.stealPriority(stackB));
            return priorityDiff != 0 ? priorityDiff : Double.compare(this.stealScore(stackB), this.stealScore(stackA));
         };
         slots.sort(order);
         unfit.sort(order);
         if (this.reverse.get()) {
            Collections.reverse(slots);
         }

         boolean acted = false;
         if (cursorBusy && this.cursorFromSteal && !this.awaitingResync && this.isPickupPlacing()) {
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
            for (int s : slots) {
               // 同 tick 内前一次点击已改变客户端预测的背包，必须逐个重新判断，避免对放不下的物品发无效点击。
               ItemStack isx = container.getSlot(s).getItem();
               if (!this.shouldSteal(isx) || this.pendingClicks.containsValue(s)) {
                  continue;
               }

               boolean drop = this.isDropOnChest(isx);
               if (drop ? cursorBusy : !this.canFitItem(container, size, isx)) {
                  continue;
               }

               if (this.delay.getValue() != 0.0F && !this.timer.hasTimeElapsed(this.delay.getValue().longValue(), true)) {
                  break;
               }

               int hotbar = drop ? -1 : this.hotbarTarget(isx);
               boolean pickupPlace = !drop && hotbar == -1 && this.isPickupPlacing() && mc.player.containerMenu.getCarried().isEmpty();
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
               if (this.silentChestView.get()) {
                  this.clickedChestSlots.put(s, System.currentTimeMillis());
               }

               if (!drop && hotbar == -1 && !pickupPlace && this.isShiftPacing()) {
                  this.shiftPaced = true;
                  this.awaitingResync = true;
                  this.resyncStart = System.currentTimeMillis();
                  break;
               }

               if (this.delay.getValue() != 0.0F) {
                  break;
               }
            }

            // 1.17+ 没有点击确认：ViaBackwards 告诉服务器"这次点击没改任何槽"，点击被服务器/反作弊丢掉时服务器以为双方一致、
            // 不会发任何纠正，客户端预测拿到的就成了假物品。能点的都点完后（关箱 / Make Room 之前）请服务器重发整窗，按真实内容重拿；
            // 一直拿不到的槽由 slotNoProgress 锁住，不会无限重试。
            // 本 tick 刚点完最后一个能拿的槽就立刻核对（重发请求排在这些点击后面，S30 会包含它们的结果），不再空等一 tick。
            if ((acted ? !this.hasStealableSlot(container, size) : slots.isEmpty()) && verify && this.unverifiedClicks > 0 && !this.awaitingResync
               && mc.player.containerMenu.getCarried().isEmpty()) {
               this.debug("verify " + this.unverifiedClicks + " clicks (1.17+ has no click confirm), request resync");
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
               && (this.delay.getValue() == 0.0F || this.timer.hasTimeElapsed(this.delay.getValue().longValue()))) {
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
            this.closeTick = 0;
            return;
         }

         boolean contentsSynced = this.contentsSeen
            || this.syncedWindowId == container.containerId
            || System.currentTimeMillis() - this.chestOpenTime >= this.emptyChestTimeout();
         // 还有未确认/被拒绝等待重发的点击时不关：服务器回滚后物品会回到箱子里，下一 tick 重新拿取。
         boolean waitingServer = this.awaitingResync || tracking && !this.pendingClicks.isEmpty();
         if (!contentsSynced) {
            return;
         }

         if (this.closeTick < this.closeDelay.getValue() / 50.0F) {
            this.closeTick++;
         } else if (!waitingServer) {
            if (this.leftoverReported != container.containerId && (!unfit.isEmpty() || locked > 0)) {
               this.leftoverReported = container.containerId;
               this.debug("close with leftovers: " + unfit.size() + " no space, " + locked + (this.stallGaveUp ? " given up (stall)" : " locked"));
            } else {
               this.debug("close window " + container.containerId);
            }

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

   private void trackClick(AbstractContainerMenu container, int slot) {
      if (this.isResyncVerifying()) {
         this.unverifiedClicks++;
      }

      if (this.isConfirmTracking()) {
         // 1.8 Container.transactionID：ViaFabricPlus 发 1.16 点击包时自增的 actionNumber。
         short action = ((IAbstractContainerMenu)container).viaFabricPlus$getActionId();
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
      if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_17)) {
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
    * 1.8 InventoryUtil.requestWindowResync：点在 GUI 空白处（slot -999，双方都不做任何事），却声称拿着一根木棍，
    * 服务器比对不一致 -> 重发整窗。返回这次点击的 actionNumber（只有 <= 1.16.4 服务器有）。
    * <= 1.16.4：直接写 1.16 点击包（ViaFabricPlus 自己翻译点击时 slot -999 总是写空物品，起不到作用），被拒绝的 S32 经 Via 变成 Ping 回来。
    * 1.17+：stateId 写成 -1（合法值是 0..32767），服务器发现不一致就整窗重发；服务端 Via 转给 1.8 服务器时光标木棍对不上同样被拒绝重发。
    */
   public static short sendResyncClick(AbstractContainerMenu container) {
      short[] action = {0};
      InventoryUtil.runNoSprint(() -> {
         ItemStack stick = new ItemStack(Items.STICK);
         ProtocolVersion target = ProtocolUtil.targetVersion();
         try {
            if (target.olderThanOrEqualTo(ProtocolVersion.v1_16_4)) {
               short id = ((IAbstractContainerMenu)container).viaFabricPlus$incrementAndGetActionId();
               PacketWrapper click = PacketWrapper.create(ServerboundPackets1_16_2.CONTAINER_CLICK, ProtocolTranslator.getPlayNetworkUserConnection());
               click.write(Types.BYTE, (byte)container.containerId);
               click.write(Types.SHORT, (short)-999);
               click.write(Types.BYTE, (byte)0);
               click.write(Types.SHORT, id);
               click.write(Types.VAR_INT, ContainerInput.PICKUP.ordinal());
               click.write(Types.ITEM1_13_2, ItemTranslator.mcToVia(stick, ProtocolVersion.v1_16_4));
               click.scheduleSendToServer(Protocol1_16_4To1_17.class);
               action[0] = id;
            } else if (target.olderThanOrEqualTo(ProtocolVersion.v1_21_4)) {
               PacketWrapper click = PacketWrapper.create(ServerboundPackets1_21_4.CONTAINER_CLICK, ProtocolTranslator.getPlayNetworkUserConnection());
               click.write(Types.VAR_INT, container.containerId);
               click.write(Types.VAR_INT, -1);
               click.write(Types.SHORT, (short)-999);
               click.write(Types.BYTE, (byte)0);
               click.write(Types.VAR_INT, ContainerInput.PICKUP.id());
               click.write(Types.VAR_INT, 0);
               click.write(VersionedTypes.V1_21_4.item, ItemTranslator.mcToVia(stick, ProtocolVersion.v1_21_4));
               click.scheduleSendToServer(Protocol1_21_4To1_21_5.class);
            } else {
               PacketUtils.sendPacket(new ServerboundContainerClickPacket(
                  container.containerId, -1, (short)-999, (byte)0, ContainerInput.PICKUP, new Int2ObjectOpenHashMap<>(),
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

   /** 两次开箱请求的最短间隔：正常延迟下不超过 10 tick 一次的节奏，只在高延迟时（回应可能还在路上）拉长。 */
   private long openRetryInterval() {
      return Math.min(2000L, this.effectiveLatency() * 2L + 150L);
   }

   /** 看门狗阈值：远大于单次点击确认/重发等待，正常拿取（每次点击都会改变签名）不会触发。 */
   private long stallTimeout() {
      return Math.max(3000L, this.confirmTimeout() * 2L + this.delay.getValue().longValue() * 3L);
   }

   private void recordClickAttempt(int slot, ItemStack stack) {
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
         && (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_17) || !this.acceptedConfirmVisible())
         && InvMove.InvPacketList.isEmpty();
   }

   /**
    * 1.17+ 目标版本连低版本服务器（服务端 Via）：Via 把 shift 点击（mode 1）的点击物品写成空，1.8 服务器比对必然不一致，
    * 点击照常执行，但回 S32(false) 锁住窗口并重发整窗（S30），直到 Ping/Pong 换回的确认到达前后续点击全被丢弃。
    * 所以每次 shift 拿取后等 S30 到达再点下一个：S30 到达时 Pong 已发出，之后的点击一定排在它后面。
    */
   private boolean isShiftPacing() {
      return !this.shiftResyncUnsupported
         && ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_17)
         && InvMove.InvPacketList.isEmpty();
   }

   /**
    * 1.17+ 目标版本：普通物品用"左键拿起 + 左键放进背包"代替 shift 点击。这两种点击经 Via 转换后携带的物品与
    * 1.8 服务器算出的结果一致，不会被拒绝锁窗，可以和 1.8 原生客户端一样连点；shift 点击只在光标被占用时作为后备（见 isShiftPacing）。
    */
   private boolean isPickupPlacing() {
      return ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_17)
         && InvMove.InvPacketList.isEmpty();
   }

   /** 拿起容器槽 slot 的整组物品，再按 shift 点击的规则放进背包；放不完的放回原槽。 */
   private void pickupPlace(AbstractContainerMenu container, int size, int slot) {
      InventoryUtil.runNoSprint(() -> {
         InventoryUtil.click(container.containerId, slot, 0, ContainerInput.PICKUP);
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

         int target = this.placeTarget(container, size, cursor, fallbackSlot);
         if (target == -1) {
            this.debug("no slot for cursor " + cursor.getHoverName().getString() + " x" + cursor.getCount());
            this.cursorFromSteal = false;
            return;
         }

         int before = cursor.getCount();
         InventoryUtil.click(container.containerId, target, 0, ContainerInput.PICKUP);
         this.trackClick(container, target);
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

      for (int i = total - 1; i >= size; i--) {
         Slot slot = container.getSlot(i);
         if (slot.container == mc.player.getInventory() && !slot.hasItem() && slot.mayPlace(cursor)) {
            return i;
         }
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

   public void markContentsSynced(int windowId) {
      if (mc.player != null && mc.player.containerMenu != null && mc.player.containerMenu.containerId == windowId) {
         this.syncedWindowId = windowId;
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
         } else {
            return item instanceof BlockItem ? 3 : 4;
         }
      }
   }

   private double stealScore(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return 0.0;
      } else if (InventoryUtil.isSword(stack)) {
         return InventoryUtil.calculateSwordScore(stack);
      } else if (InventoryUtil.isArmor(stack)) {
         return InventoryUtil.getArmorScore(stack);
      } else {
         // 1.8 金苹果 damage 1 = 附魔金苹果
         return stack.is(Items.ENCHANTED_GOLDEN_APPLE) ? 2.0 : 0.0;
      }
   }

   private boolean shouldSteal(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return false;
      } else if (this.invManager != null && this.invManager.shouldKeepArmor(stack)) {
         return true;
      } else {
         // 不再按物品类型去重：旧逻辑会把已拿过的物品类型加入黑名单，
         // 导致同一个箱子里第二组同类物品（金苹果、珍珠、食物等）被永久跳过（漏拿）。
         return !this.ignoreTrash.get() || !this.isTrash(stack);
      }
   }

   /**
    * 垃圾 = InventoryUtil.isValid 判无用，或 InvManager 拿进来后会丢掉（普通食物、铲子、矿物、超出 Keep 组数的方块/箭/珍珠、多余的剑）。
    * 后者让拿取和 InvManager 的丢弃规则一致，省掉"拿进来 -> 关箱后又丢出去"的两次点击。
    */
   private boolean isTrash(ItemStack stack) {
      if (stack == null || stack.isEmpty() || this.invManager != null && this.invManager.shouldKeepArmor(stack)) {
         return false;
      }

      return !InventoryUtil.isValid(stack) || this.invManager != null && this.invManager.wouldDiscard(stack);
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
         if (slot.container != mc.player.getInventory()) {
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

   /** 找一组可丢弃的垃圾：InventoryUtil.isValid 判定无用、非改名物品、非当前手持（含 SpoofSlot 真实槽）、非 Save Armor 保留盔甲。 */
   private int findTrashSlot(AbstractContainerMenu container, int size) {
      int held = mc.player.getInventory().getSelectedSlot();
      int realSlot = SpoofSlotComponent.getRealSlot();

      for (int i = size; i < container.slots.size(); i++) {
         Slot slot = container.getSlot(i);
         if (slot.container != mc.player.getInventory()) {
            continue;
         }

         int offset = i - size;
         int invIndex = offset < 27 ? offset + 9 : offset - 27;
         ItemStack stack = slot.getItem();
         if (stack.isEmpty() || invIndex == held || invIndex == realSlot || SelectorDetectionComponent.selector(stack) || this.isSlotLocked(i)) {
            continue;
         }

         // 背包里已有的物品只按与现状无关的规则判垃圾（isJunk）；组数类规则（wouldDiscard）是针对"再拿一组进来"的，不能用来丢已有的。
         if ((!InventoryUtil.isValid(stack) || this.invManager != null && this.invManager.isJunk(stack))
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

   /** 窗口是右键真实箱子方块后打开的：已绑定方块（windowBlockPos），或刚发过开箱请求、目标仍是箱子方块。 */
   private boolean isOpenedFromChestBlock(AbstractContainerMenu container) {
      if (mc.level == null) {
         return false;
      }

      if (this.windowBlockPos != null && this.trackedWindowId == container.containerId) {
         return true;
      }

      return container.containerId != this.lastWindowId
         && this.lastOpenRequestPos != null
         && System.currentTimeMillis() - this.lastOpenRequestTime <= OPEN_REQUEST_TRACK_TIME
         && mc.level.getBlockState(this.lastOpenRequestPos).getBlock() instanceof ChestBlock;
   }

   public boolean canSteal() {
      return this.isEnabled()
         && mc.player != null
         && mc.gui.screen() instanceof AbstractContainerScreen
         && this.getStealableSize(mc.player.containerMenu) > 0;
   }

   private void debug(String message) {
      if (this.debug.get()) {
         DebugUtil.sendMessage("[ChestStealer] " + message);
      }
   }

   public BlockPos getNearestChestPos() {
      BlockPos NearestPos = null;
      double nearestDistance = this.range.getValue().floatValue();

      for (BlockEntity tileEntity : BlockUtil.blockEntities()) {
         if (tileEntity instanceof ChestBlockEntity && !tileEntity.isRemoved() && mc.level.getBlockState(tileEntity.getBlockPos()) != null) {
            BlockPos chestPos = tileEntity.getBlockPos();
            BlockPos upPos = new BlockPos(chestPos.getX(), chestPos.getY() + 1, chestPos.getZ());
            // 1.8：上方方块在 blockedList（不挡箱盖的方块 id）里才能打开。1.21 没有数字方块 id，
            // 改用游戏自己的判定（ChestBlock.isBlockedChestByBlock：上方方块不是实心导体）。
            if (!mc.level.getBlockState(upPos).isRedstoneConductor(mc.level, upPos)) {
               AABB box = mc.level.getBlockState(chestPos).getShape(mc.level, chestPos).bounds().move(chestPos);
               Vec3 nearestPointBB = RotationUtil.getNearestPointBB(mc.player.getEyePosition(0.0F), box);
               double Distance = nearestPointBB.distanceTo(mc.player.getEyePosition(0.0F));
               if (Distance < nearestDistance && !openedPos.contains(tileEntity.getBlockPos())) {
                  nearestDistance = Distance;
                  NearestPos = tileEntity.getBlockPos();
               }
            }
         }
      }

      return NearestPos;
   }

   public static ArrayList<BlockPos> getOpenedChest() {
      return openedPos;
   }
}
