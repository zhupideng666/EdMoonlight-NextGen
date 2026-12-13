package wtf.moonlight.module.impl.player;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BeaconBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.HopperBlock;
import wtf.moonlight.component.SelectorDetectionComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.misc.RespawnEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.combat.AutoGapple;
import wtf.moonlight.module.impl.combat.NewArmorBreaker;
import wtf.moonlight.module.impl.movement.InvMove;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.player.loadout.LoadoutRule;
import wtf.moonlight.module.impl.player.loadout.LoadoutScore;
import wtf.moonlight.module.impl.player.loadout.RuleCondition;
import wtf.moonlight.module.impl.player.loadout.tree.TreeNode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "InvManager",
   category = Categor.Player
)
public class InvManager extends Module {
  // ===== 设置分组（ClickGUI 的可折叠卡片，声明顺序 = 卡片顺序 = 卡片内顺序）=====
  // 分组只影响显示；每项设置自身的可见性只由真实功能依赖决定（例如“保留木剑数量”依赖“保留多把剑”）。
   private final LabelValue groupGeneral = this.group("General");
   private final ListValue mode = new ListValue("Mode", new String[]{"Basic", "Open Inv"}, "Basic", this);
  /** Shift = 穿甲用一次 shift 点击（不经过光标）；Pickup = 左键拿起 + 放下（旧做法，放下被服务器弹回时物品留在光标上）。 */
   private final ListValue clickMode = new ListValue("Click Mode", new String[]{"Shift", "Pickup"}, "Shift", this);
   private final BoolValue dropItems = new BoolValue("Drop Items", true, this);
   private final BoolValue sendInvStatus = new BoolValue("Send Inv Status", true, this);

  // 自定义面板（LoadoutScreen）：保留 / 丢弃规则与 9 格快捷栏布局，存在隐藏的 StringValue 里随模块配置保存
   private final LabelValue groupLoadout = this.group("Loadout");
  /** 内联卡片：9 格快捷栏预览 + 保留 / 丢弃；点击打开思维导图编辑器，编辑下面的 Loadout Tree。 */
   public final wtf.moonlight.module.values.impl.LoadoutValue loadout =
      new wtf.moonlight.module.values.impl.LoadoutValue("Loadout", this, wtf.moonlight.module.values.impl.LoadoutValue.Kind.INV_MANAGER);
  /** 规则树（思维导图编辑器编辑）：格子 1-9 放什么、保留什么、丢弃什么，JSON 存在这个隐藏值里。 */
   public final wtf.moonlight.module.values.impl.StringValue loadoutTreeValue =
      new wtf.moonlight.module.values.impl.StringValue("Loadout Tree", "", this, () -> false);
   private String treeParsedFrom;
   private wtf.moonlight.module.impl.player.loadout.tree.TreeEval treeEval;
  /**
  * 多剑保留（旧 1.8.9 版的功能）：同一材质"有伤害附魔 / 无附魔"各保底留最好的那把，再按下面的数量补足；
  * 关掉时只留最好的一把。Toss 规则点名的剑不算，Keep 规则点名的剑仍然全留。
  */
   public final BoolValue keepMultiSword = new BoolValue("Keep Multi Sword", false, this);
  /** 每种材质最多留几把（Keep Multi Sword 打开时生效；铜/下界合金等其它材质固定 1 把）。 */
   private final SliderValue keepWoodSword = new SliderValue("Wooden Sword Keep", 1.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   private final SliderValue keepStoneSword = new SliderValue("Stone Sword Keep", 1.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   private final SliderValue keepIronSword = new SliderValue("Iron Sword Keep", 2.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   private final SliderValue keepGoldSword = new SliderValue("Gold Sword Keep", 1.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   private final SliderValue keepDiamondSword = new SliderValue("Diamond Sword Keep", 2.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);

   private final LabelValue groupTiming = this.group("Timing");
   private final RangeValue throwDelay = new RangeValue("Throw Delay", 150.0F, 150.0F, 0.0F, 500.0F, this);
   private final RangeValue moveDelay = new RangeValue("Move Delay", 150.0F, 150.0F, 0.0F, 500.0F, this);
   private final RangeValue equipDelay = new RangeValue("Equip Delay", 150.0F, 150.0F, 0.0F, 500.0F, this);
  /** 右键容器到窗口打开之间、以及关箱后这段时间不整理：窗口内容马上覆盖背包，按旧内容点击容易失步点错。 */
   private final SliderValue startDelay = new SliderValue("Start Delay", 250.0F, 0.0F, 1000.0F, 50.0F, this);
  /** 三个延迟都为 0 时，每 tick 最多执行几个整理动作（1 = 每 tick 一个）。 */
   private final SliderValue clicksPerTick = new SliderValue("Clicks Per Tick", 4.0F, 1.0F, 10.0F, 1.0F, this);
  /** 吃/喝/拉弓时暂停整理：这些状态下 Grim 会吞掉背包点击，客户端按预测继续就会丢错/换错。 */
   private final BoolValue noUsing = new BoolValue("No Using", true, this);
  /** 像真人：延迟在区间内按正态分布取（不是均匀），偶尔停顿一下。 */
   private final BoolValue humanize = new BoolValue("Humanize", false, this);
   private final SliderValue pauseChance = new SliderValue("Pause Chance", 8.0F, 0.0F, 30.0F, 1.0F, this, this.humanize::get);
   private final RangeValue pauseTime = new RangeValue("Pause Time", 150.0F, 350.0F, 50.0F, 1000.0F, 10.0F, this, this.humanize::get);

   private final LabelValue groupArmor = this.group("Armor");
   private final BoolValue autoArmor = new BoolValue("AutoArmor", true, this);
   private final BoolValue saveArmor = new BoolValue("Save Armor", false, this);
   private final SliderValue saveArmorAmount = new SliderValue("Save Armor Amount", 1.0F, 1.0F, 4.0F, this, this.saveArmor::get);
  /**
  * 幽灵盔甲刷新：战斗中身上某件盔甲耐久很低时，定期让服务器重发整个背包。服务器那边甲已经碎了、客户端却没收到
  * 清空该槽的包时，客户端会一直显示“还剩几点耐久”，补碎甲（equipBrokenArmor）以为槽不空，永远不补。
  */
   private final BoolValue ghostArmorRefresh = new BoolValue("Ghost Armor Refresh", true, this);
   private final SliderValue ghostArmorDurability = new SliderValue("Ghost Armor Durability", 10.0F, 1.0F, 50.0F, 1.0F, this, this.ghostArmorRefresh::get);
   private final BoolValue noArmorNearPlayers = new BoolValue("No Armor Near Players", true, this);
   private final SliderValue noArmorRange = new SliderValue("No Armor Range", 6.0F, 1.0F, 10.0F, this, this.noArmorNearPlayers::get);

   private final LabelValue groupOffhand = this.group("Offhand");
  /** 副手放什么。只在服务端真的有副手时生效（1.9+，且不是服务端 Via 转出来的 1.8 背包）。 */
   private final ListValue offhandMode = new ListValue("Offhand", new String[]{"None", "Totem", "Shield", "Golden Apple"}, "None", this);
  /** 血量（含吸收）不超过这个值时副手强制换图腾，不管 Offhand 选的是什么。0 = 关。 */
   private final SliderValue offhandTotemHealth = new SliderValue("Offhand Totem Health", 0.0F, 0.0F, 20.0F, 1.0F, this);
  /** 读副手模式：模块设置里的 Offhand 选择器（Loadout 卡片不再重复放一份副手格）。 */
   public String offhandModeValue() {
      return this.offhandMode.getValue();
   }

   public void setOffhandMode(String mode) {
      if (mode != null && !mode.isBlank()) {
         this.offhandMode.setValue(mode);
      }
   }


   private final LabelValue groupAdvanced = this.group("Advanced");
   private final BoolValue stowDuplicates = new BoolValue("Stow Duplicates", true, this);
   private final BoolValue stackMerge = new BoolValue("Stack Merge", true, this);
   private final BoolValue noAction = new BoolValue("No Action", false, this);
   private long offhandRetryAt;
   private boolean moved;
   private boolean open;
   private long nextClick;
   public short action;
   public final TimerUtil timerUtil = new TimerUtil();
  /** 上一次还处于外部容器（箱子等）的时间；关箱后据此等 Start Delay 再恢复整理。 */
   private long containerOpenTime;
   private long gappleBufferTime;
  /** 刚右键了容器方块、窗口（S2D）还没到；收到 S2D 或超时 300ms 后解除。 */
   private boolean waitingWindow;
   private final TimerUtil windowOpenTimer = new TimerUtil();
   private int attackTicks;
   private int placeTicks;
   private int usingTicks;
   private boolean startMove = false;
   private long actedSignature = -1L;
   private boolean pendingActionCheck;
   private int staleContainerTicks;
  /** 拿起 + 放下被客户端预测或服务器处理打断时，记住来源槽，避免物品永久留在鼠标光标上。 */
   private int carriedRecoverySlot = -1;
   private boolean carriedRecoveryWaiting;
  /** 1.8 recoverCursor: when the cursor became non-empty, whether it came from our clicks, and our last click time. */
   private long cursorSince;
   private boolean cursorOurs;
   private long lastInvClickTime;
  /** 本模块最近一次左键拿起（mode 0、光标原本为空）的物品和时间：放下被服务器弹回时光标上会是它。 */
   private net.minecraft.world.item.Item lastPickupItem;
   private long lastPickupTime;
   private String lastGate = "";
   private long lastStatus;
   private String lastStatusLine = "";
   private String lastThrowDbg = "";
   private long lastThrowDbgAt;

  /** Debug: where each tick stops (printed when it changes) to latest.log ([InvDbg]) and chat. */
   private void gate(String reason) {
      if (!wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER) || reason.equals(this.lastGate)) {
         return;
      }

      this.lastGate = reason;
      this.dbg("gate: " + reason);
   }

   private void dbg(String msg) {
      if (!wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER)) {
         return;
      }

      wtf.moonlight.Client.LOGGER.info("[InvDbg] {}", msg);
      DebugUtil.sendMessage("InvManager: " + msg);
   }

  /** Debug: once a second, printed when it changes. */
   private void dbgStatus() {
      if (!wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER) || System.currentTimeMillis() - this.lastStatus < 1000L) {
         return;
      }

      this.lastStatus = System.currentTimeMillis();
      String line = "status ver=" + ProtocolUtil.targetVersion().getName() + " stateConfirm=" + usesStateConfirm()
         + " seen=" + this.invConfirmSeen
         + " pending=" + this.pendingInvClicks.size() + " suspect=" + Long.toHexString(this.suspectSlots)
         + " grimResync=" + wtf.moonlight.component.GrimPlaceComponent.inventoryResyncPending()
         + " menu=" + (mc.player.containerMenu == mc.player.inventoryMenu ? "inv" : mc.player.containerMenu.getClass().getSimpleName())
         + " carried=" + (mc.player.containerMenu.getCarried().isEmpty() ? "-" : mc.player.containerMenu.getCarried().getHoverName().getString())
         + " screen=" + (mc.gui.screen() == null ? "-" : mc.gui.screen().getClass().getSimpleName());
      if (!line.equals(this.lastStatusLine)) {
         this.lastStatusLine = line;
         this.dbg(line);
      }
   }

   private String lastRefillDbg = "";

  /** 每个容器槽（0-44）最近一次被本模块点击的时间。 */
   private final long[] slotTouchedAt = new long[45];

  /**
  * 换甲后服务器那边还没走完的一个来回内，不丢这一格，也不丢同部位的盔甲：
  * Equip Delay 0 时同一 tick 里先把身上的甲脱进背包空格，紧接着按客户端预测把这一格当多余的丢掉；
  * 换上新甲的点击要是被服务器拒绝/回滚（服务端 Via），身上就空着、原来那件也丢了（"换甲时把身上的甲丢掉"）。
  * 只等一个来回（最多 1 秒），不会一直不丢。
  */
   private boolean recentlyTouched(int invIndex, ItemStack stack) {
      long window = Math.min(1000L, Math.max(200L, this.currentPing() * 2L + 150L));
      long now = System.currentTimeMillis();
      if (now - this.slotTouchedAt[this.slot(invIndex)] < window) {
         return true;
      }

      int type = stack == null ? -1 : armorType(stack);
      return type >= 0 && now - this.slotTouchedAt[this.slot(39 - type)] < window;
   }

  /** Scaffold 补方块的诊断：手上方块 <=3 却没补时写 latest.log（[InvRefill]，内容变了才记）。 */
   private void refillDbg(String why) {
      if (!why.equals(this.lastRefillDbg)) {
         this.lastRefillDbg = why;
         wtf.moonlight.Client.LOGGER.info("[InvRefill] {}", why);
      }
   }

   private void throwDbg(int invIndex, String why) {
      String key = invIndex + why;
      long now = System.currentTimeMillis();
  // 不开 Debug 也写进 latest.log（[InvDrop]，同一原因 1 秒最多一条），"有时候不丢"时能查到被哪条拦下
      if ((wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER) || !why.equals("Drop Items off")) && !key.equals(this.lastThrowDbg) && now - this.lastThrowDbgAt >= 1000L) {
         this.lastThrowDbg = key;
         this.lastThrowDbgAt = now;
         String line = "skip drop inv " + invIndex + " (" + mc.player.getInventory().getItem(invIndex).getHoverName().getString() + "): " + why;
         wtf.moonlight.Client.LOGGER.info("[InvDrop] {}", line);
         if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER)) {
            DebugUtil.sendMessage("InvManager: " + line);
         }
      }
   }
  /** 快捷栏锁槽记忆：换入点击被回滚的槽在此时间戳前不再作为目标。 */
   private static final long BLOCKED_SLOT_MS = 10000L;
   private final long[] blockedHotbarUntil = new long[9];
   private int pendingMoveTarget = -1;
   private int lastMoveTarget = -1;
   private Set<Integer> reservedHotbar = new HashSet<>();
  /**
  * 背包窗口（windowId 0）上任何模块发出、还没收到 S32 的点击：actionNumber -> 发出时间。
  * 丢弃按槽号执行：某槽上还有在途点击时，客户端看到的内容只是预测，丢这一槽可能丢掉服务器那边真实在该槽的物品。
  * 只按槽判断——别的槽照常丢，不会因为一次点击在途就让整个背包排队等网络往返。
  */
   private final java.util.Map<Short, Long> pendingInvClicks = new HashMap<>();
  /** actionNumber -> 该点击会改动的容器槽（位掩码，bit = inventoryContainer 槽号 0-44）；-1L 表示可能改动任意槽（shift-click 等）。 */
   private final java.util.Map<Short, Long> pendingInvSlots = new HashMap<>();
  /**
  * 可疑槽（位掩码）：内容可能与服务器不一致，在服务器重发整个背包（S30）前不丢这些槽。来源：
  * 1. 点击被服务器拒绝：在途点击的预测全部作废，服务器随后会自己发 S30。
  * 2. 静默失步：服务器先把拾取物放进某槽（S2F），再执行我们早已发出的、针对同一槽的 mode 2 交换（服务器从不拒绝，不会有 S30）。
  *  典型：捡到低级剑时正把高级剑换进剑槽，客户端以为剑槽里是低级剑并判为多余丢掉，服务器丢的却是高级剑。此时主动请求重发。
  */
   private long suspectSlots;
   private long suspectSince;
   private boolean suspectNeedsRequest;
   private long lastResyncRequest;
   private static final long SUSPECT_TIMEOUT = 3000L;
   private static final long RESYNC_REQUEST_INTERVAL = 1000L;
   private boolean invConfirmSeen;
  /** 每个盔甲部位补碎甲的下次允许重试时间。 */
   private final long[] brokenArmorRetryAt = new long[4];
  /** Emergency equipment has its own clock; throwing/sorting must not delay an empty armor slot. */
   private long nextArmorEquipAt;
   private boolean armorChangedThisTick;
   private long lastGhostArmorRefresh;

   @Override
   public void onDisable() {
      this.closeInventory();
      this.open = false;
      this.moved = false;

      this.actedSignature = -1L;
      this.pendingActionCheck = false;
      this.waitingWindow = false;
      this.containerOpenTime = 0L;
      java.util.Arrays.fill(this.blockedHotbarUntil, 0L);
      this.lastMoveTarget = -1;
      this.clearPendingInvClicks();
      this.suspectSlots = 0L;
      this.carriedRecoverySlot = -1;
      this.carriedRecoveryWaiting = false;
      this.cursorSince = 0L;
      this.cursorOurs = false;
      this.nextClick = 0L;
      this.startMove = false;
      this.pendingMoveTarget = -1;
      java.util.Arrays.fill(this.slotTouchedAt, 0L);
      this.mainThread.clear();
      this.nextArmorEquipAt = 0L;
      this.armorChangedThisTick = false;
      java.util.Arrays.fill(this.brokenArmorRetryAt, 0L);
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
      this.nextArmorEquipAt = 0L;
      this.armorChangedThisTick = false;
      java.util.Arrays.fill(this.brokenArmorRetryAt, 0L);
      this.mainThread.clear();
      this.clearPendingInvClicks();
      this.suspectSlots = 0L;
      this.pendingActionCheck = false;
      java.util.Arrays.fill(this.blockedHotbarUntil, 0L);
      this.staleContainerTicks = 0;
      this.open = false;
      this.waitingWindow = false;
      this.containerOpenTime = 0L;
      this.invConfirmSeen = false;
      this.carriedRecoverySlot = -1;
      this.carriedRecoveryWaiting = false;
      this.cursorSince = 0L;
   }

   private static final int LEGACY_REJECT_BIT = 1 << 30;
  /**
  * 1.8 的 handleConfirmTransaction / handleWindowItems / handleSetSlot 钩子在主线程、包处理之后调用；
  * 1.21 的 PacketEvent 在网络线程触发，先排队，onMotion 开头在主线程按到达顺序处理。
  */
   private final java.util.concurrent.ConcurrentLinkedQueue<Runnable> mainThread = new java.util.concurrent.ConcurrentLinkedQueue<>();

   private void drainMainThread() {
      Runnable task;
      while ((task = this.mainThread.poll()) != null) {
         task.run();
      }
   }

  /** 旧服由 Via 将被拒绝的 S32 映射为 Ping（被接受的被丢弃）；新服用容器 stateId 和槽位/整窗同步确认。 */
   private static boolean usesStateConfirm() {
      return ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_17);
   }

   private static short nextAction(AbstractContainerMenu container) {
      return (short)(ProtocolUtil.actionId(container) + 1);
   }

  /** 由 ClientPacketListener.handleConfirmTransaction 在主线程调用（windowId 0）。 */
   public void onInvConfirmTransaction(short action, boolean accepted) {
      if (!accepted) {
         this.dbg("server rejected click " + action + " (pending=" + this.pendingInvClicks.size() + ")");
      }

      Long mask = this.pendingInvSlots.remove(action);
      if (this.pendingInvClicks.remove(action) == null) {
         return;
      }

      this.invConfirmSeen = true;
      if (!accepted) {
  // 服务器拒绝后会忽略后续点击直到收到 C0F，并自己用 S30 重发背包：这次及所有在途点击涉及的槽都不可信。
         long touched = mask == null ? 0L : mask;
         for (long m : this.pendingInvSlots.values()) {
            touched |= m;
         }

         this.markSuspect(touched, false);
         this.clearPendingInvClicks();
      }
   }

  /** 由 ClientPacketListener.handleWindowItems 在主线程调用（windowId 0）：整个背包已按服务器内容重写。 */
   public void onInvResync() {
      this.dbg("full inventory resync (SetContent), pending=" + this.pendingInvClicks.size());
      this.suspectSlots = 0L;
      this.invConfirmSeen = true;
      this.clearPendingInvClicks();
   }

   private void onInvStateConfirm() {
      this.invConfirmSeen = true;
      this.clearPendingInvClicks();
   }

   private void markSuspect(long mask, boolean needsRequest) {
      if (mask == 0L) {
         return;
      }

      if (this.suspectSlots == 0L) {
         this.suspectSince = System.currentTimeMillis();
         this.suspectNeedsRequest = false;
      }

      this.suspectSlots |= mask;
      this.suspectNeedsRequest |= needsRequest;
   }

  /** 由 ClientPacketListener.handleSetSlot 在主线程调用（windowId 0，slot 为 inventoryContainer 槽号）。 */
   public void onInvSetSlot(int slot) {
      if (slot < 0 || slot > 44 || this.pendingInvSlots.isEmpty()) {
         return;
      }

  // SetSlot is authoritative for this slot, and is also sent for successful armor clicks.
  // Treating every such packet as a rollback creates a resync loop on older protocols.
  // Explicit transaction rejections still protect all affected slots until SetContent.
      long bit = 1L << slot;
      this.pendingInvSlots.replaceAll((id, mask) -> mask & ~bit);
   }

   private void clearPendingInvClicks() {
      this.pendingInvClicks.clear();
      this.pendingInvSlots.clear();
   }

  /** C0E 会改动的 inventoryContainer 槽位掩码，见 AbstractContainerMenu.slotClick。 */
   private static long touchedSlots(ServerboundContainerClickPacket click) {
      return touchedSlots(click.slotNum(), click.buttonNum(), click.containerInput());
   }

   private static long touchedSlots(int slot, int button, ContainerInput input) {
      int mode = input.ordinal();
      if (mode == 1 || mode == 5 || mode == 6) {
         return -1L;
      }

      long mask = slot >= 0 && slot <= 44 ? 1L << slot : 0L;
      if (mode == 2 && button >= 0 && button < 9) {
         mask |= 1L << (36 + button);
      }

      return mask;
   }

  /** ViaFabricPlus <=1.21.4 sends clicks directly through Via, bypassing Connection's PacketEvent. */
   public void onTranslatedInventoryClick(int containerId, int slot, int button, ContainerInput input) {
      if (!this.isEnabled() || mc.player == null || containerId != 0
         || !ProtocolUtil.isTranslating()
         || ProtocolUtil.targetVersion().newerThan(ProtocolUtil.Version.v1_21_4)) {
         return;
      }

      short id = usesStateConfirm() ? ++this.action : ProtocolUtil.actionId(mc.player.inventoryMenu);
      this.pendingInvClicks.put(id, System.currentTimeMillis());
      this.pendingInvSlots.put(id, touchedSlots(slot, button, input));
   }

  /**
  * 让服务器重发整个背包：发一个点在 GUI 空白处（slot -1）的点击，双方都不做任何事，但声称拿到了物品，
  * 服务器比对不一致 -> S32(false) + S30。原版玩家在背包里与服务器失步时也会触发同样的流程。
  */
   private void requestInvResync() {
      long now = System.currentTimeMillis();
      if (now - this.lastResyncRequest < RESYNC_REQUEST_INTERVAL || mc.getConnection() == null) {
         return;
      }

      this.dbg("send resync click");

      this.lastResyncRequest = now;
  // 同样要避开疾跑/潜行，否则 Grim 直接吞掉这个请求，可疑槽只能干等超时。
  // InventoryUtil.requestWindowResync 在 1.21 点 -999 时声称的物品为空，服务器不会重发；改用按服务器版本构造的"拿着木棍"点击。
      ChestStealer.sendResyncClick(mc.player.inventoryMenu);
   }

  /**
  * 丢弃背包槽 invIndex（0-35 主背包/快捷栏，36-39 盔甲）是否安全：该槽没有在途点击、也不在可疑槽里。
  * 只看这一个槽，其他槽的点击不影响；所有等待都有上限，不会卡住。
  */
   private boolean isSlotThrowSafe(int invIndex) {
      this.updateInvSync();
      long bit = 1L << this.slot(invIndex);
      if ((this.suspectSlots & bit) != 0L) {
         return false;
      }

      for (long mask : this.pendingInvSlots.values()) {
         if ((mask & bit) != 0L) {
            return false;
         }
      }

      return true;
   }

  /** 背包内换甲按连接上的点击顺序执行，不等待成功回包；明确拒绝/回滚的槽仍等服务器重同步。 */
   private boolean isArmorMoveSafe(int invIndex) {
      this.updateInvSync();
      return (this.suspectSlots & (1L << this.slot(invIndex))) == 0L
         && !wtf.moonlight.component.GrimPlaceComponent.inventoryResyncPending();
   }

  /** 清理过期的在途点击/可疑状态，必要时请求服务器重发背包。 */
   private void updateInvSync() {
      long now = System.currentTimeMillis();
      if (!this.pendingInvClicks.isEmpty()) {
         int ping = 0;
         if (mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            ping = info == null ? 0 : Math.max(0, info.getLatency());
         }

         long timeout = Math.max(400L, Math.min(2000L, ping * 3L + 200L));
  // 原版现代服务端在客户端预测正确时不会回 SetSlot/SetContent；Via 也可能省略旧服的成功确认。
  // 超时只结束丢弃前的观察期，不能把“没有成功回包”当成拒绝，否则每轮整理都会误触发重同步并卡住穿甲。
         java.util.Iterator<java.util.Map.Entry<Short, Long>> it = this.pendingInvClicks.entrySet().iterator();
         while (it.hasNext()) {
            java.util.Map.Entry<Short, Long> entry = it.next();
            if (now - entry.getValue() > timeout) {
               this.pendingInvSlots.remove(entry.getKey());
               it.remove();
            }
         }
      }

      if (this.suspectSlots != 0L) {
         if (now - this.suspectSince > SUSPECT_TIMEOUT) {
  // 服务器一直不重发（插件拦截等）：不能永远不丢，放弃等待。
            this.dbg("suspect slots given up (timeout)");
            this.suspectSlots = 0L;
         } else if (this.suspectNeedsRequest && this.pendingInvClicks.isEmpty()) {
  // 静默失步服务器不会自己重发；在途点击都已结算后再请求，重发的内容才包含它们的结果。
            this.requestInvResync();
         }
      }
   }

  /**
  * 1.8 recoverCursor：光标上有物品时停止所有后续整理，先等一个来回让服务器的纠正（S2F/S30）到达，
  * 然后放回来源槽（只在该槽空着且放得进时；pickupPlace 的目标槽被服务器换成别的物品时，
  * 光标上是"别的物品"，来源盔甲槽放不进去，旧做法一直点这个槽、整理永远卡住），
  * 否则放进对应盔甲槽 / 第一个空槽，都没有且是垃圾就丢掉，否则请求服务器重发背包。
  * 返回 true 表示光标已空、可以继续整理。
  */
   private boolean recoverCarriedItem(boolean immediate) {
      if (mc.player == null || mc.player.containerMenu != mc.player.inventoryMenu) {
         return true;
      }

      net.minecraft.world.inventory.AbstractContainerMenu menu = mc.player.inventoryMenu;
      ItemStack cursor = menu.getCarried();
      long now = System.currentTimeMillis();
      if (cursor.isEmpty()) {
         this.cursorSince = 0L;
         this.cursorOurs = false;
         this.carriedRecoverySlot = -1;
         this.carriedRecoveryWaiting = false;
         return true;
      }

      boolean inGui = mc.gui.screen() instanceof InventoryScreen;
      if (this.cursorSince == 0L) {
         this.cursorSince = now;
  // 刚点过、玩家没在按鼠标：是服务器把我们放下的点击弹回来了，不是玩家拿的
  // 只认我们自己左键拿起过的那种物品：玩家刚好在自动点击后自己拿的东西不能抢
         this.cursorOurs = !inGui || this.carriedRecoverySlot >= 0
            || this.lastPickupItem == cursor.getItem()
               && now - this.lastPickupTime < Math.max(2000L, this.currentPing() * 3L)
               && !mc.mouseHandler.isLeftPressed() && !mc.mouseHandler.isRightPressed();
      }

  // 玩家自己在背包界面里拿着东西，不抢
      if (inGui && (!this.cursorOurs || mc.mouseHandler.isLeftPressed() || mc.mouseHandler.isRightPressed())) {
         return false;
      }

      if (!immediate && now - this.cursorSince < Math.max(150L, this.currentPing() + 100L)) {
         return false;
      }

      int target = -1;
      int from = this.carriedRecoverySlot;
      if (from >= 0 && from < menu.slots.size() && menu.getSlot(from).getItem().isEmpty() && menu.getSlot(from).mayPlace(cursor)) {
         target = from;
      }

      int type = armorType(cursor);
      if (target == -1 && type >= 0 && mc.player.getInventory().getItem(39 - type).isEmpty()) {
         target = 5 + type;
      }

      if (target == -1) {
         for (int i = 9; i < 45; i++) {
            if (menu.getSlot(i).getItem().isEmpty()) {
               target = i;
               break;
            }
         }
      }

      if (target == -1) {
  // 换甲或回滚时光标上的旧甲不参与垃圾清理。没有空槽就等待同步，绝不能点 -999 丢出去。
         boolean discard = type < 0 && this.wouldDiscard(cursor);

         if (!this.dropItems.get() || !discard) {
            this.requestInvResync();
            return false;
         }

         target = -999;
      }

      this.dbg("cursor recovery: " + cursor.getHoverName().getString() + " -> slot " + target);
      this.invClick(target, 0, 0);
      if (menu.getCarried().isEmpty()) {
         this.cursorSince = 0L;
         this.carriedRecoverySlot = -1;
         this.carriedRecoveryWaiting = false;
         return true;
      }

  // 点了还没清空（比如被 Scaffold 方块保护跳过）：下一轮重新计时
      this.cursorSince = now;
      return false;
   }

   @EventTarget
   public void onAttack(AttackEvent var1) {
      this.attackTicks = 0;
   }

   @EventTarget
   public void onPacketSend(PacketEvent var1) {
      if (var1.getState() == PacketEvent.State.OUTGOING && var1.getPacket() instanceof ServerboundUseItemOnPacket place) {
         this.placeTicks = 0;
  // 右键容器方块到窗口打开（S2D）之间暂停整理：这段空隙里背包内容即将被窗口内容覆盖，
  // 此刻的背包点击可能撞上刚到位的 S30/S2F 造成失步（同 Edge 的 waitingResponse）。
         BlockPos pos = place.getHitResult().getBlockPos();
         if (mc.level != null && isContainerBlock(mc.level.getBlockState(pos).getBlock())) {
            this.waitingWindow = true;
            this.windowOpenTimer.reset();
         }
      }

  // ChestStealer 的 Chest Aura 在同一个 tick 里开箱、拿完、关箱：本模块的 onMotion 看不到外部容器，
  // containerOpenTime 不更新，立刻按客户端预测的背包整理（偷来的物品服务器还没确认），
  // 拿起 + 放下撞上服务器实际内容，别的物品留在光标上。按发出去的外部窗口点击/关闭计时（1.8 每 tick 看 openContainer 重置 startTimer）。
      if (var1.getState() == PacketEvent.State.OUTGOING
         && (var1.getPacket() instanceof ServerboundContainerClickPacket other && other.containerId() != 0
            || var1.getPacket() instanceof ServerboundContainerClosePacket close && close.getContainerId() != 0)) {
         this.containerOpenTime = System.currentTimeMillis();
      }

  // 记录所有模块（本模块、ArmorBreaker、Scaffold、AutoGapple 等）在背包窗口上的点击，丢弃前要等它们被确认。
      if (var1.getState() == PacketEvent.State.OUTGOING
         && var1.getPacket() instanceof ServerboundContainerClickPacket click
         && click.containerId() == 0) {
         short action = usesStateConfirm() ? ++this.action : nextAction(mc.player.inventoryMenu);
         this.pendingInvClicks.put(action, System.currentTimeMillis());
         this.pendingInvSlots.put(action, touchedSlots(click));
      }
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING) {
         return;
      }

      if (event.getPacket() instanceof ClientboundOpenScreenPacket) {
         this.waitingWindow = false;
      } else if (!usesStateConfirm() && event.getPacket() instanceof ClientboundPingPacket ping) {
  // ViaVersion 1.16.4->1.17 只把被拒绝的 S32 转成 Ping（id = 1<<30 | windowId<<16 | action），被接受的 S32 直接丢弃。
         int id = ping.getId();
         int window = id >>> 16 & 0xFF;
         if (window == 0 && (id & LEGACY_REJECT_BIT) != 0) {
            this.mainThread.add(() -> this.onInvConfirmTransaction((short)id, false));
         }
      } else if (usesStateConfirm() && event.getPacket() instanceof ClientboundPingPacket ping
         && ChestStealer.isViaRejectPing(ping.getId()) && (ping.getId() >>> 16 & 0xFF) == 0) {
  // 1.17+ 目标版本连 <= 1.16 后端（服务端 Via）：背包点击被拒绝，服务器锁住背包直到 Pong 到达，期间的点击全被丢弃，
  // 随后发 S30 重发背包。在 S30 到达前所有槽都可能只是预测，不能按它丢东西。
         this.mainThread.add(() -> {
  // 事务编号 0 也可能是反作弊计数器的起点/回绕；没有发过待处理点击时不把它当成背包拒绝。
            if (this.pendingInvClicks.isEmpty()) {
               return;
            }
            this.dbg("server rejected an inventory click (server-side Via), waiting resync");
            this.markSuspect(-1L, false);
            this.clearPendingInvClicks();
         });
      } else if (event.getPacket() instanceof ClientboundContainerSetContentPacket contents && contents.containerId() == 0) {
         this.mainThread.add(this::onInvResync);
      } else if (event.getPacket() instanceof ClientboundContainerSetSlotPacket slot && slot.getContainerId() == 0) {
         int slotId = slot.getSlot();
         this.mainThread.add(() -> {
            if (usesStateConfirm()) {
               this.onInvStateConfirm();
            } else {
               this.onInvSetSlot(slotId);
            }
         });
      }
   }

  /** 右键后会打开窗口的容器方块（投掷器继承 DispenserBlock，一并覆盖）。 */
   private static boolean isContainerBlock(Block block) {
      return block instanceof ChestBlock
         || block instanceof EnderChestBlock
         || block instanceof FurnaceBlock
         || block instanceof AnvilBlock
         || block instanceof BrewingStandBlock
         || block instanceof DispenserBlock
         || block instanceof HopperBlock
         || block instanceof BeaconBlock;
   }

  /** 正在吃/喝/拉弓（持续使用物品；剑格挡不算，避免 AutoBlock 期间永远暂停）。 */
   private static boolean isUsingSlowItem() {
      if (mc.player == null || !mc.player.isUsingItem()) {
         return false;
      }

      ItemStack use = mc.player.getUseItem();
      return InventoryUtil.isFood(use) || InventoryUtil.isPotion(use) || use.getItem() instanceof BowItem;
   }

   private static Iterable<MobEffectInstance> potionEffects(ItemStack stack) {
      PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
      return contents == null ? List.of() : contents.getAllEffects();
   }

  /** 有实际效果的药水（水瓶/粗制药水等 getEffects 为空的不算）。 */
   private static boolean hasPotionEffects(ItemStack stack) {
      return potionEffects(stack).iterator().hasNext();
   }

   private static int legacyPotionId(MobEffectInstance effect) {
      return BuiltInRegistries.MOB_EFFECT.getId(effect.getEffect().value());
   }

   private static int firstPotionId(ItemStack stack) {
      java.util.Iterator<MobEffectInstance> iterator = potionEffects(stack).iterator();
      return iterator.hasNext() ? legacyPotionId(iterator.next()) : -1;
   }

   @EventTarget
   public void onMotion(MotionEvent var1) {
      if (var1.isPre()) {
         this.moved = false;
         this.armorChangedThisTick = false;
         if (mc.player == null || mc.level == null || !mc.player.isAlive()) {
            return;
         }
         this.drainMainThread();
         if (mc.player.tickCount <= 40) {
            this.gate("tickCount<=40");
            return;
         }

         this.dbgStatus();

  // 每 tick 结算在途点击：以前只在要丢东西/补碎甲时才顺带结算，客户端以为一切就绪（甲"已穿上"、没东西可丢）时
  // 被吞的点击永远不会被发现，也就不会请求重发。
         this.updateInvSync();
  // 不发关背包：光标上有东西时服务器处理 C0D 会把它丢在地上
         if (!this.recoverCarriedItem(false)) {
            this.gate("paused: cursor recovery");
            return;
         }
         if (this.moved) {
            this.gate("recovered cursor");
            return;
         }
         this.refreshGhostArmor();

  // openContainer 不是玩家背包时（箱子/熔炉/马匹等任何容器 GUI）也必须暂停：
  // windowClick 实际作用在 openContainer 上，但发包用的是 inventoryContainer.containerId，
  // 此时点击会落到错误的槽位并被服务器回滚，形成无限重试把 isMoved() 卡死。
         this.checkStaleContainer();
         boolean externalContainer = mc.gui.screen() instanceof ContainerScreen || mc.player.containerMenu != mc.player.inventoryMenu;
         if (externalContainer) {
            this.containerOpenTime = System.currentTimeMillis();
         }

         this.usingTicks = mc.player.isUsingItem() ? 0 : ++this.usingTicks;
         this.moved = false;
         this.attackTicks++;
         this.placeTicks++;
  // 右键容器后 300ms 内没等到窗口（被保护/被吞）就解除等待，不会一直卡着不整理。
         if (this.waitingWindow && this.windowOpenTimer.hasTimeElapsed(300L)) {
            this.waitingWindow = false;
         }

  // 关箱后等 Start Delay：刚偷完的物品确认/重发还没落定，立刻整理会按过期内容丢错东西。
         boolean containerSettling = System.currentTimeMillis() - this.containerOpenTime < this.startDelay.getValue().longValue();
         boolean usingSlowItem = this.noUsing.get() && isUsingSlowItem();
  // AutoGapple 吃的时候把 ArmorBreaker 的换武器包攒着不发，本模块的点击却直接发出：服务器先执行丢弃时
  // 槽里还是换手前的物品（常常是最好的剑）。吃的期间加一个来回都不整理。
         AutoGapple autoGapple = this.getModule(AutoGapple.class);
         if (autoGapple != null && autoGapple.isEnabled() && autoGapple.isEating()) {
            this.gappleBufferTime = System.currentTimeMillis();
         }

         boolean gappleSettling = System.currentTimeMillis() - this.gappleBufferTime < Math.max(300L, this.currentPing() * 2L + 100L);
  // Empty armor slots take priority over block refills and all ordinary sorting delays.
         if (!externalContainer && !containerSettling && !this.waitingWindow && this.equipBrokenArmor()) {
            this.gate("equip broken armor");
            return;
         }
         if (!externalContainer
            && !containerSettling
            && !gappleSettling
            && !usingSlowItem
            && !this.waitingWindow
            && !(this.noAction.get() && (this.usingTicks < 5 || this.attackTicks < 10))
            && !(this.mode.is("Open Inv") && !(mc.gui.screen() instanceof InventoryScreen))
            && this.scaffoldGroundRefill()) {
            this.gate("scaffold ground refill");
            return;
         }

         if (this.noAction.get() && (this.placeTicks < 10 || this.usingTicks < 5 || this.attackTicks < 10)
            || externalContainer
            || containerSettling
            || gappleSettling
            || usingSlowItem
            || this.waitingWindow) {
  // 互砍/放方块/吃东西时整理暂停，但身上盔甲被打碎（盔甲槽变空）必须立刻补上。
            if (!externalContainer && !this.waitingWindow && this.equipBrokenArmor()) {
               this.gate("paused, equip broken armor");
               return;
            }

            this.gate("paused: " + (this.waitingWindow ? "waitingWindow " : "") + (containerSettling ? "containerSettling " : "")
               + (gappleSettling ? "gappleSettling " : "") + (usingSlowItem ? "usingSlowItem " : "")
               + (this.noAction.get() && (this.placeTicks < 10 || this.usingTicks < 5 || this.attackTicks < 10)
                  ? "noAction(place=" + this.placeTicks + " use=" + this.usingTicks + " atk=" + this.attackTicks + ")" : "")
               + (externalContainer ? " externalContainer" : ""));
            this.closeInventory();
            return;
         }

         if (this.nextClick > 0L && !this.timerUtil.hasTimeElapsed(this.nextClick)) {
            this.moved = true;
            this.gate("click delay");
            return;
         }

         if (this.mode.is("Open Inv") && !(mc.gui.screen() instanceof InventoryScreen)) {
            this.gate("OpenInv: inventory not open");
            return;
         }

  // 补碎甲优先于丢弃/换槽，也不受失效锁影响（它有自己的重试间隔）。
         if (this.equipBrokenArmor()) {
            this.gate("equip broken armor");
            return;
         }

         this.gate("sorting");
         this.sortPass();
  // 延迟为 0 时同一 tick 内连续整理：每次点击后按客户端预测重新规划，直到没事可做或用完本 tick 的点击数。
         for (int pass = 1; pass < this.clicksPerTick.getValue().intValue()
            && this.moved
            && this.nextClick <= 0L
            && !this.armorChangedThisTick
            && mc.player.containerMenu == mc.player.inventoryMenu
            && mc.player.containerMenu.getCarried().isEmpty(); pass++) {
            this.moved = false;
            this.sortPass();
         }
      }
   }

  /** 一次整理规划：最多执行一个动作（点击后槽位快照失效，直接返回）。 */
   private void sortPass() {

  // 动作失效检测：上一次点击执行后背包签名没有变化，说明点击被服务器回滚或根本没有生效。
  // 以前连续 3 次无效就锁住整个模块 5 秒——一个永远丢不掉的物品（服务器禁止丢弃的小游戏道具）每 tick 都排在最前面，
  // 锁一解开又是它，其他整理全被它饿死（"有时候不整理背包"）。现在只保留换槽目标的锁槽记忆。
      long invSignature = this.inventorySignature();
      if (this.pendingActionCheck) {
         this.pendingActionCheck = false;
         if (invSignature == this.actedSignature && this.lastMoveTarget >= 0 && this.lastMoveTarget < 9) {
  // 换入快捷栏的点击被回滚：这个目标槽多半被服务器锁住，一段时间内改用替代槽位，不在同一个槽上死磕
            this.blockedHotbarUntil[this.lastMoveTarget] = System.currentTimeMillis() + BLOCKED_SLOT_MS;
         }
      }

      this.actedSignature = invSignature;

  // Consolidate before enforcing stack limits, so two partial stacks are not discarded
  // when they fit into one retained stack. A merge invalidates every planned source.
      if (this.stackMerge.get()) {
         this.mergeStacks();
         if (this.moved) {
            return;
         }
      }

  // 副手（只在服务端真的有副手时）：先于丢弃，免得要放进副手的东西被当成多余的丢掉
      this.manageOffhand();
      if (this.moved) {
         return;
      }

      BestSlots best = this.precomputeBestSlots();
      byte var6 = 40;
      int var7 = -1;
      int var8 = -1;
      int var9 = -1;
      int var10 = -1;
      int var11 = -1;
      int var12 = -1;
      int var13 = -1;
      int var14 = -1;
      int var15 = -1;
      int var16 = -1;
      int var17 = -1;
      int var18 = -1;
      int var19 = -1;
      int var20 = -1;
      ArrayList<Integer> var21 = new ArrayList<>();
      ArrayList<Integer> var22 = new ArrayList<>();
      ArrayList<Integer> var23 = new ArrayList<>();
      ArrayList<Integer> var24 = new ArrayList<>();
      ArrayList<Integer> var25 = new ArrayList<>();
      ArrayList<Integer> var26 = new ArrayList<>();
      ArrayList<Integer> arrowSlots = new ArrayList<>();
      ArrayList<Integer> oreSlots = new ArrayList<>();
      ArrayList<Integer> knockbackBallSlots = new ArrayList<>();
      ArrayList<Integer> pearlSlots = new ArrayList<>();
      HashSet<Integer> var27 = new HashSet<>();
      int rodBest = -1;
      HashMap<Item, Integer> modernBest = new HashMap<>();
  // 副手（40）里的那一件也参与"只留最好的一个"：副手已有盾牌/鱼竿时背包里同类的算多余
      ItemStack offhandStack = mc.player.getInventory().getItem(Inventory.SLOT_OFFHAND);
      if (offhandStack.getItem() instanceof FishingRodItem) {
         rodBest = Inventory.SLOT_OFFHAND;
      } else if (isModernKeepItem(offhandStack) && this.keepsModernItem(offhandStack)) {
         modernBest.put(offhandStack.getItem(), Inventory.SLOT_OFFHAND);
      }

      for (int var5 = 0; var5 < var6; var5++) {
         ItemStack var4 = mc.player.getInventory().getItem(var5);
  // stackSize<=0 的残留栈（Scaffold 放完最后一块后客户端不会立刻置空）当作空槽，见下方丢弃循环的说明。
         if (var4 != null && var4.getCount() > 0) {
            Item var3 = var4.getItem();
  // 所有剑都要进候选：isValidFast 只认最好的那一把，以前 Keep Multi Sword 拿到的列表只有一把剑，数量设置从来没生效
            if (InventoryUtil.isSword(var4)) {
               var21.add(var5);
            }
            if (this.isValidFast(var4, var5, best) || this.saveArmor.get() && InventoryUtil.isArmor(var4)) {
               if ((this.autoArmor.get() || this.saveArmor.get()) && InventoryUtil.isArmor(var4)) {
                  double var44 = best.armorScore[var5];
                  switch (armorType(var4)) {
                     case 0:
                        var23.add(var5);
                        if (var10 == -1 || var44 > best.armorScore[var10]) {
                           var10 = var5;
                        }
                        break;
                     case 1:
                        var24.add(var5);
                        if (var11 == -1 || var44 > best.armorScore[var11]) {
                           var11 = var5;
                        }
                        break;
                     case 2:
                        var25.add(var5);
                        if (var12 == -1 || var44 > best.armorScore[var12]) {
                           var12 = var5;
                        }
                        break;
                     case 3:
                        var26.add(var5);
                        if (var13 == -1 || var44 > best.armorScore[var13]) {
                           var13 = var5;
                        }
                  }
               } else if (!var4.is(ItemTags.SHOVELS)) {
                  if (InventoryUtil.isSword(var4)) {
                     var14 = best.swordSlot;
                  } else if (InventoryUtil.isPickaxe(var4)) {
                     var16 = best.pickaxeSlot;
                  } else if (InventoryUtil.isAxe(var4)) {
                     var17 = best.axeSlot;
                  } else if (InventoryUtil.isOre(var4)) {
                     oreSlots.add(var5);
                  } else if (isKnockbackBall(var4)) {
                     knockbackBallSlots.add(var5);
                  } else if (var4.is(ItemTags.ARROWS)) {
                     arrowSlots.add(var5);
                  } else if (var3 instanceof FishingRodItem) {
  // 只留一根：耐久最高的
                     if (rodBest == -1 || durabilityLeft(var4) > durabilityLeft(mc.player.getInventory().getItem(rodBest))) {
                        rodBest = var5;
                     }
                  } else if (var4.is(Items.TOTEM_OF_UNDYING)) {
                     var27.add(var5);
                  } else if (isModernKeepItem(var4)) {
                     Integer cur = modernBest.get(var3);
                     if (cur == null || modernScore(var4) > modernScore(mc.player.getInventory().getItem(cur))) {
                        modernBest.put(var3, var5);
                     }
                  } else if (var3 instanceof EnderpearlItem) {
                     pearlSlots.add(var5);
                  } else if (var3 instanceof BlockItem) {
                     if (!InventoryUtil.isOre(var4)) {
                        var22.add(var5);
                        if (var18 == -1) {
                           var18 = var5;
                        } else {
                           ItemStack var38 = mc.player.getInventory().getItem(var18);
                           if (var4.getCount() > var38.getCount()) {
                              var18 = var5;
                           } else if (var4.getCount() == var38.getCount() && Item.getId(var4.getItem()) > Item.getId(var38.getItem())) {
                              var18 = var5;
                           }
                        }
                     }
                  } else if (InventoryUtil.isPotion(var4)) {
                     if (var19 == -1) {
                        var19 = var5;
                     } else {
                        ItemStack curPotionStack = mc.player.getInventory().getItem(var19);
                        int curPotionId = firstPotionId(curPotionStack);
                        int newPotionId = firstPotionId(var4);
                        boolean curProvidesNewEffect = PlayerUtil.goodPotion(curPotionId) && !hasFirstPotionEffect(curPotionStack);
                        boolean newProvidesNewEffect = PlayerUtil.goodPotion(newPotionId) && !hasFirstPotionEffect(var4);
                        if (newProvidesNewEffect != curProvidesNewEffect) {
                           if (newProvidesNewEffect) {
                              var19 = var5;
                           }
                        } else {
                           int curRanking = PlayerUtil.potionRanking(curPotionId);
                           int newRanking = PlayerUtil.potionRanking(newPotionId);
                           if (newRanking != curRanking) {
                              if (newRanking > curRanking) {
                                 var19 = var5;
                              }
                           }
                        }
                     }
                  } else if (InventoryUtil.isFood(var4)) {
                     boolean var28 = InventoryUtil.isGoldenApple(var4);
                     if (var28) {
                        var27.add(var5);
                        if (var20 == -1) {
                           var20 = var5;
                        } else {
                           ItemStack curFoodStack = mc.player.getInventory().getItem(var20);
                           int curCategory = foodCategory(curFoodStack.getItem());
                           int newCategory = foodCategory(var3);
                           float curSaturation = curFoodStack.get(DataComponents.FOOD).saturation();
                           float newSaturation = var4.get(DataComponents.FOOD).saturation();
                           if (newCategory != curCategory) {
                              if (newCategory > curCategory) {
                                 var20 = var5;
                              }
                           } else if (newSaturation != curSaturation) {
                              if (newSaturation > curSaturation) {
                                 var20 = var5;
                              }
                           } else if (var4.getCount() > curFoodStack.getCount()) {
                              var20 = var5;
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      HashSet<Integer> var37 = new HashSet<>();
      if (var14 != -1) {
         var37.add(var14);
      }

  // Keep Multi Sword：按材质保留数量 + 附魔/无附魔各保底一把多留几把；关着时只留最好的一把
      Set<Integer> extraSwords = this.keepMultiSword.get() ? this.multiKeptSwords(var21, var14) : Set.of();
      var37.addAll(extraSwords);

  // ArmorBreaker 在这些剑/斧之间轮换：梯子里的武器不丢。没开 Keep Multi Sword 时只保护最好的那把剑（斧照旧），
  // 否则同材质的附魔/无附魔剑伤害不同，都算梯子的一级，会一直多留一把钻石剑。
      NewArmorBreaker armorBreaker = this.getModule(NewArmorBreaker.class);
      if (armorBreaker != null && armorBreaker.isEnabled()) {
         Set<Integer> ladderSlots = armorBreaker.ladderSlots();
         int bestSword = var14;
  // 梯子里的剑也受保留数量限制：附魔等级不同的钻石剑每把都是梯子的一级，不裁掉的话 Diamond Sword Keep 2 也会留四五把
         ladderSlots.removeIf(ls -> ls != bestSword && !extraSwords.contains(ls) && InventoryUtil.isSword(mc.player.getInventory().getItem(ls)));
         var37.addAll(ladderSlots);
         var27.addAll(ladderSlots);
      }

      var27.addAll(var37);
      if (this.saveArmor.get()) {
         this.keepSpareArmor(var23, var10, 39, var27, best.armorScore);
         this.keepSpareArmor(var24, var11, 38, var27, best.armorScore);
         this.keepSpareArmor(var25, var12, 37, var27, best.armorScore);
         this.keepSpareArmor(var26, var13, 36, var27, best.armorScore);
      }

      if (!var22.isEmpty()) {
         var27.addAll(var22);
      }

      if (!arrowSlots.isEmpty()) {
         var27.addAll(arrowSlots);
      }

      if (!oreSlots.isEmpty()) {
         var27.addAll(oreSlots);
      }

      if (!knockbackBallSlots.isEmpty()) {
         var27.addAll(knockbackBallSlots);
      }

      if (!pearlSlots.isEmpty()) {
         var27.addAll(pearlSlots);
         for (int keptSlot : pearlSlots) {
            if (var8 == -1 || keptSlot < var8) {
               var8 = keptSlot;
            }
         }
      }

      Stream.of(var10, var11, var12, var13, var14, var16, var17, var18, var19, var20, rodBest).filter(var0 -> var0 != -1).forEach(var27::add);
      var27.addAll(modernBest.values());
      Set<Integer> bucketSlots = this.retainedBucketSlots();
      var27.addAll(bucketSlots);
      var9 = this.preferredBucketSlot(bucketSlots, false);
      int lavaBucketSource = this.preferredBucketSlot(bucketSlots, true);

  // 自定义面板的规则：快捷栏布局选中的物品、"一定保留"的物品都不丢；"见到就丢"的物品不管上面怎么判都丢（保留规则优先）
      int[] layoutPlan = this.eval().planHotbar(mc.player.getInventory());
      HashSet<Integer> layoutSources = new HashSet<>();
      for (int planned : layoutPlan) {
         if (planned >= 0) {
            layoutSources.add(planned);
         }
      }
      var27.addAll(layoutSources);
      HashSet<Integer> forcedToss = new HashSet<>();
      for (int i = 0; i < 36; i++) {
         ItemStack ruleStack = mc.player.getInventory().getItem(i);
         if (ruleStack.isEmpty() || ruleStack.getCount() <= 0) {
            continue;
         }
         if (this.eval().tossMatches(ruleStack) && !layoutSources.contains(i)) {
  // 见到就丢优先于保留规则（旧的实现里 Keep 先判，Toss 里写了东西也永远不生效）
            forcedToss.add(i);
         } else if (this.eval().keepMatch(ruleStack) == null && this.ruleKeeps(ruleStack)) {
            var27.add(i);
         }
      }
  // Keep 规则（可带数量）：不限数量的全留；设了数量的按好坏留够数量，多出来的整组丢掉
      this.applyKeepAmounts(layoutSources, var27, forcedToss);
      var27.removeAll(forcedToss);

      boolean blockAction = this.blockActionActive();
      for (int var36 = 0; var36 < var6; var36++) {
         ItemStack var35;
         if (forcedToss.contains(var36)) {
            ItemStack tossStack = mc.player.getInventory().getItem(var36);
            if (!(blockAction && var36 == mc.player.getInventory().getSelectedSlot() && InventoryUtil.isBlock(tossStack))) {
               this.throwDbg(var36, "toss rule");
  // 规则点名要丢的甲（Toss 或 Keep 超额）直接丢，不再被"该部位最好的一件"拦下。
               this.throwItem(var36, true);
            }
            if (this.moved) {
               return;
            }
            continue;
         }
  // 1. 不丢 stackSize<=0 的残留栈：Scaffold 直接调 onPlayerRightClick 放方块，放完最后一块后客户端槽里会留一个
  //  数量为 0 的 BlockItem（isGoodBlockStack 判无效），而服务器那边该槽已空。此时若 Scaffold/本模块刚把新的一组方块
  //  换进这个槽，服务器按槽号执行丢弃，就把刚换进来的整组方块丢出去了（"换方块时误丢方块"）。
  // 2. Scaffold/Clutch 工作时不丢正在手持（含 spoof 的真实槽）的方块：Scaffold 认的方块（如沙子）InvManager 可能判为无用。
  // 36..39 是身上的盔甲：不直接丢（丢了槽位要空一个来回，"No Armor Near Players" 时还会一直空着），由 equipItem 换下来
         if (var36 < 36
            && !var27.contains(var36)
            && !(var35 = mc.player.getInventory().getItem(var36)).isEmpty()
            && var35.getCount() > 0
            && !(blockAction && var36 == mc.player.getInventory().getSelectedSlot() && InventoryUtil.isBlock(var35))) {
            Item var34 = var35.getItem();
            if (InventoryUtil.isOre(var35)) {
               this.throwItem(var36);
            } else if (var34 instanceof BucketItem) {
               this.throwItem(var36);
            } else if (!(var34 instanceof SnowballItem) && !(var34 instanceof EggItem) && !(var34 instanceof net.minecraft.world.item.WindChargeItem)) {
               if (var34 instanceof EnderpearlItem) {
                  this.throwItem(var36);
               }

               if (InventoryUtil.isSword(var35)) {
                  if (!var37.contains(var36)) {
                     this.throwItem(var36);
                  }
               } else {
                  if (var34 instanceof BowItem) {
                     var15 = best.bowSlot;
                  }

                  if (var34 instanceof BlockItem) {
                     this.throwItem(var36);
                  } else if (var35.is(ItemTags.ARROWS)) {
                     this.throwItem(var36);
                  } else if (var34 instanceof FishingRodItem || isModernKeepItem(var35)) {
  // 多出来的鱼竿/盾牌/弩/三叉戟/重锤（最好的那个已在保留集合里）
                     this.throwItem(var36);
                  } else if (var35.is(ItemTags.SHOVELS) || !this.isValidFast(var35, var36, best)) {
                     this.throwItem(var36);
                  } else if (InventoryUtil.isFood(var35) && !InventoryUtil.isGoldenApple(var35)) {
                     this.throwItem(var36);
                  }
               }
            } else {
  // var7 指向的堆叠可能在本 tick 刚被 throwItem 整组丢掉（槽位已同步置空），
  // 直接读 stackSize 会 NPE 并被事件总线静默吞掉，导致整 tick 的移动/装备逻辑全部跳过。
               ItemStack curThrowable = var7 == -1 ? null : mc.player.getInventory().getItem(var7);
               if (var7 == -1 || curThrowable == null || var35.getCount() > curThrowable.getCount()) {
                  var7 = var36;
                  this.throwItem(var36);
               } else if (var35.getCount() == curThrowable.getCount() && var36 == this.defaultHotbarSlot(6)) {
                  var7 = var36;
               }
            }
         }
  // A successful click invalidates the source slots in this plan, even with zero delay.
         if (this.moved) {
            return;
         }
      }

      boolean near = this.playerNearby();
      if (this.autoArmor.get()) {
         if (var10 != -1 && var10 != 39 && (!near || !this.isArmorSlotFilled(0))) {
            this.equipItem(var10);
         }

         if (var11 != -1 && var11 != 38 && (!near || !this.isArmorSlotFilled(1))) {
            this.equipItem(var11);
         }

         if (var12 != -1 && var12 != 37 && (!near || !this.isArmorSlotFilled(2))) {
            this.equipItem(var12);
         }

         if (var13 != -1 && var13 != 36 && (!near || !this.isArmorSlotFilled(3))) {
            this.equipItem(var13);
         }
      }

  // 换甲后本 tick 的槽位快照已过期；零延迟时也要下一 tick 重新规划，避免继续按旧槽号整理。
      if (this.armorChangedThisTick) {
         return;
      }

      if (!this.startMove) {
         this.startMove = true;
      }

  // 同一 tick 内一个快捷栏槽位只能被一个类别占用；否则两个类别（如默认的 MobEffects Slot 与
  // Pickaxe Slot 都是 8）会每 tick 互相把对方换出，导致 isMoved() 恒为 true 并卡死 ChestStealer。
      HashSet<Integer> claimedHotbar = new HashSet<>();
      int[] targets = {
            this.defaultHotbarSlot(0), this.defaultHotbarSlot(1), this.defaultHotbarSlot(2), this.defaultHotbarSlot(3),
            this.defaultHotbarSlot(4), this.defaultHotbarSlot(5), this.defaultHotbarSlot(6), this.defaultHotbarSlot(7),
            this.defaultHotbarSlot(8), this.defaultHotbarSlot(9), this.defaultHotbarSlot(10), this.defaultHotbarSlot(11)
      };
      int[] sources = {var14, var15, var16, var17, var19, var20, var7, var9, var8, var18, rodBest < 36 ? rodBest : -1, lavaBucketSource};
      this.reservedHotbar = this.reservedHotbarSlots(targets, sources);
  // 面板里指定了的快捷栏格子先放，并占住这些格子：下面的类别目标撞上时走替代槽位，不会和布局来回互换
      for (int hotbar = 0; hotbar < 9; hotbar++) {
         if (layoutPlan[hotbar] >= 0) {
            claimedHotbar.add(hotbar);
            this.reservedHotbar.add(hotbar);
         }
      }
      for (int hotbar = 0; hotbar < 9; hotbar++) {
         int planned = layoutPlan[hotbar];
         if (planned < 0 || planned == hotbar || this.isHotbarBlocked(hotbar)) {
            continue;
         }
         this.moveToHotbar(planned, hotbar);
         if (this.moved) {
            return;
         }
      }
      for (int category = 0; category < sources.length; category++) {
         if (sources[category] == -1 || layoutSources.contains(sources[category])) {
            continue;
         }
         if (category == 9 && this.isEnabled(Scaffold.class)) {
            this.refillScaffoldBlocks(sources[category], claimedHotbar);
         } else {
            this.moveItemToSlot(sources[category], targets[category], claimedHotbar);
         }
         if (this.moved) {
            return;
         }
      }

      if (!this.moved && this.stowDuplicates.get()) {
         this.stowDuplicates(claimedHotbar);
      }

      if (this.canOpenInventory() && !this.moved) {
         this.closeInventory();
         this.startMove = false;
      }
   }

  /**
  * 残留容器自愈：openContainer 只在 AbstractContainerScreen.initGui 里赋值、在 closeScreen 里复位。若箱子界面被别的界面直接顶掉
  * （传送门、服务器弹出的告示牌/书本、displayGuiScreen 换屏等，没走 closeScreen），openContainer 会一直停在那个箱子上，
  * 上面的外部容器判断就永远成立，本模块从此不再整理（"有时候 InvManager 失效"）。
  * 当前界面已不是任何 AbstractContainerScreen 却仍挂着外部容器超过几 tick 时，按原版关窗流程复位：发 C0D 让服务器也关掉它，再改回玩家背包。
  */
   private void checkStaleContainer() {
      if (mc.player.containerMenu == mc.player.inventoryMenu || mc.gui.screen() instanceof AbstractContainerScreen) {
         this.staleContainerTicks = 0;
         return;
      }

  // ChestStealer Silent 拿箱子时没有界面，但窗口是它在用的：以前 5 tick 后就被当成残留容器关掉，
  // 拿到一半（常在等服务器重发时）箱子被关，剩下的漏拿，再开一次才拿到。它自己会关箱，这里最多给 10 秒兜底。
      ChestStealer stealer = this.getModule(ChestStealer.class);
  // 不只 Silent：界面被别的东西关掉（如锁鼠标）时窗口仍由 ChestStealer 在拿，它拿完会自己关。
      boolean silentSteal = stealer != null && stealer.isEnabled()
         && stealer.getStealableSize(mc.player.containerMenu) > 0;
      if (++this.staleContainerTicks < (silentSteal ? 200 : 5)) {
         return;
      }

      wtf.moonlight.Client.LOGGER.info("[InvManager] close stale container {} ({}){}", mc.player.containerMenu.containerId,
         mc.player.containerMenu.getClass().getSimpleName(), silentSteal ? " after 10s silent steal" : "");
      this.staleContainerTicks = 0;
      mc.getConnection().send(new ServerboundContainerClosePacket(mc.player.containerMenu.containerId));
      mc.player.containerMenu = mc.player.inventoryMenu;
   }

   private boolean canOpenInventory() {
      return this.isEnabled(InvMove.class) && !(mc.gui.screen() instanceof InventoryScreen);
   }

   private boolean playerNearby() {
      if (!this.noArmorNearPlayers.get()) {
         return false;
      }

  // 不用 PlayerUtil.getTarget：KillAura 有目标时它不看距离直接返回，整场战斗都会被当成"附近有人"而一直不换甲
      float range = this.noArmorRange.getValue();
      AntiBot antiBot = this.getModule(AntiBot.class);
      for (Player player : mc.level.players()) {
         if (player != mc.player
            && !PlayerUtil.isInTeam(player)
            && (!antiBot.isEnabled() || !antiBot.bots.contains(player))
            && mc.player.distanceTo(player) <= range) {
            return true;
         }
      }

      return false;
   }

   private boolean isArmorSlotFilled(int armorType) {
      return InventoryUtil.isArmor(mc.player.getInventory().getItem(39 - armorType));
   }

   private static int armorType(ItemStack stack) {
      Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
      if (equippable == null) {
         return -1;
      }

      EquipmentSlot slot = equippable.slot();
  // 1.8 ItemArmor.armorType: 0 helmet .. 3 boots; inventory index of the worn piece = 39 - type (36 feet .. 39 head)
      return slot == EquipmentSlot.HEAD ? 0 : slot == EquipmentSlot.CHEST ? 1 : slot == EquipmentSlot.LEGS ? 2 : slot == EquipmentSlot.FEET ? 3 : -1;
   }

   private static boolean hasFirstPotionEffect(ItemStack stack) {
      java.util.Iterator<MobEffectInstance> iterator = potionEffects(stack).iterator();
      return iterator.hasNext() && mc.player.hasEffect(iterator.next().getEffect());
   }

  /**
  * Scaffold 开着时的补方块。日志里每次"快捷栏方块用完 → 把背包里的一组换进 Block Slot"之后，接下来几块都被 Grim 取消、
  * 随后回弹：换进的正是服务端手持的那一槽（Scaffold spoof 着它），而且是在空中疾跑时（点击前后包着 C0B 停/启疾跑）。
  * 改成：
  * <ul>
  * <li>只在落地时补，空中不点背包；</li>
  * <li>Block Slot 剩 <=3 时按 Legacy 直接换上更多的一组；否则备用组放进另一个空槽，手持组用完由 Scaffold 切过去；</li>
  * <li>提前补：快捷栏里除了手上那组没有别的方块就补一组备用，不等用完。</li>
  * </ul>
  */
   private void refillScaffoldBlocks(int sourceSlot, Set<Integer> claimed) {
      int[] plan = this.scaffoldRefillPlan(claimed);
      if (plan == null) {
         return;
      }

      if (!mc.player.onGround()) {
         this.refillDbg("waiting for ground: " + plan[0] + " -> hotbar " + plan[1]);
         return;
      }

      if (this.moved && this.nextClick > 0L) {
         return; // 本 tick 已发过别的点击，下一次再补
      }

      this.moveToHotbar(plan[0], plan[1]);
      if (!this.moved) {
         this.refillDbg("refill click not sent: " + plan[0] + " -> hotbar " + plan[1]);
      } else {
         this.lastRefillDbg = "";
      }
   }

  /** Scaffold 落地预测最多看多少 tick（满跳滞空约 12 tick）。 */
   private static final int GROUND_PREDICT_TICKS = 20;

  /**
  * Scaffold 开着、需要补方块时，按 Scaffold 的落地预测安排点击：
  * <ul>
  * <li>落地那一 tick 先补方块，排在丢弃/换甲/换槽之前，也不受 No Action 的"放方块后暂停"限制（Scaffold 每 tick 都在放，
  * placeTicks 永远不到 10，以前开着 No Action 搭路时根本补不上）；</li>
  * <li>预测再过几 tick 就落地、而这几 tick 内发别的点击会让点击间隔拖过落地那一 tick 时，先不发别的点击，把额度留给落地；
  * 碎甲照补（来得及在落地前走完 Equip Delay 才补）。</li>
  * </ul>
  * @return true = 本 tick 已处理（补了方块或在给落地留额度），调用方直接结束本 tick
  */
   private boolean scaffoldGroundRefill() {
      Scaffold scaffold = this.getModule(Scaffold.class);
      if (scaffold == null || !scaffold.isEnabled() || !mc.player.containerMenu.getCarried().isEmpty()) {
         return false;
      }

      int[] plan = this.scaffoldRefillPlan(new HashSet<>());
      if (plan == null) {
         return false;
      }

      int land = scaffold.predictGroundTicks(GROUND_PREDICT_TICKS);
      if (land == 0) {
         if (this.nextClick > 0L && !this.timerUtil.hasTimeElapsed(this.nextClick)) {
            return false;
         }

         if (this.canOpenInventory()) {
            this.openInventory();
         }

         this.moveToHotbar(plan[0], plan[1]);
  // 没点出去（来源/目标槽还有在途点击等）就照常整理，下次落地再补
         return this.moved;
      }

      if (land < 0) {
         return false;
      }

      long maxDelay = Math.max(this.moveDelay.getValue().longValue(), Math.max(this.throwDelay.getValue().longValue(), this.equipDelay.getValue().longValue()));
      long untilLand = land * 50L;
      if (untilLand > maxDelay + 50L) {
         return false; // 离落地还远，现在发别的点击，落地前间隔就走完了
      }

      if (untilLand > this.equipDelay.getValue().longValue()) {
         this.equipBrokenArmor();
      }

      return true;
   }

   private static final int BLOCK_REFILL_AT = 3;

  /**
  * Scaffold 要补的一组方块：{来源槽, 目标快捷栏槽}。Block Slot 剩 <=3 个时按 Legacy 行为直接换上更多的一组；
  * 否则只在快捷栏没有备用组时提前补一组。快捷栏里已有的方块槽会记进 claimed，别的类别不去占。
  */
   private int[] scaffoldRefillPlan(Set<Integer> claimed) {
      int held = mc.player.getInventory().getSelectedSlot();
      int real = SpoofSlotComponent.getRealSlot();
      if (wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(mc.player.getInventory().getItem(held))) {
         claimed.add(held);
      }

      int preferred = this.defaultHotbarSlot(9);
  // <=3 补货的目标：Scaffold 正在用的那一槽（spoof 时就是 selectedSlot）。以前只看 Block Slot 设置的槽，
  // Scaffold（Most Blocks / 最后一个方块槽）拿的是别的槽时手上那组用到 <=3 也不补。
  // 手上不是方块（含放完最后一块的 0 数量残留栈）时退回 Block Slot。
      ItemStack heldStack = mc.player.getInventory().getItem(held);
      int active = heldStack.getCount() > 0 && wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(heldStack) ? held
         : preferred >= 0 ? preferred : held;
      if (active >= 0 && active < 9) {
         ItemStack current = mc.player.getInventory().getItem(active);
         if (current.getCount() <= 0 || wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(current)) {
            int have = Math.max(0, current.getCount());
            if (have <= BLOCK_REFILL_AT) {
               int sourceSlot = -1;
               int best = have;
               for (int slot = 0; slot < 36; slot++) {
                  if (slot == active || slot == held || slot == real || slot < 9 && this.isHotbarBlocked(slot)) {
                     continue;
                  }

                  ItemStack stack = mc.player.getInventory().getItem(slot);
                  if (wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(stack) && stack.getCount() > best) {
                     best = stack.getCount();
                     sourceSlot = slot;
                  }
               }

               if (sourceSlot != -1) {
                  claimed.add(active);
                  return new int[]{sourceSlot, active};
               }

               this.refillDbg("hotbar " + active + " has " + have + " blocks, no bigger block stack in inventory");
            }
         }
      }

  // 已有备用的一组：只算 >3 个的。以前快捷栏别处只剩 1、2 个方块也当成备用，背包里的整组就不补上来
      boolean hasSpare = false;
      for (int hotbar = 0; hotbar < 9; hotbar++) {
         ItemStack stack = mc.player.getInventory().getItem(hotbar);
         if (hotbar != held && wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(stack)) {
            claimed.add(hotbar);
            hasSpare |= stack.getCount() > BLOCK_REFILL_AT;
         }
      }

      if (hasSpare) {
         return null;
      }

  // 备用的从主背包里找最大的一组
      int sourceSlot = -1;
      int best = 0;
      for (int slot = 9; slot < 36; slot++) {
         ItemStack stack = mc.player.getInventory().getItem(slot);
         if (wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(stack) && stack.getCount() > best) {
            best = stack.getCount();
            sourceSlot = slot;
         }
      }

      if (sourceSlot == -1) {
         return null;
      }

      int target = -1;
      if (preferred >= 0 && preferred < 9 && preferred != held && this.isFreeForBlocks(preferred, claimed)) {
         target = preferred;
      } else {
         for (int hotbar = 0; hotbar < 9; hotbar++) {
            if (hotbar != held && this.isFreeForBlocks(hotbar, claimed) && !this.reservedHotbar.contains(hotbar)) {
               target = hotbar;
               break;
            }
         }
      }

      if (target == -1) {
  // 快捷栏没有空槽：用背包里的整组换掉一个只剩 <=3 个的方块槽（不是手持槽）
         for (int hotbar = 0; hotbar < 9; hotbar++) {
            ItemStack stack = mc.player.getInventory().getItem(hotbar);
            if (hotbar != held && hotbar != real && !this.isHotbarBlocked(hotbar)
               && wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(stack)
               && stack.getCount() <= BLOCK_REFILL_AT && best > stack.getCount()) {
               target = hotbar;
               break;
            }
         }
      }

      if (target == -1) {
  // 快捷栏没有空槽：手上那组也用完了才在地面上换进手持槽（和玩家落地后自己补一样）
         ItemStack inHand = mc.player.getInventory().getItem(held);
         if (inHand == null || inHand.getCount() <= 0) {
            target = held;
         } else {
            return null;
         }
      }

      claimed.add(target);
      return new int[]{sourceSlot, target};
   }

  /** 快捷栏槽为空（含 Scaffold 放完最后一块留下的数量 0 残留栈），且没被别的类别占用。 */
   private boolean isFreeForBlocks(int hotbar, Set<Integer> claimed) {
      ItemStack stack = mc.player.getInventory().getItem(hotbar);
      return !claimed.contains(hotbar) && !this.isHotbarBlocked(hotbar) && (stack == null || stack.getCount() <= 0);
   }

   private void moveItemToSlot(int sourceSlot, int targetSlot, Set<Integer> claimed) {
      if (targetSlot < 0 || targetSlot > 8) {
         return;
      }

  // 槽位已被更高优先级类别占用 / 最近点击被服务器回滚过（锁槽）时不硬换，改走替代槽位，
  // 避免多个类别争抢同一快捷栏槽位反复互换，也避免卡在一个永远换不进去的槽位上。
      if (this.isHotbarBlocked(targetSlot) || !claimed.add(targetSlot)) {
         this.moveToFallbackSlot(sourceSlot, claimed);
         return;
      }

      if (sourceSlot == targetSlot) {
         return;
      }

      ItemStack source = mc.player.getInventory().getItem(sourceSlot);
      ItemStack dest = mc.player.getInventory().getItem(targetSlot);
      if (isEquivalentForSlot(source, dest)) {
         return;
      }

      this.moveToHotbar(sourceSlot, targetSlot);
   }

  /**
  * 目标槽里已有“等价”物品时不换，消除因耐久/数量此消彼长导致的来回对调：
  * 同种可堆叠物品；同类型工具且主评分（不计耐久）不低于来源；伤害不低于来源的剑；
  * 方块槽里已有足量（≥16 或不少于来源）的可用方块。
  */
   private static boolean isEquivalentForSlot(ItemStack source, ItemStack dest) {
  // 目标槽是数量 0 的残留栈（Scaffold 刚用完）时视为空槽，否则同种方块会被当成"已有"而不补货。
      if (source == null || dest == null || dest.getCount() <= 0) {
         return false;
      }

      if (isSameStackKind(source, dest)) {
         return true;
      }

      Item s = source.getItem();
      Item d = dest.getItem();
      if (InventoryUtil.isTool(source) && InventoryUtil.isTool(dest)) {
         return InventoryUtil.getToolType(source) == InventoryUtil.getToolType(dest) && toolPrimaryScore(dest) >= toolPrimaryScore(source);
      }

      if (InventoryUtil.isSword(source) && InventoryUtil.isSword(dest)) {
         return InventoryUtil.getItemDamage(dest) >= InventoryUtil.getItemDamage(source);
      }

      if (s instanceof BlockItem && d instanceof BlockItem) {
         return !InventoryUtil.isOre(dest)
            && InventoryUtil.isGoodBlockStack(dest)
            && (dest.getCount() >= 16 || dest.getCount() >= source.getCount());
      }

      return false;
   }

  /** 工具评分去掉耐久项（getToolScore 会减 itemDamage/10000），同材质同附魔的两把工具视为相同。 */
   private static double toolPrimaryScore(ItemStack stack) {
      return InventoryUtil.getToolScore(stack) + stack.getDamageValue() / 10000.0F;
   }

  /**
  * 目标槽不可用时的替代策略：物品已在快捷栏某个未被占用的槽 → 原地保留；
  * 否则放进一个空的、没有分配给任何类别、也没被锁的快捷栏槽。找不到就留在背包里，不做无效操作。
  */
   private void moveToFallbackSlot(int sourceSlot, Set<Integer> claimed) {
      if (sourceSlot < 9) {
  // 已在快捷栏：所在槽不是别的类别要用的就原地保留，不再来回搬
         if (!claimed.contains(sourceSlot) && !this.reservedHotbar.contains(sourceSlot)) {
            claimed.add(sourceSlot);
         }

         return;
      }

      for (int hotbar = 0; hotbar < 9; hotbar++) {
         if (!claimed.contains(hotbar)
            && !this.reservedHotbar.contains(hotbar)
            && !this.isHotbarBlocked(hotbar)
            && mc.player.getInventory().getItem(hotbar).isEmpty()) {
            claimed.add(hotbar);
            this.moveToHotbar(sourceSlot, hotbar);
            return;
         }
      }
   }

  /**
  * 本 tick 真正有物品要放的类别所配置的快捷栏槽位（0-based），替代槽位不会占用它们。
  * values 与 sources 一一对应，source = -1 表示该类别本 tick 没有物品，其槽位可被借用。
  */
   private Set<Integer> reservedHotbarSlots(int[] targets, int[] sources) {
      HashSet<Integer> slots = new HashSet<>();
      for (int i = 0; i < targets.length; i++) {
         if (sources[i] != -1 && targets[i] >= 0 && targets[i] <= 8) {
            slots.add(targets[i]);
         }
      }

      return slots;
   }

   private boolean isHotbarBlocked(int hotbar) {
      return this.blockedHotbarUntil[hotbar] > System.currentTimeMillis();
   }

   private void moveToHotbar(int sourceSlot, int hotbar) {
  // ArmorBreaker 轮换期间不碰武器、也不碰手持槽：以前打着打着把最好的剑换回 Sword Slot、把斧头塞进 Axe Slot，
  // 等于替它换了手持 → 服务端格挡被清（漏防），它刚换好的 attr 源也被覆盖（10-25 trace：换手后没跟格挡的 tick 大半是这里）
      if (this.weaponsBusy()) {
         ItemStack src = mc.player.getInventory().getItem(sourceSlot);
         ItemStack dst = hotbar >= 0 && hotbar < 9 ? mc.player.getInventory().getItem(hotbar) : null;
         int held = mc.player.getInventory().getSelectedSlot();
  // Scaffold 补方块（方块换进方块槽/空槽）不涉及武器，ArmorBreaker 刚换过刀也照补：
  // 以前打完架马上搭路，手持那组剩 <=3 时补货被这里拦下，一直用到空
         boolean blockRefill = this.isEnabled(Scaffold.class)
            && wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(src)
            && (dst == null || dst.getCount() <= 0 || wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(dst));
         if (!blockRefill && (hotbar == held || sourceSlot == held || isWeaponStack(src) || isWeaponStack(dst))) {
            if (this.isEnabled(Scaffold.class) && wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(src)) {
               this.refillDbg("ArmorBreaker busy: " + sourceSlot + " -> hotbar " + hotbar);
            }

            return;
         }
      }

      this.pendingMoveTarget = hotbar;
      this.moveItem(sourceSlot, hotbar);
      this.pendingMoveTarget = -1;
   }

  /**
  * 快捷栏里多出来的重复物品收进背包：某个已被类别占用的快捷栏槽已经放着同种物品时，
  * 其余快捷栏槽里的同种可堆叠物品 shift-click 进主背包（只在主背包有空位时，避免 shift-click 落回快捷栏变成空操作）。
  * 不动剑/工具等可损耗物品（ArmorBreaker 等依赖多把武器常驻快捷栏），不动当前手持/spoof 中的槽，
  * Scaffold/Clutch 工作时不动方块。
  */
   private void stowDuplicates(Set<Integer> claimed) {
      if (!this.hasEmptyMainSlot()) {
         return;
      }

      int held = mc.player.getInventory().getSelectedSlot();
      int realSlot = SpoofSlotComponent.getRealSlot();
      for (int hotbar = 0; hotbar < 9; hotbar++) {
         if (claimed.contains(hotbar) || hotbar == held || hotbar == realSlot || this.isHotbarBlocked(hotbar)) {
            continue;
         }

         ItemStack stack = mc.player.getInventory().getItem(hotbar);
         if (stack == null || stack.isEmpty() || stack.isDamageableItem() || this.blockActionActive() && InventoryUtil.isBlock(stack)) {
            continue;
         }

         for (int keep : claimed) {
            if (keep >= 0 && keep < 9 && isSameStackKind(stack, mc.player.getInventory().getItem(keep))) {
               if (this.canOpenInventory()) {
                  this.openInventory();
               }

               if (this.noShiftClick() ? this.invClick(this.firstEmptyMainSlot(), hotbar, 2) : this.invClick(this.slot(hotbar), 0, 1)) {
                  this.updateNextClick(this.sampleDelay(this.moveDelay));
               }

               return;
            }
         }
      }
   }

   private boolean hasEmptyMainSlot() {
      for (int i = 9; i < 36; i++) {
         if (mc.player.getInventory().getItem(i).isEmpty()) {
            return true;
         }
      }

      return false;
   }

   private static boolean isSameStackKind(ItemStack a, ItemStack b) {
      return a != null && b != null && !a.isEmpty() && !b.isEmpty() && ItemStack.isSameItemSameComponents(a, b);
   }

  /** 合并前置条件：玩家存活、不在箱子等外部容器交互、游标所在容器为玩家背包。 */
   private boolean canMerge() {
      return mc.player != null
         && !mc.player.isRemoved()
         && (mc.gui.screen() == null || mc.gui.screen() instanceof InventoryScreen)
         && mc.player.containerMenu == mc.player.inventoryMenu;
   }

  /** Scaffold/Clutch 这类依赖方块的功能工作时，暂停对方块的合并。 */
   private boolean blockActionActive() {
      return this.isEnabled(Scaffold.class) || Clutch.isWorking();
   }

  /** 寻找一对相同物品的半空堆，并在同一 tick 内原子完成：拿起 → 合并 → 归还余量。仅在 OpenInv 模式（背包已打开）下执行，避免静默游标点击导致物品落地。 */
   private void mergeStacks() {
      if (!this.mode.is("Open Inv") || !this.canMerge() || !mc.player.containerMenu.getCarried().isEmpty()) {
         return;
      }

      for (int var0 = 0; var0 < 36; var0++) {
         ItemStack var1 = mc.player.getInventory().getItem(var0);
         if (var1.isEmpty() || var1.getCount() >= var1.getMaxStackSize() || SelectorDetectionComponent.selector(var0)) {
            continue;
         }

         if (this.blockActionActive() && InventoryUtil.isBlock(var1)) {
            continue;
         }

         for (int var2 = var0 + 1; var2 < 36; var2++) {
            ItemStack var3 = mc.player.getInventory().getItem(var2);
            if (var3.isEmpty() || var3.getCount() >= var3.getMaxStackSize() || SelectorDetectionComponent.selector(var2)) {
               continue;
            }

            if (!isSameStackKind(var1, var3)) {
               continue;
            }

            if (!this.doMergeClick(var0)) {
               return;
            }
            if (!mc.player.inventoryMenu.getCarried().isEmpty()) {
               this.doMergeClick(var2);
            }
            if (!mc.player.containerMenu.getCarried().isEmpty()) {
               this.doMergeClick(var0);
            }

            this.updateNextClick(this.sampleDelay(this.moveDelay));
            return;
         }
      }
   }

   private boolean doMergeClick(int var1) {
      if (this.canOpenInventory()) {
         this.openInventory();
      }

      return this.invClick(this.slot(var1), 0, 0);
   }

  /** 单遍遍历玩家槽 0..39（容器顺序），预计算每类最优物品与评分缓存，避免逐槽重扫的 O(n²)。 */
   private BestSlots precomputeBestSlots() {
      BestSlots best = new BestSlots();

      for (int pass = 0; pass < 3; pass++) {
         int start = pass == 0 ? 36 : (pass == 1 ? 9 : 0);
         int end = pass == 0 ? 39 : (pass == 1 ? 35 : 8);

         for (int slot = start; slot <= end; slot++) {
            ItemStack stack = mc.player.getInventory().getItem(slot);
            if (stack.isEmpty()) {
               continue;
            }

            Item item = stack.getItem();
            if (InventoryUtil.isSword(stack)) {
               double score = InventoryUtil.getItemDamage(stack);
               int durability = stack.getMaxDamage() - stack.getDamageValue();
               best.swordScoreArr[slot] = score;
               if (score > best.swordScore || score == best.swordScore && durability > best.swordDurability) {
                  best.swordScore = score;
                  best.swordDurability = durability;
                  best.swordSlot = slot;
               }
            } else if (item instanceof BowItem) {
               int maxDamage = stack.getMaxDamage();
               double score = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(48), stack) * 5
                  + (maxDamage <= 0 ? 0.0 : (double)(maxDamage - stack.getDamageValue()) / maxDamage);
               best.bowScoreArr[slot] = score;
               if (score > best.bowScore) {
                  best.bowScore = score;
                  best.bowSlot = slot;
               }
            } else if (InventoryUtil.isTool(stack)) {
               int type = InventoryUtil.getToolType(stack);
               double score = InventoryUtil.getToolScore(stack);
               best.toolScore[slot] = score;
               if (type == 0 && score > best.pickaxeScore) {
                  best.pickaxeScore = score;
                  best.pickaxeSlot = slot;
               } else if (type == 1 && score > best.axeScore) {
                  best.axeScore = score;
                  best.axeSlot = slot;
               }
            } else if (InventoryUtil.isArmor(stack)) {
               double score = InventoryUtil.getArmorScore(stack);
               int armorType = armorType(stack);
               best.armorScore[slot] = score;
               if (score > best.armorBest[armorType]) {
                  best.armorBest[armorType] = score;
                  best.armorSlot[armorType] = slot;
               }
            }
         }
      }

      return best;
   }

  /** 复刻 InventoryUtil.isValid 的语义，但改用预计算结果，不再逐槽全量重扫。 */
   private boolean isValidFast(ItemStack stack, int slot, BestSlots best) {
      Item item = stack.getItem();
      if (item instanceof BlockItem) {
         return InventoryUtil.isGoodBlockStack(stack);
      } else if (InventoryUtil.isSword(stack)) {
         return slot == best.swordSlot;
      } else if (item instanceof BowItem) {
         return slot == best.bowSlot;
      } else if (InventoryUtil.isTool(stack)) {
         int type = InventoryUtil.getToolType(stack);
  // 只留最好的那把。以前是 best.score < getToolEfficiency(stack)：score 扣了耐久损耗、efficiency 没扣，
  // 最好那把一旦用出一点磨损，同材质的另一把就被判为"更好"而一直不丢（"平时会丢，偶尔不丢"）。
         if (type == 0) {
            return slot == best.pickaxeSlot;
         } else if (type == 1) {
            return slot == best.axeSlot;
         } else {
            return false;
         }
      } else if (InventoryUtil.isArmor(stack)) {
         return slot == best.armorSlot[armorType(stack)];
      } else if (InventoryUtil.isPotion(stack)) {
         return InventoryUtil.isBuffPotion(stack) || hasPotionEffects(stack);
      } else if (InventoryUtil.isFood(stack)) {
         return InventoryUtil.isGoodFood(stack);
      } else if (isKnockbackBall(stack)) {
         return true;
      } else if (item instanceof EnderpearlItem) {
         return true;
      } else {
         return InventoryUtil.isGoodItem(stack);
      }
   }

  /** 只留最好一个的 1.9+ 物品：盾牌/弩/三叉戟/重锤（不死图腾全留，不在这里）。 */
   private static boolean isModernKeepItem(ItemStack stack) {
      return stack != null && !stack.isEmpty()
         && (stack.is(Items.SHIELD) || stack.is(Items.CROSSBOW) || stack.is(Items.TRIDENT) || stack.is(Items.MACE));
   }

  /** InventoryUtil.isGoodItem 用：这个 1.9+ 物品按当前设置算不算有用。 */
   public boolean keepsModernItem(ItemStack stack) {
      if (stack.is(Items.TOTEM_OF_UNDYING)) {
         return true;
      } else if (stack.is(Items.SHIELD)) {
         return true;
      } else if (stack.is(Items.CROSSBOW) || stack.is(Items.TRIDENT) || stack.is(Items.MACE)) {
         return true;
      }

      return false;
   }

   private static int durabilityLeft(ItemStack stack) {
      return stack.isDamageableItem() ? stack.getMaxDamage() - stack.getDamageValue() : Integer.MAX_VALUE;
   }

  /** 同种 1.9+ 物品之间比较：附魔总等级优先，再看剩余耐久。 */
   static double modernScore(ItemStack stack) {
      int enchants = 0;
      for (var entry : stack.getEnchantments().entrySet()) {
         enchants += entry.getIntValue();
      }

      return enchants * 10000.0 + Math.min(9999, durabilityLeft(stack));
   }

  /**
  * 服务端真的有副手：协议 1.9+，而且不是服务端 Via 把 1.8 背包（45 格、没有副手）转出来的。
  * 1.8 服务器上往副手放东西只是客户端假象，服务器那边那件物品已经没了。
  */
   private static boolean serverHasOffhand() {
      return ProtocolUtil.isNewerThanOrEqual1_9() && !wtf.moonlight.util.LegacyCombat.isLegacyServer();
   }

  /** 背包里（0-35）应当放进副手的那一件，没有返回 -1。 */
   private int findOffhandSource(String want) {
      int held = mc.player.getInventory().getSelectedSlot();
      int real = SpoofSlotComponent.getRealSlot();
      int bestSlot = -1;
      double bestScore = Double.NEGATIVE_INFINITY;
      for (int i = 0; i < 36; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack.isEmpty() || i == held || i == real) {
            continue;
         }

         boolean match = switch (want) {
            case "Totem" -> stack.is(Items.TOTEM_OF_UNDYING);
            case "Shield" -> stack.is(Items.SHIELD);
            case "Golden Apple" -> InventoryUtil.isGoldenApple(stack);
            default -> false;
         };
         if (!match) {
            continue;
         }

         double score = want.equals("Shield") ? modernScore(stack)
            : want.equals("Golden Apple") ? (stack.is(Items.ENCHANTED_GOLDEN_APPLE) ? 1000 : 0) + stack.getCount()
            : 0.0;
         if (score > bestScore) {
            bestScore = score;
            bestSlot = i;
         }
      }

      return bestSlot;
   }

   private static boolean offhandMatches(ItemStack offhand, String want) {
      return switch (want) {
         case "Totem" -> offhand.is(Items.TOTEM_OF_UNDYING);
         case "Shield" -> offhand.is(Items.SHIELD);
         case "Golden Apple" -> InventoryUtil.isGoldenApple(offhand);
         default -> true;
      };
   }

  /**
  * 副手：血量（含吸收）<= Offhand Totem Health 时强制图腾，否则按 Offhand 设置。
  * 1.16+ 用数字键 40（F 键交换，单次点击、服务端结果与客户端一致）；1.9-1.15 没有 40，改为拿起 → 放进副手槽（容器 45）→ 放回。
  * 原来副手里的东西换回来源槽。正在用副手（举盾/吃副手苹果）时不换。
  */
   private void manageOffhand() {
      if (!serverHasOffhand() || this.moved && this.nextClick > 0L || System.currentTimeMillis() < this.offhandRetryAt
         || !mc.player.containerMenu.getCarried().isEmpty()) {
         return;
      }

      if (mc.player.isUsingItem() && mc.player.getUsedItemHand() == InteractionHand.OFF_HAND) {
         return;
      }

      float health = mc.player.getHealth() + mc.player.getAbsorptionAmount();
      float totemHealth = this.offhandTotemHealth.getValue();
      String want = totemHealth > 0.0F && health <= totemHealth ? "Totem" : this.offhandMode.getValue();
      if (want.equals("None")) {
         return;
      }

      ItemStack offhand = mc.player.getInventory().getItem(Inventory.SLOT_OFFHAND);
      if (offhandMatches(offhand, want)) {
         return;
      }

      int from = this.findOffhandSource(want);
      if (from == -1 && !want.equals(this.offhandMode.getValue()) && !this.offhandMode.is("None")) {
  // 低血量想要图腾但没有：退回 Offhand 设置
         want = this.offhandMode.getValue();
         if (offhandMatches(offhand, want)) {
            return;
         }

         from = this.findOffhandSource(want);
      }

      if (from == -1 || !this.isArmorMoveSafe(from)) {
         return;
      }

      if (this.canOpenInventory()) {
         this.openInventory();
      }

      boolean clicked = ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_16)
         ? this.invClick(this.slot(from), Inventory.SLOT_OFFHAND, 2)
         : this.pickupPlace(this.slot(from), net.minecraft.world.inventory.InventoryMenu.SHIELD_SLOT);
      if (clicked) {
         this.offhandRetryAt = System.currentTimeMillis() + Math.max(250L, Math.min(1500L, this.currentPing() * 2L + 150L));
         this.updateNextClick(this.sampleDelay(this.moveDelay));
         if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER)) {
            this.dbg("offhand <- inv " + from + " (" + want + ")");
         }
      }
   }

   private static boolean isKnockbackBall(ItemStack stack) {
      return stack.getItem() == Items.SLIME_BALL && InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(19), stack) > 0;
   }

   private static final class BestSlots {
      private int swordSlot = -1;
      private double swordScore = Double.NEGATIVE_INFINITY;
      private int swordDurability = Integer.MIN_VALUE;
      private int bowSlot = -1;
      private double bowScore = Double.NEGATIVE_INFINITY;
      private int pickaxeSlot = -1;
      private double pickaxeScore = Double.NEGATIVE_INFINITY;
      private int axeSlot = -1;
      private double axeScore = Double.NEGATIVE_INFINITY;
      private final int[] armorSlot = {-1, -1, -1, -1};
      private final double[] armorBest = {
         Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY
      };
      private final double[] armorScore = new double[40];
      private final double[] toolScore = new double[40];
      private final double[] swordScoreArr = new double[40];
      private final double[] bowScoreArr = new double[40];
   }

  /**
  * 背包点击（C0E）统一走这里。Grim MultiActionsC（"Clicked in inventory while moving"）会直接取消
  * 疾跑 / 潜行时发出的背包点击：Scaffold 搭路一直在疾跑，快捷栏方块用完时本模块换入新的一组方块的点击被服务器丢掉，
  * 客户端以为手里有方块继续放，服务器那边手里根本没有 → 每次放置都被回滚、同一个位置反复放（"弹一下"）。
  * 做法同 Disabler 的 Grim Inventory Move：服务器认为在疾跑 / 潜行时，点击前先发停止，点击后再恢复。
  * 走发包事件（不是 NoEvent），Disabler 的 BadPackets F/G 与 Grim Inventory Move 能跟踪到这两次状态切换，不会重复发。
  */
   private boolean invClick(int slotId, int button, int mode) {
      if (mc.player == null || mc.player.containerMenu != mc.player.inventoryMenu
         || mode != 0 && !mc.player.inventoryMenu.getCarried().isEmpty()) {
         return false;
      }
  // Scaffold 开着时通常不动快捷栏方块；唯一例外是 Block Slot <=3 的 Legacy 补货（地面执行且等待点击确认）。
  // 刚丢掉一个 Grim 的幽灵 SetSlot、正在等服务器重发背包：客户端背包可能和服务器不一致，按它点会丢错/挪错东西
      if (wtf.moonlight.component.GrimPlaceComponent.inventoryResyncPending()
         || (this.suspectSlots & touchedSlots(slotId, button, ContainerInput.values()[mode])) != 0L) {
         this.clickDbg("SKIP (GrimPlace inventory resync pending)", slotId, button, mode);
         return false;
      }

      int other = mode == 2 ? button : -1;
      if ((this.touchesScaffoldBlocks(slotId) || other >= 0 && this.isScaffoldBlockSlot(other))
         && !this.isLegacyBlockRefill(slotId, button, mode)) {
         this.clickDbg("SKIP (scaffold blocks)", slotId, button, mode);
         return false;
      }

      boolean cursorWasEmpty = mc.player.containerMenu.getCarried().isEmpty();
      this.lastInvClickTime = System.currentTimeMillis();
      if (mode == 0 && cursorWasEmpty && slotId >= 0 && slotId < mc.player.inventoryMenu.slots.size()
         && mc.player.inventoryMenu.getSlot(slotId).hasItem()) {
         this.lastPickupItem = mc.player.inventoryMenu.getSlot(slotId).getItem().getItem();
         this.lastPickupTime = this.lastInvClickTime;
      }
      if (slotId >= 0 && slotId < this.slotTouchedAt.length) {
         this.slotTouchedAt[slotId] = this.lastInvClickTime;
      }
      if (mode == 2 && button >= 0 && button < 9) {
         this.slotTouchedAt[button + 36] = this.lastInvClickTime;
      }
      this.clickDbg("click", slotId, button, mode);
      InventoryUtil.windowClickNoSprint(mc.player.inventoryMenu.containerId, slotId, button, mode);
      this.moved = true;
      if (mode == 0 && cursorWasEmpty && !mc.player.containerMenu.getCarried().isEmpty()) {
         this.carriedRecoverySlot = slotId;
         this.carriedRecoveryWaiting = false;
         this.cursorOurs = true;
      }
      return true;
   }

  /**
  * 1.17+ 目标版本不用 shift 点击（mode 1）：Via 把 shift 点击携带的物品写成空，低版本服务器（服务端 Via）比对必然不一致，
  * 点击照常执行但回拒绝并锁住背包，直到 Ping/Pong 换回的确认到达；这一个往返内的后续点击全被服务器丢掉，客户端却按预测整理完了。
  * 改用数字键交换（mode 2）或左键拿起 + 放下（mode 0），它们携带的物品与服务器算出的一致，不会锁背包。
  */
   private boolean noShiftClick() {
      return ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_17);
   }

  /** 主背包（9-35）第一个空槽的容器槽号，没有返回 -1；与原版 shift 点击把快捷栏物品放进主背包的顺序一致。 */
   private int firstEmptyMainSlot() {
      for (int i = 9; i < 36; i++) {
         if (mc.player.getInventory().getItem(i).isEmpty()) {
            return this.slot(i);
         }
      }

      return -1;
   }

  /**
  * Click Mode = Shift：盔甲槽空着时一次 shift 点击穿上（原版背包 shift 盔甲优先进盔甲槽）；
  * 占着时快捷栏的新甲用数字键互换，主背包的新甲先 shift 把旧甲脱进背包，下一次再 shift 穿新甲。都不经过光标。
  * 背包满、脱不下旧甲时退回 Pickup（拿起 + 放下）。
  */
   private boolean equipArmor(int from, int armorSlot) {
      if (!this.clickMode.is("Shift")) {
         return this.equipNoShift(from, armorSlot);
      }

      if (mc.player.getInventory().getItem(armorSlot).isEmpty()) {
         return this.invClick(this.slot(from), 0, 1);
      }

      if (from < 9 && usesStateConfirm()) {
         return this.invClick(this.slot(armorSlot), from, 2);
      }

      if (this.firstEmptyMainSlot() != -1 || this.hasEmptyHotbar()) {
         this.dbg("shift off " + mc.player.getInventory().getItem(armorSlot).getHoverName().getString() + " before equipping");
         return this.invClick(this.slot(armorSlot), 0, 1);
      }

      return this.equipNoShift(from, armorSlot);
   }

   private boolean hasEmptyHotbar() {
      for (int i = 0; i < 9; i++) {
         if (mc.player.getInventory().getItem(i).isEmpty()) {
            return true;
         }
      }

      return false;
   }

  /**
  * 1.17+ 目标版本的 shift 点击连服务端 Via 的旧服会被拒绝并锁背包一个来回（见 noShiftClick），
  * 这期间的点击会被丢掉：shift 之后至少等一个来回再点下一下。
  */
   private void paceShiftClick() {
      if (this.noShiftClick() && this.clickMode.is("Shift")) {
         this.nextClick = Math.max(this.nextClick, this.currentPing() * 2L + 60L);
      }
   }

  /** 原位换甲：快捷栏用数字键互换，主背包拿起新甲、换入装备槽，再将旧甲放回来源槽。 */
   private boolean equipNoShift(int from, int armorSlot) {
  // Old SWAP returns an empty verification stack. VFP <=1.16.4 sends the old armor instead,
  // causing a rejected transaction even when the server has already performed the swap.
      if (from < 9 && usesStateConfirm()) {
         return this.invClick(this.slot(armorSlot), from, 2);
      }

      return this.pickupPlace(this.slot(from), this.slot(armorSlot));
   }

  /** 左键拿起 from、放入 to；交换出的物品或未能放下的物品立即放回来源槽，失败则保留光标并等待同步。 */
   private boolean pickupPlace(int from, int to) {
      if (to < 0 || !mc.player.containerMenu.getCarried().isEmpty() || !this.invClick(from, 0, 0)
         || mc.player.containerMenu.getCarried().isEmpty()) {
         return false;
      }

      this.carriedRecoverySlot = from;
      this.carriedRecoveryWaiting = false;
      this.invClick(to, 0, 0);
      if (!mc.player.containerMenu.getCarried().isEmpty()) {
         this.carriedRecoveryWaiting = false;
         this.recoverCarriedItem(true);
      }

      return mc.player.containerMenu.getCarried().isEmpty();
   }

  /** 容器槽号（inventoryContainer）对应的快捷栏下标是否装着 Scaffold 会用的方块（Scaffold 开着时）。 */
   private boolean touchesScaffoldBlocks(int containerSlot) {
      return containerSlot >= 36 && containerSlot <= 44 && this.isScaffoldBlockSlot(containerSlot - 36);
   }

  /** 快捷栏下标 0-8：Scaffold 开着且该槽是一组可放的完整方块（与 Scaffold 选方块的规则一致）。 */
   private boolean isScaffoldBlockSlot(int hotbar) {
      return hotbar >= 0
         && hotbar < 9
         && this.isEnabled(Scaffold.class)
         && wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(mc.player.getInventory().getItem(hotbar));
   }

  /** 仅放行 Legacy 的 <=3 补货交换；普通整理仍不能挪动 Scaffold 的快捷栏方块。 */
   private boolean isLegacyBlockRefill(int containerSlot, int hotbar, int mode) {
      if (mode != 2 || hotbar < 0 || hotbar >= 9 || containerSlot < 9 || containerSlot > 44
         || !this.isEnabled(Scaffold.class) || !mc.player.onGround()) {
         return false;
      }

      ItemStack current = mc.player.getInventory().getItem(hotbar);
      if (!wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(current) || current.getCount() > BLOCK_REFILL_AT) {
         return false;
      }

      ItemStack source = mc.player.inventoryMenu.getSlot(containerSlot).getItem();
      if (!wtf.moonlight.util.edge.scaffold.InventoryUtil.isFullBlock(source) || source.getCount() <= current.getCount()) {
         return false;
      }

      if (containerSlot >= 36) {
         int sourceHotbar = containerSlot - 36;
         return sourceHotbar != mc.player.getInventory().getSelectedSlot()
            && sourceHotbar != SpoofSlotComponent.getRealSlot()
            && !this.isHotbarBlocked(sourceHotbar);
      }

      return true;
   }

   private String lastClickDbg = "";

  /** 诊断：Scaffold 开着时把 InvManager 的每次背包点击写进 latest.log（[InvClick]，连续相同的 SKIP 只记一次）。 */
   private void clickDbg(String what, int slotId, int button, int mode) {
      String key = what + slotId + "/" + button + "/" + mode;
      if (what.startsWith("SKIP") && key.equals(this.lastClickDbg)) {
         return;
      }

      this.lastClickDbg = key;
      if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER)) {
         ItemStack a = slotId >= 0 && slotId < 45 ? mc.player.inventoryMenu.getSlot(slotId).getItem() : ItemStack.EMPTY;
         this.dbg(what + " slot=" + slotId + " button=" + button + " mode=" + mode + " item=" + a.getHoverName().getString()
            + " stateId=" + mc.player.inventoryMenu.getStateId());
      }

      if (this.isEnabled(Scaffold.class)) {
         int inv = slotId >= 36 && slotId <= 44 ? slotId - 36 : slotId;
         ItemStack a = slotId >= 0 && slotId < 45 ? mc.player.inventoryMenu.getSlot(slotId).getItem() : null;
         ItemStack b = mode == 2 && button >= 0 && button < 9 ? mc.player.getInventory().getItem(button) : null;
         wtf.moonlight.Client.LOGGER
            .info(
               "[InvClick] {} slot={}(inv {}) button={} mode={} | slotStack={} hotbarStack={} held={} sprint={}",
               what, slotId, inv, button, mode, a, b, mc.player.getInventory().getSelectedSlot(), mc.player.wasSprinting
            );
      }
   }

   private void openInventory() {
      if (!this.open) {
         if (this.sendInvStatus.get()) {
            ProtocolUtil.sendLegacyOpenInventory();
         }

         this.open = true;
      }
   }

   private void throwItem(int var1) {
      this.throwItem(var1, false);
   }

   /**
    * @param forceArmor true when a Keep/Toss rule explicitly picked this armor piece for removal: it must not be
    *                   swallowed by the "best armor for that slot" guard, otherwise a keep limit never drops anything.
    */
   private void throwItem(int var1, boolean forceArmor) {
  // Scaffold/Clutch 工作时不丢东西：日志里 Scaffold 用完快捷栏方块后，本模块丢多余的剑（快捷栏 1）→ 同一 tick
  // 又把新的一组方块换进刚空出来的这一槽 → Scaffold 立刻拿它放方块；服务器那边丢弃没生效（或剑被重新捡回）
  // 槽里仍是剑，方块全被回滚，几 tick 后槽又变回剑再丢一次，无限循环（"弹"）。搭路时丢出的东西也会落在桥上被捡回。
  // 只拦快捷栏和方块：主背包（9-35）里的非方块垃圾 Scaffold 用不到，丢了也不会空出快捷栏槽被补方块，照丢。
  // 以前 Scaffold 开着就什么都不丢，垃圾把背包塞满后换甲只能走满背包中转，来回换几十次。
      ItemStack stack = mc.player.getInventory().getItem(var1);
      if (this.blockActionActive() && (var1 < 9 || var1 >= 36 || stack == null || stack.getItem() instanceof BlockItem)) {
         this.throwDbg(var1, "Scaffold/Clutch active");
         return;
      }

      if (stack != null && InventoryUtil.isSword(stack)
         && (var1 == mc.player.getInventory().getSelectedSlot() || var1 == SpoofSlotComponent.getRealSlot())) {
         return;
      }

      boolean weapon = stack != null && (InventoryUtil.isSword(stack) || InventoryUtil.isAxe(stack));
      if (weapon && this.weaponsBusy()) {
         this.throwDbg(var1, "ArmorBreaker busy");
         return;
      }

      if (!this.dropItems.get()) {
         this.throwDbg(var1, "Drop Items off");
         return;
      }

  // 普通垃圾仍按整理延迟清理；盔甲必须按当前背包重新判定，不能沿用换甲/回滚前的保留快照。
      if (!this.moved || this.nextClick <= 0L) {
         if (!mc.player.containerMenu.getCarried().isEmpty()) {
            this.throwDbg(var1, "cursor not empty");
            return;
         }

         if (this.recentlyTouched(var1, stack)) {
            this.throwDbg(var1, "just moved / armor swap in flight");
            return;
         }

         if (!this.isSlotThrowSafe(var1)
            || wtf.moonlight.component.GrimPlaceComponent.inventoryResyncPending()) {
            this.throwDbg(var1, "inventory not settled");
            return;
         }

         if (InventoryUtil.isArmor(stack)) {
            int equippedSlot = 39 - armorType(stack);
            if (var1 >= 36) {
  // 身上的甲不在丢弃循环里（槽位空一趟，"No Armor Near Players" 时还会一直空着），要换只能靠 equipItem
               this.throwDbg(var1, "worn armor slot (swap it off first)");
               return;
            }
            if (this.armorChangedThisTick
               || wtf.moonlight.component.GrimPlaceComponent.inventoryResyncPending()
               || !this.isSlotThrowSafe(var1) || !this.isSlotThrowSafe(equippedSlot)) {
               this.throwDbg(var1, "armor swap in flight / inventory not settled");
               return;
            }
  // 规则点名的甲（Toss，或 Keep 数量超额的） = 用户明确要丢，不再被"该部位最好的一件"拦住。
            if (!forceArmor && !this.eval().tossMatches(stack) && this.armorRetained(stack)) {
               this.throwDbg(var1, this.saveArmor.get() ? "Save Armor keeps it" : "best armor for that slot");
               return;
            }
         }

         if (this.canOpenInventory()) {
            this.openInventory();
         }

         if (this.invClick(this.slot(var1), 1, 4)) {
            this.updateNextClick(this.sampleDelay(this.throwDelay));
            if (weapon && wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER)) {
               NewArmorBreaker armorBreaker = this.getModule(NewArmorBreaker.class);
               DebugUtil.sendMessage(
                  "Drop " + stack.getHoverName().getString() + " (Sharp " + InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), stack) + ") slot " + var1
                     + " | held " + mc.player.getInventory().getSelectedSlot()
                     + " | AB " + (armorBreaker != null && armorBreaker.isEnabled() ? armorBreaker.ladderSlots() : "off")
                     + " | swap " + (System.currentTimeMillis() - NewArmorBreaker.lastSwapTime()) + "ms ago"
                     + " | atk " + this.attackTicks + "t"
               );
            }
         }
      }
   }

  /**
  * ArmorBreaker 正在轮换（或刚轮换完、服务器可能还没跟上 / 回滚了换手）时不丢任何剑和斧：
  * 客户端看到的"多余那把"在服务器的同一槽里可能是别的武器（常常是最好的剑）。打完一段再丢。
  */
   private static boolean isWeaponStack(ItemStack stack) {
      return stack != null && (InventoryUtil.isSword(stack) || InventoryUtil.isAxe(stack));
   }

   private boolean weaponsBusy() {
      NewArmorBreaker armorBreaker = this.getModule(NewArmorBreaker.class);
      if (armorBreaker == null || !armorBreaker.isEnabled()) {
         return false;
      }

      long quiet = Math.max(1500L, this.currentPing() * 3L + 500L);
      return System.currentTimeMillis() - NewArmorBreaker.lastSwapTime() < quiet || this.attackTicks < 20;
   }

   private void moveItem(int var1, int var2) {
  // 不做 SelectorDetectionComponent 检查：改名保护是为了避免把服务器定制物品扔出去，
  // 背包内移动不会丢物品。若服务器锁槽回滚，由动作失效检测兜底放弃。
  // Scaffold/Clutch 工作时：来源槽或目标快捷栏槽还有没被服务器确认的点击，就等确认后再换——
  // 客户端此时看到的槽内容只是预测，按预测换进来的方块服务器那边可能根本不在手上，Scaffold 拿它放的方块会被回滚。
  // （以前 Scaffold/Clutch 开着时还要等来源/目标槽的点击被服务器确认才换，这一步不打日志直接 return，
  //  补方块经常被它吞掉；已去掉。）
      if (!this.moved || this.nextClick <= 0L) {
         if (this.canOpenInventory()) {
            this.openInventory();
         }

         boolean clicked = usesStateConfirm()
            ? this.invClick(this.slot(var1), var2, 2)
            : this.pickupPlace(this.slot(var1), this.slot(var2));
         if (clicked) {
            this.updateNextClick(this.sampleDelay(this.moveDelay));
         }
      }
   }

   private void equipItem(int var1) {
  // 每 tick 只处理一件，零延迟也不能继续使用交换前的槽位快照。
      if (this.armorChangedThisTick) {
         return;
      }

      if ((!this.moved || this.nextClick <= 0L) && this.autoArmor.get()) {
         ItemStack var2 = mc.player.getInventory().getItem(var1);
         if (InventoryUtil.isArmor(var2)) {
            int var3 = 39 - armorType(var2);
            ItemStack var4 = mc.player.getInventory().getItem(var3);
            if (var4.isEmpty() || !(InventoryUtil.getArmorScore(var4) >= InventoryUtil.getArmorScore(var2))) {
               if (!mc.player.containerMenu.getCarried().isEmpty()
                  || !this.isArmorMoveSafe(var1) || !this.isArmorMoveSafe(var3)
                  || !mc.player.inventoryMenu.getSlot(this.slot(var3)).mayPickup(mc.player)
                  || !mc.player.inventoryMenu.getSlot(this.slot(var3)).mayPlace(var2)) {
                  return;
               }

               if (this.canOpenInventory()) {
                  this.openInventory();
               }

  // 新甲直接替换旧甲，旧甲回原格；背包满时也无需借用快捷栏或先脱甲。
               this.armorChangedThisTick = true;
               if (this.equipArmor(var1, var3)) {
                  this.updateNextClick(this.sampleDelay(this.equipDelay));
                  this.paceShiftClick();
               }
            }
         }
      }
   }

  /**
  * 战斗中补碎甲：某个盔甲槽为空（盔甲被打碎）且背包里有同部位盔甲时，shift-click 把最好的一件穿上。
  * 不受攻击/放置/进食暂停与 No Armor Near Players 限制（目标槽是空的，不涉及脱甲），每 tick 最多一次点击，
  * 遵守独立的 Equip Delay、OpenInv 模式与明确拒绝后的重同步，不等待普通整理的 Throw/Move Delay 或成功回包。
  * 盔甲槽为空时原版 shift-click 会优先把盔甲放进盔甲槽。
  * @return 本 tick 是否发出了点击
  */
   private boolean equipBrokenArmor() {
      if (!this.autoArmor.get() || mc.player.isRemoved() || !mc.player.containerMenu.getCarried().isEmpty()) {
         return false;
      }

      if (System.currentTimeMillis() < this.nextArmorEquipAt) {
         return false;
      }

      if (this.mode.is("Open Inv") && !(mc.gui.screen() instanceof InventoryScreen)) {
         return false;
      }

      long now = System.currentTimeMillis();
      for (int armorType = 0; armorType < 4; armorType++) {
         int armorSlot = 39 - armorType;
         if (!mc.player.getInventory().getItem(armorSlot).isEmpty()) {
            this.brokenArmorRetryAt[armorType] = 0L;
            continue;
         }
         if (now < this.brokenArmorRetryAt[armorType]
            || !this.isArmorMoveSafe(armorSlot)) {
            continue;
         }

         int bestSlot = -1;
         double bestScore = -1.0;
         for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (!stack.isEmpty() && armorType(stack) == armorType) {
               double score = InventoryUtil.getArmorScore(stack);
               if (score > bestScore && this.isArmorMoveSafe(i)) {
                  bestScore = score;
                  bestSlot = i;
               }
            }
         }

         if (bestSlot == -1) {
            continue;
         }

         if (this.canOpenInventory()) {
            this.openInventory();
         }

         boolean shift = !this.noShiftClick() || this.clickMode.is("Shift");
         if (!(shift ? this.invClick(this.slot(bestSlot), 0, 1) : this.equipNoShift(bestSlot, armorSlot))) {
            continue;
         }

  // 被服务器回滚（槽又变空）时不要每 tick 重试，隔一个往返再试。
         this.brokenArmorRetryAt[armorType] = now + Math.max(250L, Math.min(1500L, this.currentPing() * 2L + 100L));
         this.nextClick = this.sampleDelay(this.equipDelay);
         if (shift) {
            this.paceShiftClick();
         }
         this.nextArmorEquipAt = now + this.nextClick;
         this.timerUtil.reset();
         this.moved = true;
  // 这次点击不参与整理的失效检测（盔甲槽内容变化不一定反映在签名对比上，且有自己的重试间隔）。
         this.pendingActionCheck = false;
         return true;
      }

      return false;
   }

  /**
  * 战斗中（最近挨打或刚出手）身上有一件耐久不超过阈值的盔甲时，按 ping 间隔请求服务器重发背包（S30）。
  * 甲在服务器已经碎了的话，重发后该槽变空，equipBrokenArmor 立刻补上。点在 slot -1，不动任何槽，也不影响丢弃。
  */
   private void refreshGhostArmor() {
      if (!this.ghostArmorRefresh.get() || mc.player.isRemoved() || mc.getConnection() == null
         || mc.player.containerMenu != mc.player.inventoryMenu) {
         return;
      }

      if (mc.player.hurtTime <= 0 && this.attackTicks >= 20) {
         return;
      }

      long now = System.currentTimeMillis();
      if (now - this.lastGhostArmorRefresh < Math.max(500L, this.currentPing() * 2L + 150L)) {
         return;
      }

      int threshold = this.ghostArmorDurability.getValue().intValue();
      for (int slot = 36; slot < 40; slot++) {
         ItemStack stack = mc.player.getInventory().getItem(slot);
         if (stack != null && InventoryUtil.isArmor(stack) && stack.isDamageableItem()
            && stack.getMaxDamage() - stack.getDamageValue() <= threshold) {
            this.lastGhostArmorRefresh = now;
            ChestStealer.sendResyncClick(mc.player.inventoryMenu);
            if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.INV_MANAGER)) {
               DebugUtil.sendMessage("InvManager: " + stack.getHoverName().getString() + " at " + (stack.getMaxDamage() - stack.getDamageValue())
                  + " durability, requesting inventory resync");
            }

            return;
         }
      }
   }

   private long currentPing() {
      if (mc.getConnection() == null) {
         return 0L;
      }

      PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
      return info == null ? 0L : Math.max(0, info.getLatency());
   }

   private void keepSpareArmor(List<Integer> var1, int var2, int var3, HashSet<Integer> var4, double[] armorScore) {
      if (var1.isEmpty()) {
         return;
      }

      ItemStack equipped = mc.player.getInventory().getItem(var3);
      if (equipped != null && !equipped.isEmpty()) {
         var4.add(var3);
      }

  // Save Armor Amount 是背包内的保留总数（包含最佳甲）；只有身上穿着的那件不占名额。
      ArrayList<Integer> spares = new ArrayList<>(var1);
      spares.removeIf(slot -> slot == var3);
      spares.sort((a, b) -> Double.compare(armorScore[b], armorScore[a]));
      int keep = Math.min(this.saveArmorAmount.getValue().intValue(), spares.size());
      var4.addAll(spares.subList(0, keep));
   }

  // ---------------------------------------------------------------------------------------------
  // 供 ChestStealer 联动：与上面 onMotion 丢弃/归位规则保持一致，让拿取时就按本模块的最终决定处理，
  // 避免"拿进来 -> 关箱后又被丢掉"或"shift-click 进随机格 -> 关箱后再逐个换槽"的多余点击。
  // ---------------------------------------------------------------------------------------------

   public int bucketKeepLimit(Item item) {
      if (item == Items.LAVA_BUCKET || item == Items.WATER_BUCKET) {
         return 1;
      }
  // 空桶、鱼桶、细雪桶等不限。
      return Integer.MAX_VALUE;
   }

  /**
  * 背包里的这件甲要不要留：Save Armor 开着按它的数量规则；关着时只留"该部位最好、而且确实要换到身上"的那件，
  * 其余（比身上的差、或同分多余出来的）都可以丢。以前关着 Save Armor 也用裸的 isBestArmor，
  * 于是每个部位总有一件甲被当成"最好"永远留着，看起来就是"盔甲不会丢"。
  */
   private boolean armorRetained(ItemStack stack) {
      if (this.saveArmor.get()) {
         return this.shouldKeepArmor(stack);
      }
      if (!InventoryUtil.isBestArmor(stack)) {
         return false;
      }

      int type = armorType(stack);
      if (type < 0) {
         return true;
      }

      ItemStack worn = mc.player.getInventory().getItem(39 - type);
      return worn.isEmpty() || InventoryUtil.getArmorScore(stack) > InventoryUtil.getArmorScore(worn);
   }

  /** 先计副手，再保留手持/已归位的桶，避免每轮整理更换要保留的同种桶。 */
   private Set<Integer> retainedBucketSlots() {      Set<Integer> retained = new LinkedHashSet<>();
      if (mc.player == null) {
         return retained;
      }
      Inventory inventory = mc.player.getInventory();
      HashMap<Item, Integer> counts = new HashMap<>();
      ItemStack offhand = inventory.getItem(Inventory.SLOT_OFFHAND);
      if (offhand.getItem() instanceof BucketItem) {
         counts.put(offhand.getItem(), offhand.getCount());
      }

      List<Integer> slots = new ArrayList<>();
      for (int slot = 0; slot < 36; slot++) {
         ItemStack stack = inventory.getItem(slot);
         if (!stack.isEmpty() && stack.getItem() instanceof BucketItem) {
            slots.add(slot);
         }
      }
      int held = inventory.getSelectedSlot();
      int visible = SpoofSlotComponent.getSpoofedSlot();
      slots.sort(java.util.Comparator.comparingInt(slot -> slot == held || slot == visible ? 0
         : slot == this.bucketTarget(inventory.getItem(slot).getItem() == Items.LAVA_BUCKET) ? 1 : 2));
      for (int slot : slots) {
         ItemStack stack = inventory.getItem(slot);
         Item item = stack.getItem();
         int count = counts.getOrDefault(item, 0);
         if (count < this.bucketKeepLimit(item)) {
            retained.add(slot);
            counts.put(item, count + stack.getCount());
         }
      }
      return retained;
   }

  /** lava=true 取岩浆桶，否则取水桶/其它桶；已保留的桶在各自目标槽就维持它，避免来回交换。 */
   private int preferredBucketSlot(Set<Integer> retained, boolean lava) {
      if (mc.player == null) {
         return -1;
      }
      int target = this.bucketTarget(lava);
      int first = -1;
      for (int slot : retained) {
         if (slot < 0 || slot >= 36) {
            continue;
         }
         boolean isLava = mc.player.getInventory().getItem(slot).getItem() == Items.LAVA_BUCKET;
         if (isLava != lava) {
            continue;
         }
         if (slot == target) {
            return slot;
         }
         if (first == -1) {
            first = slot;
         }
      }
      return first;
   }

   private int bucketTarget(boolean lava) {
      return this.defaultHotbarSlot(lava ? 11 : 7);
   }

  /** 箱子候选与背包整理使用相同的装备评分和保留开关，不在这里判断组数/数量上限。 */
   public boolean isUsefulForLoot(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return false;
      }
      if (this.isEnabled() && mc.player != null) {
  // 见到就丢优先于保留规则（Keep 里点名的东西在 Toss 里再点名就按 Toss 走）
         if (this.eval().tossMatches(stack)) {
            return false;
         }
         if (this.keepAmountReached(stack) && !this.layoutWants(stack)) {
            return false;
         }
         if (this.ruleKeeps(stack) || this.layoutWants(stack)) {
            return true;
         }
      }
      if (!this.isEnabled() || mc.player == null) {
         return InventoryUtil.isValid(stack);
      }
      if (this.shouldKeepArmor(stack)) {
         return true;
      }
      if (stack.getItem() instanceof BucketItem) {
         return this.bucketKeepLimit(stack.getItem()) > 0;
      }
      if (InventoryUtil.isPotion(stack)) {
         return InventoryUtil.isBuffPotion(stack) || hasPotionEffects(stack);
      }
      if (isKnockbackBall(stack)) {
         return true;
      }
      if (InventoryUtil.isSword(stack)) {
         return true;
      }
      if (InventoryUtil.isSword(stack) || stack.getItem() instanceof BowItem || InventoryUtil.isTool(stack) || InventoryUtil.isArmor(stack)) {
         BestSlots best = this.precomputeBestSlots();
         Inventory inventory = mc.player.getInventory();
         if (InventoryUtil.isSword(stack)) {
            return best.swordSlot < 0 || inventory.getItem(best.swordSlot) == stack
               || InventoryUtil.getItemDamage(stack) > best.swordScore
               || InventoryUtil.getItemDamage(stack) == best.swordScore && durabilityLeft(stack) > best.swordDurability;
         }
         if (stack.getItem() instanceof BowItem) {
            return best.bowSlot < 0 || inventory.getItem(best.bowSlot) == stack || this.hotbarScore(stack, 1) > best.bowScore;
         }
         if (InventoryUtil.isTool(stack)) {
            int type = InventoryUtil.getToolType(stack);
            if (type == 0) {
               return best.pickaxeSlot < 0 || inventory.getItem(best.pickaxeSlot) == stack || InventoryUtil.getToolScore(stack) > best.pickaxeScore;
            }
            return type == 1 && (best.axeSlot < 0 || inventory.getItem(best.axeSlot) == stack || InventoryUtil.getToolScore(stack) > best.axeScore);
         }
         int type = armorType(stack);
         return best.armorSlot[type] < 0 || inventory.getItem(best.armorSlot[type]) == stack
            || InventoryUtil.getArmorScore(stack) > best.armorBest[type];
      }
      return InventoryUtil.isValid(stack);
   }

   private boolean throwsItems() {
      return this.isEnabled() && this.dropItems.get();
   }

  /** 不论背包现状都会被丢的物品（只看物品本身和设置）：铲子、未开启对应保留选项的矿物/击退球/普通食物。 */
   public boolean isJunk(ItemStack stack) {
      if (!this.throwsItems() || stack == null || stack.isEmpty() || this.shouldKeepArmor(stack)) {
         return false;
      }

      if (this.eval().tossMatches(stack)) {
  // 见到就丢优先于保留规则：Keep 点名 SWORD、Toss 点名某把具体的剑时，Toss 那条才算数
         return true;
      } else if (this.ruleKeeps(stack)) {
         return false;
      }

      Item item = stack.getItem();
      if (item instanceof BucketItem) {
         return this.bucketKeepLimit(item) <= 0;
      } else if (InventoryUtil.isOre(stack) || isKnockbackBall(stack)) {
         return false;
      } else if (stack.is(ItemTags.SHOVELS)) {
         return true;
      } else {
         return InventoryUtil.isFood(stack) && !InventoryUtil.isGoldenApple(stack);
      }
   }

  /** 把一组新物品放进当前背包后，下一轮整理会不会把它丢掉（各组数上限、多剑保留数量等）。 */
   public boolean wouldDiscard(ItemStack stack) {
      if (!this.throwsItems() || stack == null || stack.isEmpty() || mc.player == null) {
         return false;
      }

      if (this.isJunk(stack)) {
         return true;
      }

  // Keep 规则的数量已经留够：再拿进来的会被当成多余的丢掉
      if (this.keepAmountReached(stack) && !this.layoutWants(stack)) {
         return true;
      }

      if (this.ruleKeeps(stack) || this.layoutWants(stack)) {
         return false;
      }

      Item item = stack.getItem();
      if (item instanceof BucketItem) {
         int limit = this.bucketKeepLimit(item);
         if (limit == Integer.MAX_VALUE) {
            return false;
         }
         int count = 0;
         Inventory inventory = mc.player.getInventory();
         for (int slot = 0; slot <= Inventory.SLOT_OFFHAND; slot++) {
            ItemStack current = inventory.getItem(slot);
            if (!current.isEmpty() && current.getItem() == item) {
               count += current.getCount();
            }
         }
         return count >= limit;
      } else if (InventoryUtil.isOre(stack) || isKnockbackBall(stack) || stack.is(ItemTags.ARROWS) || item instanceof BlockItem) {
         return false;
      } else if (InventoryUtil.isArmor(stack)) {
  // 和 throwItem 的盔甲判定一致：比身上差、或同分多出来的那件会被丢掉（Save Armor 开时按它的数量规则）
         if (this.saveArmor.get() && this.shouldKeepArmor(stack)) {
            return false;
         }
         if (!InventoryUtil.isBestArmor(stack)) {
            return true;
         }
         int type = armorType(stack);
         if (type < 0) {
            return false;
         }
         ItemStack worn = mc.player.getInventory().getItem(39 - type);
         return !worn.isEmpty() && InventoryUtil.getArmorScore(stack) <= InventoryUtil.getArmorScore(worn);
      } else if (item instanceof FishingRodItem || isModernKeepItem(stack)) {
  // 只留一个：背包/副手里已有不差于它的同种物品就是多余的
         for (int i = 0; i <= Inventory.SLOT_OFFHAND; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (!s.isEmpty() && s.getItem() == item
               && (item instanceof FishingRodItem ? durabilityLeft(s) >= durabilityLeft(stack) : modernScore(s) >= modernScore(stack))) {
               return true;
            }
         }

         return false;
      } else if (InventoryUtil.isSword(stack)) {
  // 与 onMotion 的保留规则一致：同材质附魔/无附魔各保底一把，其余受该材质保留数量限制。
         int variant = swordVariant(stack);
         int count = 0;
         boolean sameVariant = false;
         boolean otherVariant = false;
         double worstSameVariant = Double.MAX_VALUE;
         for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s != null && s.getCount() > 0 && s.getItem() == item) {
               count++;
               if (swordVariant(s) == variant) {
                  sameVariant = true;
                  worstSameVariant = Math.min(worstSameVariant, InventoryUtil.getItemDamage(s));
               } else {
                  otherVariant = true;
               }
            }
         }

         if (!sameVariant) {
            return false;
         }

         int limit = this.keepMultiSword.get() ? Math.max(this.swordKeepLimit(item), otherVariant ? 2 : 1) : 1;
         return count >= limit && InventoryUtil.getItemDamage(stack) <= worstSameVariant;
      }

      return false;
   }

  /**
  * 本模块按"组数上限、保留数量最多的组"裁剪：上限已满、没有可合并的同类未满堆、且新组不比现有最小的组大，就会被丢。
  * limit <= 0 表示不限。
  */
   private boolean exceedsGroupLimit(ItemStack stack, java.util.function.Predicate<ItemStack> sameGroup, int limit) {
      if (limit <= 0) {
         return false;
      }

      int groups = 0;
      int smallest = Integer.MAX_VALUE;
      for (int i = 0; i < 36; i++) {
         ItemStack s = mc.player.getInventory().getItem(i);
         if (s == null || s.getCount() <= 0 || !sameGroup.test(s)) {
            continue;
         }

         if (isSameStackKind(s, stack) && s.getCount() < s.getMaxStackSize()) {
            return false;
         }

         groups++;
         smallest = Math.min(smallest, s.getCount());
      }

      return groups >= limit && stack.getCount() <= smallest;
   }

  /** 快捷栏类别，顺序即 onMotion 里 moveItemToSlot 的优先级。 */
   private int hotbarCategory(ItemStack stack) {
      if (stack == null || stack.getCount() <= 0) {
         return -1;
      }

      Item item = stack.getItem();
      if (InventoryUtil.isSword(stack)) {
         return 0;
      } else if (item instanceof BowItem) {
         return 1;
      } else if (InventoryUtil.isPickaxe(stack)) {
         return 2;
      } else if (InventoryUtil.isAxe(stack)) {
         return 3;
      } else if (InventoryUtil.isPotion(stack)) {
         return InventoryUtil.isBuffPotion(stack) ? 4 : -1;
      } else if (InventoryUtil.isGoldenApple(stack)) {
         return 5;
      } else if (item instanceof SnowballItem || item instanceof EggItem || item instanceof net.minecraft.world.item.WindChargeItem) {
         return 6;
      } else if (item instanceof BucketItem) {
         return this.bucketKeepLimit(item) <= 0 ? -1 : item == Items.LAVA_BUCKET ? 11 : 7;
      } else if (item instanceof EnderpearlItem) {
         return 8;
      } else {
         return item instanceof BlockItem && !InventoryUtil.isOre(stack) && InventoryUtil.isGoodBlockStack(stack) ? 9 : -1;
      }
   }

  /**
  * Each category's hotbar slot when the panel's layout does not say otherwise (0-based, -1 = stay in the backpack).
  * The layout (Hotbar Layout) always wins, so the old per-item slot sliders are gone.
  */
   static int defaultHotbarSlot(int category) {
      return switch (category) {
         case 0 -> 0;   // sword
         case 3 -> 1;   // axe
         case 2 -> 2;   // pickaxe
         case 9 -> 3;   // blocks
         case 5 -> 4;   // golden apple
         case 7 -> 5;   // water bucket
         case 8 -> 6;   // ender pearl
         case 4 -> 7;   // potion
         case 1 -> 8;   // bow
         default -> -1; // throwables, lava, rod
      };
   }

   private double hotbarScore(ItemStack stack, int category) {
      return switch (category) {
         case 0 -> InventoryUtil.getItemDamage(stack);
         case 1 -> InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(48), stack) * 5
            + (stack.getMaxDamage() <= 0 ? 0.0 : (double)(stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
         case 2, 3 -> InventoryUtil.getToolScore(stack);
         default -> 0.0;
      };
   }

  // ===== 规则树（思维导图编辑器）=====

  /** 当前规则树；隐藏值的文本变了才重新解析。 */
   public wtf.moonlight.module.impl.player.loadout.tree.LoadoutTree tree() {
      return this.eval().tree();
   }

   public wtf.moonlight.module.impl.player.loadout.tree.TreeEval eval() {
      String text = this.loadoutTreeValue.getValue();
      if (this.treeEval == null || !text.equals(this.treeParsedFrom)) {
         this.treeEval = new wtf.moonlight.module.impl.player.loadout.tree.TreeEval(
            wtf.moonlight.module.impl.player.loadout.tree.LoadoutTree.fromJson(text));
         this.treeParsedFrom = text;
      }
      return this.treeEval;
   }

  /** 编辑器改完树后写回（随模块配置保存）。 */
   public void saveTree(wtf.moonlight.module.impl.player.loadout.tree.LoadoutTree tree) {
      String text = tree.toJson();
      this.loadoutTreeValue.setText(text);
      this.treeEval = new wtf.moonlight.module.impl.player.loadout.tree.TreeEval(tree);
      this.treeParsedFrom = text;
   }

  /**
  * 保留主干按数量分配：命中的物品按"管数量的节点"（{@link wtf.moonlight.module.impl.player.loadout.tree.TreeEval#keepQuota}）分组，
  * 不限数量的全部保留；设了数量的按该节点的排序方式排，累计到数量为止（跨过上限的那一组整组留），
  * 快捷栏格子要用的那组先留，其余整组丢掉。身上穿的、匹配这个节点的盔甲也占名额。
  */
   private void applyKeepAmounts(Set<Integer> layoutSources, Set<Integer> kept, Set<Integer> toss) {
      Inventory inventory = mc.player.getInventory();
      wtf.moonlight.module.impl.player.loadout.tree.TreeEval eval = this.eval();
      Map<TreeNode, List<Integer>> groups = new java.util.LinkedHashMap<>();
      for (int i = 0; i < 36; i++) {
         ItemStack stack = inventory.getItem(i);
         if (stack.isEmpty() || stack.getCount() <= 0 || toss.contains(i) || eval.tossMatches(stack)) {
            continue;
         }
         TreeNode quota = eval.keepQuota(stack);
         if (quota == null || defersToSwordLimit(quota, stack)) {
            continue;
         }
         if (quota.amount <= 0) {
            kept.add(i);
         } else {
            groups.computeIfAbsent(quota, k -> new ArrayList<>()).add(i);
         }
      }
      for (Map.Entry<TreeNode, List<Integer>> entry : groups.entrySet()) {
         TreeNode quota = entry.getKey();
         int limit = quota.amount;
         List<Integer> all = new ArrayList<>(entry.getValue());
         for (int slot = 36; slot <= 39; slot++) {
            ItemStack worn = inventory.getItem(slot);
            if (!worn.isEmpty() && worn.getCount() > 0 && InventoryUtil.isArmor(worn) && quota.matches(worn)) {
               all.add(slot);
            }
         }
  // 同分时先保留身上穿的那件：它本来就占着名额
         all.sort((a, b) -> {
            int byScore = Double.compare(wtf.moonlight.module.impl.player.loadout.tree.TreeEval.score(quota, inventory.getItem(b), b),
               wtf.moonlight.module.impl.player.loadout.tree.TreeEval.score(quota, inventory.getItem(a), a));
            if (byScore != 0) {
               return byScore;
            }
            boolean wornA = a >= 36;
            boolean wornB = b >= 36;
            return wornA == wornB ? Integer.compare(a, b) : (wornA ? -1 : 1);
         });
         int total = 0;
         for (int slot : all) {
            boolean worn = slot >= 36;
            if (total < limit || layoutSources.contains(slot)) {
               if (!worn) {
                  kept.add(slot);
               }
               total += inventory.getItem(slot).getCount();
            } else if (!worn) {
               toss.add(slot);
            }
         }
      }
   }

  /**
   * 不限数量的保留节点命中剑时不强制全留，留几把交给 Keep Multi Sword / 各材质保留数量。
   * 想按规则自己控制数量的，给节点设数量即可。
   */
   private static boolean defersToSwordLimit(TreeNode quota, ItemStack stack) {
      return quota.amount <= 0 && InventoryUtil.isSword(stack);
   }

   /** ChestStealer 的名单规则是不是盔甲规则（身上穿的那件算不算进数量）。 */
   public boolean ruleIncludesArmor(LoadoutRule rule) {
      if (rule == null) {
         return false;
      }
      for (wtf.moonlight.module.impl.player.loadout.ItemFilter filter : rule.filters()) {
         Item item = filter.item();
         if (item != null && InventoryUtil.isArmor(new ItemStack(item))) {
            return true;
         }
      }
      return false;
   }

  /** 背包里（不算 {@code self} 这一组）归这个节点管的物品总数；身上穿的匹配盔甲也算。 */
   private int quotaCount(TreeNode quota, ItemStack self) {
      if (mc.player == null) {
         return 0;
      }
      int total = 0;
      Inventory inventory = mc.player.getInventory();
      for (int i = 0; i < 40; i++) {
         ItemStack stack = inventory.getItem(i);
         if (stack == self || (i >= 36 && !InventoryUtil.isArmor(stack))) {
            continue;
         }
         if (quota.matches(stack)) {
            total += stack.getCount();
         }
      }
      return total;
   }

  /** 这组物品归保留主干里一个设了数量的节点管，而背包里已经留够了：再拿进来会被丢掉。 */
   public boolean keepAmountReached(ItemStack stack) {
      TreeNode quota = this.eval().keepQuota(stack);
      return quota != null && quota.amount > 0 && this.quotaCount(quota, stack) >= quota.amount;
   }

  /** 保留主干命中的物品，加上 ChestStealer 面板里点名"要拿的"物品（拿进来不会马上又丢掉）。 */
   public boolean ruleKeeps(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return false;
      }
      TreeNode quota = this.eval().keepQuota(stack);
      if (quota != null && !defersToSwordLimit(quota, stack)) {
         return !this.keepAmountReached(stack);
      }
  // 盔甲不跟 ChestStealer 的"要拿的"走：那一条只表示"从箱子里捡进背包"，留不留由 AutoArmor / Save Armor 决定。
      if (InventoryUtil.isArmor(stack)) {
         return false;
      }
      ChestStealer stealer = this.getModule(ChestStealer.class);
      return stealer != null && stealer.isEnabled() && !stealer.skipRules.matches(stack) && stealer.takeRules.matches(stack);
   }

  /** 第一个链里有这组物品的格子（0-8），-1 = 没有。 */
   private int layoutSlotFor(ItemStack stack) {
      return this.eval().slotFor(stack);
   }

  /** 箱子里的这组物品是某个格子链里的物品，而且背包里还没有档次更高、或同档不比它差的。 */
   private boolean layoutWants(ItemStack stack) {
      if (mc.player == null) {
         return false;
      }
      wtf.moonlight.module.impl.player.loadout.tree.TreeEval eval = this.eval();
      for (int slot : eval.slotsFor(stack)) {
         if (eval.slotWants(mc.player.getInventory(), slot, stack)) {
            return true;
         }
      }
      return false;
   }

  /**
  * 从箱子拿这组物品时可以直接放进的快捷栏槽（0-8），没有返回 -1。只在结果与本模块之后的归位决定一致时给出：
  * 目标槽为空、未被锁、不是手持槽；更高优先级类别不占同一个槽；
  * 剑/弓/镐/斧必须严格优于背包里现有的同类，其余类别要求背包里还没有同类（有的话 shift-click 会先合并进去）。
  */
   public int preferredHotbarSlot(ItemStack stack) {
      if (!this.isEnabled() || mc.player == null) {
         return -1;
      }

      int layoutSlot = this.layoutSlotFor(stack);
      if (layoutSlot >= 0) {
  // 面板指定的格子：空着、不是手持、背包里还没有同规则的物品时直接放进去
         return this.layoutWants(stack)
            && mc.player.getInventory().getItem(layoutSlot).isEmpty()
            && layoutSlot != mc.player.getInventory().getSelectedSlot()
            && layoutSlot != SpoofSlotComponent.getRealSlot()
            && !this.isHotbarBlocked(layoutSlot) ? layoutSlot : -1;
      }

      int category = this.hotbarCategory(stack);
      if (category == -1) {
         return -1;
      }

      int target = defaultHotbarSlot(category);
      if (target < 0) {
         return -1;
      }
      if (target < 0
         || target > 8
         || this.eval().assigned(target)
         || !mc.player.getInventory().getItem(target).isEmpty()
         || target == mc.player.getInventory().getSelectedSlot()
         || target == SpoofSlotComponent.getRealSlot()
         || this.isHotbarBlocked(target)) {
         return -1;
      }

      double score = this.hotbarScore(stack, category);
      for (int i = 0; i < 36; i++) {
         int other = this.hotbarCategory(mc.player.getInventory().getItem(i));
         if (other == -1) {
            continue;
         }

         if (other < category && defaultHotbarSlot(other) == target) {
            return -1;
         }

         if (other == category) {
            boolean ranked = category <= 3;
            if (!ranked || this.hotbarScore(mc.player.getInventory().getItem(i), category) >= score) {
               return -1;
            }
         }
      }

      return target;
   }

   public boolean shouldKeepArmor(ItemStack stack) {
      if (!this.isEnabled() || !this.saveArmor.get() || !InventoryUtil.isArmor(stack)) {
         return false;
      }

      int armorType = armorType(stack);
      int equippedSlot = 39 - armorType;
      ItemStack equipped = mc.player.getInventory().getItem(equippedSlot);
      int bestSlot = -1;
      int candidateSlot = 40;
      double bestScore = Double.NEGATIVE_INFINITY;
      for (int slot = 0; slot < 40; slot++) {
         ItemStack current = mc.player.getInventory().getItem(slot);
         if (current == stack) {
            candidateSlot = slot;
         }
         if (armorType(current) == armorType) {
            double score = InventoryUtil.getArmorScore(current);
            if (score > bestScore) {
               bestSlot = slot;
               bestScore = score;
            }
         }
      }

      if (stack == equipped || bestSlot != -1 && stack == mc.player.getInventory().getItem(bestSlot)) {
         return true;
      }

  // 与 keepSpareArmor 的稳定排序一致：同分时槽号较小的优先。箱子/光标上的新候选排在已有同分备用甲之后。
      double score = InventoryUtil.getArmorScore(stack);
      int betterSpares = 0;
      for (int slot = 0; slot < 40; slot++) {
         ItemStack current = mc.player.getInventory().getItem(slot);
         if (slot != equippedSlot && current != stack && armorType(current) == armorType) {
            double currentScore = InventoryUtil.getArmorScore(current);
            if (currentScore > score || currentScore == score && slot < candidateSlot) {
               betterSpares++;
            }
         }
      }

      return betterSpares < this.saveArmorAmount.getValue().intValue();
   }

  /** 剑的保留分组：同材质下"有伤害附魔（锋利/火焰附加）"与"无"为两组。 */
   private static int swordVariant(ItemStack stack) {
      boolean enchanted = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), stack) > 0
         || InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(20), stack) > 0;
      return Item.getId(stack.getItem()) * 2 + (enchanted ? 1 : 0);
   }

  /** 每种材质最多留几把（Keep Multi Sword 打开时生效）；没单列的材质（铜、下界合金…）留 1 把。 */
   private int swordKeepLimit(Item item) {
      if (item == Items.WOODEN_SWORD) {
         return this.keepWoodSword.getValue().intValue();
      } else if (item == Items.STONE_SWORD) {
         return this.keepStoneSword.getValue().intValue();
      } else if (item == Items.IRON_SWORD) {
         return this.keepIronSword.getValue().intValue();
      } else if (item == Items.GOLDEN_SWORD) {
         return this.keepGoldSword.getValue().intValue();
      } else if (item == Items.DIAMOND_SWORD) {
         return this.keepDiamondSword.getValue().intValue();
      }
      return 1;
   }

  /**
  * Keep Multi Sword：除最好的一把之外，同材质"有伤害附魔 / 无"各保底留最好的那把，
  * 再按 {@link #swordKeepLimit(Item)} 补足数量（旧 1.8.9 版 InvManager 的行为）。Toss 规则点名的剑不算。
  */
   private Set<Integer> multiKeptSwords(List<Integer> swordSlots, int bestSlot) {
      Set<Integer> kept = new HashSet<>();
      if (bestSlot < 0 || swordSlots == null || swordSlots.isEmpty() || mc.player == null) {
         return kept;
      }

      Inventory inventory = mc.player.getInventory();
      List<Integer> rest = new ArrayList<>(swordSlots);
      rest.remove(Integer.valueOf(bestSlot));
  // 伤害高的先看：留下的永远是这一组里最好的那把
      rest.sort((a, b) -> Double.compare(InventoryUtil.getItemDamage(inventory.getItem(b)), InventoryUtil.getItemDamage(inventory.getItem(a))));
      Map<Item, Integer> counts = new HashMap<>();
      Set<Integer> variants = new HashSet<>();
      ItemStack bestStack = inventory.getItem(bestSlot);
      counts.put(bestStack.getItem(), 1);
      variants.add(swordVariant(bestStack));
      for (int slot : rest) {
         ItemStack stack = inventory.getItem(slot);
         if (this.eval().tossMatches(stack)) {
            continue;
         }
         if (variants.add(swordVariant(stack))) {
            kept.add(slot);
            counts.merge(stack.getItem(), 1, Integer::sum);
         }
      }

      for (int slot : rest) {
         ItemStack stack = inventory.getItem(slot);
         if (kept.contains(slot) || this.eval().tossMatches(stack)) {
            continue;
         }
         int count = counts.getOrDefault(stack.getItem(), 0);
         if (count < this.swordKeepLimit(stack.getItem())) {
            kept.add(slot);
            counts.put(stack.getItem(), count + 1);
         }
      }

      return kept;
   }

   private static int foodCategory(Item var0) {
      if (var0 == Items.ENCHANTED_GOLDEN_APPLE) {
         return 2;
      } else {
         return var0 == Items.GOLDEN_APPLE ? 1 : 0;
      }
   }

  /** 一次点击后的延迟：Humanize 时在 [Low, High] 内取截断正态，再按 Pause Chance 加一段停顿。 */
   private int sampleDelay(RangeValue range) {
      if (!this.humanize.get()) {
         return range.getValue().intValue();
      }

      return (int)Math.round(wtf.moonlight.util.player.HumanDelay.gaussian(range.getLow(), range.getHigh()))
         + (int)wtf.moonlight.util.player.HumanDelay.pause(this.pauseChance.getValue(), this.pauseTime.getLow(), this.pauseTime.getHigh());
   }

   private void updateNextClick(int var1) {
  // 记录这次点击换入的快捷栏槽（只有 moveToHotbar 会设置），点击失效时据此把该槽临时标记为锁槽
      this.lastMoveTarget = this.pendingMoveTarget;
      this.nextClick = Math.round((float)MathUtil.getRandom(var1, var1));
      this.timerUtil.reset();
      this.moved = true;
      this.pendingActionCheck = true;
   }

   private long inventorySignature() {
      long signature = 0L;

      for (int var1 = 0; var1 < 40; var1++) {
         ItemStack var2 = mc.player.getInventory().getItem(var1);
         signature = signature * 31L
            + (var2.isEmpty() ? 0L : (long)ItemStack.hashItemAndComponents(var2) * 31L + var2.getCount());
      }

      return signature;
   }

   private void closeInventory() {
      if (this.open) {
  // 原版服务端处理 C0D 时忽略 windowId，直接关闭当前打开的容器。
  // 此时若箱子等外部容器已打开，发 C0D 会把箱子在服务端关掉，之后 ChestStealer 的点击全部被丢弃（客户端预测已拿走 → 漏拿/幽灵物品）。
         if (this.sendInvStatus.get() && mc.player != null && mc.player.containerMenu == mc.player.inventoryMenu
            && mc.player.inventoryMenu.getCarried().isEmpty() && !(mc.gui.screen() instanceof InventoryScreen)) {
            PacketUtils.sendPacket(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
         }

         this.open = false;
      }
   }

   private int slot(int var1) {
      if (var1 >= 36) {
         return 8 - (var1 - 36);
      } else {
         return var1 < 9 ? var1 + 36 : var1;
      }
   }

   public boolean isMoved() {
      return this.moved;
   }

   public boolean isOpen() {
      return this.open;
   }
}
