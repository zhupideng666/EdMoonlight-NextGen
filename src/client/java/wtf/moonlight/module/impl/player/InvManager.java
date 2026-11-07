package wtf.moonlight.module.impl.player;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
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
import wtf.moonlight.module.values.impl.BoolValue;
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
   private final ListValue modeValue = new ListValue("Mode", new String[]{"Basic", "OpenInv"}, "Basic", this);
   private final BoolValue sendInvStatus = new BoolValue("Send Inv Status", true, this);
   private final RangeValue throwDelay = new RangeValue("Throw Delay", 150.0F, 150.0F, 0.0F, 500.0F, this);
   private final RangeValue moveDelay = new RangeValue("Move Delay", 150.0F, 150.0F, 0.0F, 500.0F, this);
   private final RangeValue equipDelay = new RangeValue("Equip Delay", 150.0F, 150.0F, 0.0F, 500.0F, this);
   private final BoolValue autoArmor = new BoolValue("AutoArmor", true, this);
   private final BoolValue noArmorNearPlayers = new BoolValue("No Armor Near Players", true, this);
   private final SliderValue noArmorRange = new SliderValue("No Armor Range", 6.0F, 1.0F, 10.0F, this, this.noArmorNearPlayers::get);
   private final BoolValue saveArmor = new BoolValue("Save Armor", false, this);
   private final SliderValue saveArmorAmount = new SliderValue("Save Armor Amount", 1.0F, 1.0F, 4.0F, this);
   /**
    * 幽灵盔甲刷新：战斗中身上某件盔甲耐久很低时，定期让服务器重发整个背包。服务器那边甲已经碎了、客户端却没收到
    * 清空该槽的包时，客户端会一直显示"还剩几点耐久"，补碎甲（equipBrokenArmor）以为槽不空，永远不补。
    */
   private final BoolValue ghostArmorRefresh = new BoolValue("Ghost Armor Refresh", true, this);
   private final SliderValue ghostArmorDurability = new SliderValue("Ghost Armor Durability", 10.0F, 1.0F, 50.0F, 1.0F, this, this.ghostArmorRefresh::get);
   private final BoolValue dropItems = new BoolValue("Drop Items", true, this);
   private final BoolValue noAction = new BoolValue("No Action", false, this);
   /** 右键容器到窗口打开之间、以及关箱后这段时间不整理：窗口内容马上覆盖背包，按旧内容点击容易失步点错（同 Southside 的 Start Delay / 等窗口逻辑）。 */
   private final SliderValue startDelay = new SliderValue("Start Delay", 250.0F, 0.0F, 1000.0F, 50.0F, this);
   /** 吃/喝/拉弓时暂停整理：这些状态下 Grim 会吞掉背包点击，客户端按预测继续就会丢错/换错。 */
   private final BoolValue noUsing = new BoolValue("No Using", true, this);
   /** 剧毒/虚弱/缓慢等负面药水留着扔人，不当垃圾丢。 */
   private final BoolValue keepDebuffPotions = new BoolValue("Keep Debuff Potions", true, this);
   private final BoolValue stackMerge = new BoolValue("Stack Merge", true, this);
   public final BoolValue keepMultiSword = new BoolValue("Keep Multi Sword", false, this);
   private final SliderValue keepWoodSword = new SliderValue("Wooden Sword Keep", 1.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   private final SliderValue keepStoneSword = new SliderValue("Stone Sword Keep", 1.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   private final SliderValue keepIronSword = new SliderValue("Iron Sword Keep", 2.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   private final SliderValue keepGoldSword = new SliderValue("Gold Sword Keep", 1.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   private final SliderValue keepDiamondSword = new SliderValue("Diamond Sword Keep", 2.0F, 1.0F, 9.0F, 1.0F, this, this.keepMultiSword::get);
   public final BoolValue keepBucket = new BoolValue("Keep Bucket", true, this);
   public final BoolValue keepOtherFood = new BoolValue("Keep Other Food", false, this);
   public final BoolValue keepProjectiles = new BoolValue("Keep Projectiles", false, this);
   public final BoolValue keepFishingRod = new BoolValue("Keep Fishing Rod", false, this);
   private final SliderValue keepBlocks = new SliderValue("Keep Blocks", 0.0F, 0.0F, 16.0F, this);
   public final BoolValue keepOre = new BoolValue("Keep Ore", true, this);
   public final BoolValue keepKnockbackBall = new BoolValue("Keep Knockback Ball", true, this);
   private final SliderValue keepArrows = new SliderValue("Keep Arrows", 0.0F, 0.0F, 16.0F, this);
   private final SliderValue keepPearls = new SliderValue("Keep Pearls", 0.0F, 0.0F, 16.0F, this);
   private final SliderValue keepOres = new SliderValue("Keep Ores", 0.0F, 0.0F, 16.0F, this, this.keepOre::get);
   private final SliderValue keepKnockbackBalls = new SliderValue("Keep Knockback Balls", 0.0F, 0.0F, 16.0F, this, this.keepKnockbackBall::get);
   private final SliderValue swordSlot = new SliderValue("Sword Slot", 1.0F, 0.0F, 9.0F, this);
   private final SliderValue bowSlot = new SliderValue("Bow Slot", 6.0F, 0.0F, 9.0F, this);
   private final SliderValue throwableSlot = new SliderValue("Throwable Slot", 2.0F, 0.0F, 9.0F, this);
   private final SliderValue gappleSlot = new SliderValue("Gapple Slot", 3.0F, 0.0F, 9.0F, this);
   private final SliderValue blockSlot = new SliderValue("Block Slot", 4.0F, 0.0F, 9.0F, this);
   private final SliderValue pearlSlot = new SliderValue("EnderPearl Slot", 5.0F, 0.0F, 9.0F, this);
   private final SliderValue bucketSlot = new SliderValue("Bucket Slot", 7.0F, 0.0F, 9.0F, this);
   private final SliderValue potionSlot = new SliderValue("Potion Slot", 8.0F, 0.0F, 9.0F, this);
   private final SliderValue pickaxeSlot = new SliderValue("Pickaxe Slot", 8.0F, 0.0F, 9.0F, this);
   private final SliderValue axeSlot = new SliderValue("Axe Slot", 9.0F, 0.0F, 9.0F, this);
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
   private boolean startEquip = false;
   private long actedSignature = -1L;
   private boolean pendingActionCheck;
   private int staleContainerTicks;
   private final BoolValue stowDuplicates = new BoolValue("Stow Duplicates", true, this);
   /** 丢剑/斧时在聊天栏打印原因，排查"乱丢剑" */
   private final BoolValue debug = new BoolValue("Debug", false, this);
   private String lastGate = "";
   private long lastStatus;
   private String lastStatusLine = "";
   private String lastThrowDbg = "";

   /** Debug: where each tick stops (printed when it changes) to latest.log ([InvDbg]) and chat. */
   private void gate(String reason) {
      if (!this.debug.get() || reason.equals(this.lastGate)) {
         return;
      }

      this.lastGate = reason;
      this.dbg("gate: " + reason);
   }

   private void dbg(String msg) {
      if (!this.debug.get()) {
         return;
      }

      wtf.moonlight.Client.LOGGER.info("[InvDbg] {}", msg);
      DebugUtil.sendMessage("InvManager: " + msg);
   }

   /** Debug: once a second, printed when it changes. */
   private void dbgStatus() {
      if (!this.debug.get() || System.currentTimeMillis() - this.lastStatus < 1000L) {
         return;
      }

      this.lastStatus = System.currentTimeMillis();
      String line = "status ver=" + ProtocolUtil.targetVersion().getName() + " stateConfirm=" + usesStateConfirm()
         + " tracks=" + this.tracksInvConfirm() + " seen=" + this.invConfirmSeen + " misses=" + this.invConfirmMisses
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

   private void throwDbg(int invIndex, String why) {
      String key = invIndex + why;
      if (this.debug.get() && !key.equals(this.lastThrowDbg)) {
         this.lastThrowDbg = key;
         this.dbg("skip drop inv " + invIndex + " (" + mc.player.getInventory().getItem(invIndex).getHoverName().getString() + "): " + why);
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
    *    典型：捡到低级剑时正把高级剑换进剑槽，客户端以为剑槽里是低级剑并判为多余丢掉，服务器丢的却是高级剑。此时主动请求重发。
    */
   private long suspectSlots;
   private long suspectSince;
   private boolean suspectNeedsRequest;
   private long lastResyncRequest;
   private static final long SUSPECT_TIMEOUT = 3000L;
   private static final long RESYNC_REQUEST_INTERVAL = 1000L;
   private boolean invConfirmSeen;
   private boolean invConfirmUnsupported;
   private int invConfirmMisses;
   /** 每个盔甲部位补碎甲的下次允许重试时间。 */
   private final long[] brokenArmorRetryAt = new long[4];
   private boolean armorStagedThisTick;
   private long lastGhostArmorRefresh;

   @Override
   public void onDisable() {
      if (this.canOpenInventory()) {
         this.closeInventory();
      }

      this.actedSignature = -1L;
      this.pendingActionCheck = false;
      this.waitingWindow = false;
      this.containerOpenTime = 0L;
      java.util.Arrays.fill(this.blockedHotbarUntil, 0L);
      this.lastMoveTarget = -1;
      this.clearPendingInvClicks();
      this.suspectSlots = 0L;
      super.onDisable();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.clearPendingInvClicks();
      this.suspectSlots = 0L;
      this.pendingActionCheck = false;
      java.util.Arrays.fill(this.blockedHotbarUntil, 0L);
      this.staleContainerTicks = 0;
      this.open = false;
      this.waitingWindow = false;
      this.containerOpenTime = 0L;
      this.invConfirmSeen = false;
      this.invConfirmUnsupported = false;
      this.invConfirmMisses = 0;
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
   private boolean tracksInvConfirm() {
      return !this.invConfirmUnsupported;
   }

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
      this.invConfirmMisses = 0;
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
      if (usesStateConfirm()) {
         this.invConfirmSeen = true;
         this.invConfirmMisses = 0;
         this.clearPendingInvClicks();
      }
   }

   private void onInvStateConfirm() {
      this.invConfirmSeen = true;
      this.invConfirmMisses = 0;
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

      // 只把与这个槽相关的在途点击涉及的槽标为可疑，其余槽不受影响。
      long bit = 1L << slot;
      for (long mask : this.pendingInvSlots.values()) {
         if ((mask & bit) != 0L) {
            this.markSuspect(mask == -1L ? bit : mask, true);
         }
      }
   }

   private void clearPendingInvClicks() {
      this.pendingInvClicks.clear();
      this.pendingInvSlots.clear();
   }

   /** C0E 会改动的 inventoryContainer 槽位掩码，见 AbstractContainerMenu.slotClick。 */
   private static long touchedSlots(ServerboundContainerClickPacket click) {
      int slot = click.slotNum();
      int mode = click.containerInput().ordinal();
      if (mode == 1 || mode == 5 || mode == 6) {
         return -1L;
      }

      long mask = slot >= 0 && slot <= 44 ? 1L << slot : 0L;
      if (mode == 2 && click.buttonNum() >= 0 && click.buttonNum() < 9) {
         mask |= 1L << (36 + click.buttonNum());
      }

      return mask;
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
         boolean expired = false;
         long expiredMask = 0L;
         // 旧服（Via）：被接受的 S32 被丢弃，一个往返内没收到拒绝就算已接受，不计为"不回确认"。
         boolean acceptedInvisible = !usesStateConfirm();
         java.util.Iterator<java.util.Map.Entry<Short, Long>> it = this.pendingInvClicks.entrySet().iterator();
         while (it.hasNext()) {
            java.util.Map.Entry<Short, Long> entry = it.next();
            if (now - entry.getValue() > timeout) {
               Long mask = this.pendingInvSlots.remove(entry.getKey());
               expiredMask |= mask == null ? 0L : mask;
               it.remove();
               expired = true;
            }
         }

         if (expired && acceptedInvisible) {
            // 已接受，什么都不用做。
         } else if (expired && !this.invConfirmSeen && ++this.invConfirmMisses >= 2) {
            this.invConfirmUnsupported = true;
            this.dbg("server never confirms clicks -> confirm tracking off");
            this.clearPendingInvClicks();
         } else if (expired && this.invConfirmSeen && expiredMask != 0L) {
            // （掩码为 0 的是重发请求本身——点在 slot -1，不动任何槽；它没回音不再连锁请求，交给 SUSPECT_TIMEOUT 兜底。）
            // 这条连接平时会回 S32，这次却等不到：点击被服务器/反作弊静默吞掉（不执行、不回包、也不重发背包）。
            // 客户端已按预测挪了物品，以后都按错的背包整理——典型是"脱甲成功、穿甲被吞"：客户端以为穿上了不再重试，
            // 服务器那边一直光着（"只脱不穿"）。把涉及的槽标为可疑并请求重发，以服务器真实内容为准再整理。
            this.markSuspect(expiredMask, true);
            this.dbg("click unconfirmed after " + timeout + "ms, slots " + Long.toHexString(expiredMask) + " suspect, requesting resync");
         }
      }

      if (this.suspectSlots != 0L) {
         if (now - this.suspectSince > SUSPECT_TIMEOUT || !this.tracksInvConfirm()) {
            // 服务器一直不重发（插件拦截等）：不能永远不丢，放弃等待。
            this.dbg("suspect slots given up (" + (this.tracksInvConfirm() ? "timeout" : "no tracking") + ")");
            this.suspectSlots = 0L;
         } else if (this.suspectNeedsRequest && this.pendingInvClicks.isEmpty()) {
            // 静默失步服务器不会自己重发；在途点击都已结算后再请求，重发的内容才包含它们的结果。
            this.requestInvResync();
         }
      }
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
         // 此刻的背包点击可能撞上刚到位的 S30/S2F 造成失步（同 Southside 的 waitingResponse）。
         BlockPos pos = place.getHitResult().getBlockPos();
         if (mc.level != null && isContainerBlock(mc.level.getBlockState(pos).getBlock())) {
            this.waitingWindow = true;
            this.windowOpenTimer.reset();
         }
      }

      // 记录所有模块（本模块、ArmorBreaker、Scaffold、AutoGapple 等）在背包窗口上的点击，丢弃前要等它们被确认。
      if (var1.getState() == PacketEvent.State.OUTGOING
         && var1.getPacket() instanceof ServerboundContainerClickPacket click
         && click.containerId() == 0
         && this.tracksInvConfirm()) {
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
         this.drainMainThread();
         if (mc.player.tickCount <= 40) {
            this.gate("tickCount<=40");
            return;
         }

         this.dbgStatus();

         // 每 tick 结算在途点击：以前只在要丢东西/补碎甲时才顺带结算，客户端以为一切就绪（甲"已穿上"、没东西可丢）时
         // 被吞的点击永远不会被发现，也就不会请求重发。
         this.updateInvSync();
         this.armorStagedThisTick = false;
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
         if (!externalContainer
            && !containerSettling
            && !gappleSettling
            && !usingSlowItem
            && !this.waitingWindow
            && !(this.noAction.get() && (this.usingTicks < 5 || this.attackTicks < 10))
            && !(this.modeValue.is("OpenInv") && !(mc.gui.screen() instanceof InventoryScreen))
            && this.scaffoldGroundRefill()) {
            this.gate("scaffold ground refill");
            return;
         }

         if (this.noAction.get() && (this.placeTicks < 10 || this.usingTicks < 5 || this.attackTicks < 10)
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

         if (this.modeValue.is("OpenInv") && !(mc.gui.screen() instanceof InventoryScreen)) {
            this.gate("OpenInv: inventory not open");
            return;
         }

         // 补碎甲优先于丢弃/换槽，也不受失效锁影响（它有自己的重试间隔）。
         if (this.equipBrokenArmor()) {
            this.gate("equip broken armor");
            return;
         }

         this.gate("sorting");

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

         for (int var5 = 0; var5 < var6; var5++) {
            ItemStack var4 = mc.player.getInventory().getItem(var5);
            // stackSize<=0 的残留栈（Scaffold 放完最后一块后客户端不会立刻置空）当作空槽，见下方丢弃循环的说明。
            if (var4 != null && var4.getCount() > 0) {
               Item var3 = var4.getItem();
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
                        var21.add(var5);
                        var14 = best.swordSlot;
                     } else if (InventoryUtil.isPickaxe(var4)) {
                        var16 = best.pickaxeSlot;
                     } else if (InventoryUtil.isAxe(var4)) {
                        var17 = best.axeSlot;
                     } else if (this.keepOre.get() && InventoryUtil.isOre(var4)) {
                        oreSlots.add(var5);
                     } else if (this.keepKnockbackBall.get() && isKnockbackBall(var4)) {
                        knockbackBallSlots.add(var5);
                     } else if (var4.is(Items.ARROW)) {
                        arrowSlots.add(var5);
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
                              } else if (var5 == this.potionSlot.getValue() - 1.0F) {
                                 var19 = var5;
                              }
                           }
                        }
                     } else if (InventoryUtil.isFood(var4)) {
                        boolean var28 = InventoryUtil.isGoldenApple(var4);
                        if (var28 || this.keepOtherFood.get()) {
                           var27.add(var5);
                           if (var20 == -1) {
                              var20 = var5;
                           } else {
                              ItemStack curFoodStack = mc.player.getInventory().getItem(var20);
                              int curCategory = foodCategory(curFoodStack.getItem());
                              int newCategory = foodCategory(var3);
                              float curSaturation = curFoodStack.get(DataComponents.FOOD).saturation();
                              float newSaturation = var4.get(DataComponents.FOOD).saturation();
                              boolean curInGappleSlot = var20 == this.gappleSlot.getValue() - 1.0F;
                              boolean newInGappleSlot = var5 == this.gappleSlot.getValue() - 1.0F;
                              if (newCategory != curCategory) {
                                 if (newCategory > curCategory) {
                                    var20 = var5;
                                 }
                              } else if (newSaturation != curSaturation) {
                                 if (newSaturation > curSaturation) {
                                    var20 = var5;
                                 }
                              } else if (newInGappleSlot != curInGappleSlot) {
                                 if (newInGappleSlot) {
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
            if (this.keepMultiSword.get()) {
               var21.remove(Integer.valueOf(var14));
               var21.sort((var0, var1x) -> Double.compare(best.swordScoreArr[var1x], best.swordScoreArr[var0]));
               HashMap<Item, Integer> keptCount = new HashMap<>();
               ItemStack bestSword = mc.player.getInventory().getItem(var14);
               keptCount.put(bestSword.getItem(), 1);
               // 同材质的"附魔（锋利/火焰附加，伤害更高）"与"无附魔"两种各保底留一把（各留最好的那把），不受该材质保留数量限制，
               // ArmorBreaker 等需要在同材质的高/低伤害剑之间轮换。
               HashSet<Integer> keptVariants = new HashSet<>();
               keptVariants.add(swordVariant(bestSword));

               for (int swordSlot : var21) {
                  ItemStack swordStack = mc.player.getInventory().getItem(swordSlot);
                  if (keptVariants.add(swordVariant(swordStack))) {
                     var37.add(swordSlot);
                     keptCount.merge(swordStack.getItem(), 1, Integer::sum);
                  }
               }

               for (int swordSlot : var21) {
                  if (var37.contains(swordSlot)) {
                     continue;
                  }

                  ItemStack swordStack = mc.player.getInventory().getItem(swordSlot);
                  Item swordItem = swordStack.getItem();
                  int count = keptCount.getOrDefault(swordItem, 0);
                  if (count < this.maxKeepFor(swordItem)) {
                     var37.add(swordSlot);
                     keptCount.put(swordItem, count + 1);
                  }
               }
            }
         }

         // ArmorBreaker 在这些剑/斧之间轮换：不管 Keep Multi Sword 和每材质保留数量，一律不丢
         NewArmorBreaker armorBreaker = this.getModule(NewArmorBreaker.class);
         if (armorBreaker != null && armorBreaker.isEnabled()) {
            Set<Integer> ladderSlots = armorBreaker.ladderSlots();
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
            int var42 = (int)this.keepBlocks.getValue().floatValue();
            // Scaffold/Clutch 工作时不按 Keep Blocks 裁剪：手上那组越放越少，会被排到最后当成多余的丢掉。
            if (var42 > 0 && var22.size() > var42 && !this.blockActionActive()) {
               var22.sort(
                  (var0, var1x) -> {
                     ItemStack var2x = mc.player.getInventory().getItem(var0);
                     ItemStack var3x = mc.player.getInventory().getItem(var1x);
                     return var2x.getCount() != var3x.getCount()
                        ? Integer.compare(var3x.getCount(), var2x.getCount())
                        : Integer.compare(Item.getId(var3x.getItem()), Item.getId(var2x.getItem()));
                  }
               );
               var27.addAll(var22.subList(0, var42));
            } else {
               var27.addAll(var22);
            }
         }

         if (!arrowSlots.isEmpty()) {
            int keepArrowGroups = (int)this.keepArrows.getValue().floatValue();
            if (keepArrowGroups > 0 && arrowSlots.size() > keepArrowGroups) {
               arrowSlots.sort(
                  (var0, var1x) -> {
                     ItemStack var2x = mc.player.getInventory().getItem(var0);
                     ItemStack var3x = mc.player.getInventory().getItem(var1x);
                     return var2x.getCount() != var3x.getCount()
                        ? Integer.compare(var3x.getCount(), var2x.getCount())
                        : Integer.compare(var0, var1x);
                  }
               );
               var27.addAll(arrowSlots.subList(0, keepArrowGroups));
            } else {
               var27.addAll(arrowSlots);
            }
         }

         if (!oreSlots.isEmpty()) {
            int keepOreGroups = (int)this.keepOres.getValue().floatValue();
            if (keepOreGroups > 0 && oreSlots.size() > keepOreGroups) {
               oreSlots.sort(
                  (var0, var1x) -> {
                     ItemStack var2x = mc.player.getInventory().getItem(var0);
                     ItemStack var3x = mc.player.getInventory().getItem(var1x);
                     return var2x.getCount() != var3x.getCount()
                        ? Integer.compare(var3x.getCount(), var2x.getCount())
                        : Integer.compare(Item.getId(var3x.getItem()), Item.getId(var2x.getItem()));
                  }
               );
               var27.addAll(oreSlots.subList(0, keepOreGroups));
            } else {
               var27.addAll(oreSlots);
            }
         }

         if (!knockbackBallSlots.isEmpty()) {
            int keepKnockbackBallGroups = (int)this.keepKnockbackBalls.getValue().floatValue();
            if (keepKnockbackBallGroups > 0 && knockbackBallSlots.size() > keepKnockbackBallGroups) {
               knockbackBallSlots.sort(
                  (var0, var1x) -> {
                     ItemStack var2x = mc.player.getInventory().getItem(var0);
                     ItemStack var3x = mc.player.getInventory().getItem(var1x);
                     return var2x.getCount() != var3x.getCount()
                        ? Integer.compare(var3x.getCount(), var2x.getCount())
                        : Integer.compare(var0, var1x);
                  }
               );
               var27.addAll(knockbackBallSlots.subList(0, keepKnockbackBallGroups));
            } else {
               var27.addAll(knockbackBallSlots);
            }
         }

         if (!pearlSlots.isEmpty()) {
            int keepPearlGroups = (int)this.keepPearls.getValue().floatValue();
            List<Integer> keptPearls;
            if (keepPearlGroups > 0 && pearlSlots.size() > keepPearlGroups) {
               pearlSlots.sort(
                  (var0, var1x) -> {
                     ItemStack var2x = mc.player.getInventory().getItem(var0);
                     ItemStack var3x = mc.player.getInventory().getItem(var1x);
                     return var2x.getCount() != var3x.getCount()
                        ? Integer.compare(var3x.getCount(), var2x.getCount())
                        : Integer.compare(var0, var1x);
                  }
               );
               keptPearls = pearlSlots.subList(0, keepPearlGroups);
            } else {
               keptPearls = pearlSlots;
            }

            var27.addAll(keptPearls);

            for (int keptSlot : keptPearls) {
               if (var8 == -1 || keptSlot < var8) {
                  var8 = keptSlot;
               }
            }
         }

         Stream.of(var10, var11, var12, var13, var14, var16, var17, var18, var19, var20).filter(var0 -> var0 != -1).forEach(var27::add);

         boolean blockAction = this.blockActionActive();
         for (int var36 = 0; var36 < var6; var36++) {
            ItemStack var35;
            // 1. 不丢 stackSize<=0 的残留栈：Scaffold 直接调 onPlayerRightClick 放方块，放完最后一块后客户端槽里会留一个
            //    数量为 0 的 BlockItem（isGoodBlockStack 判无效），而服务器那边该槽已空。此时若 Scaffold/本模块刚把新的一组方块
            //    换进这个槽，服务器按槽号执行丢弃，就把刚换进来的整组方块丢出去了（"换方块时误丢方块"）。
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
                  if (var9 == -1) {
                     var9 = var36;
                     if (!this.keepBucket.get()) {
                        this.throwItem(var36);
                     }
                  }
               } else if (!(var34 instanceof SnowballItem) && !(var34 instanceof EggItem)) {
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
                     } else if (var35.is(Items.ARROW)) {
                        this.throwItem(var36);
                     } else if (var35.is(ItemTags.SHOVELS) || !this.isValidFast(var35, var36, best)) {
                        this.throwItem(var36);
                     } else if (InventoryUtil.isFood(var35) && !InventoryUtil.isGoldenApple(var35) && !this.keepOtherFood.get()) {
                        this.throwItem(var36);
                     }
                  }
               } else {
                  // var7 指向的堆叠可能在本 tick 刚被 throwItem 整组丢掉（槽位已同步置空），
                  // 直接读 stackSize 会 NPE 并被事件总线静默吞掉，导致整 tick 的移动/装备逻辑全部跳过。
                  ItemStack curThrowable = var7 == -1 ? null : mc.player.getInventory().getItem(var7);
                  if (var7 == -1 || curThrowable == null || var35.getCount() > curThrowable.getCount()) {
                     var7 = var36;
                     if (!this.keepProjectiles.get()) {
                        this.throwItem(var36);
                     }
                  } else if (var35.getCount() == curThrowable.getCount() && var36 == this.throwableSlot.getValue() - 1.0F) {
                     var7 = var36;
                  }
               }
            }
         }

         if (!this.startEquip) {
            this.nextClick = 50L;
            this.startEquip = true;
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

         // 本 tick 有盔甲刚被中转进快捷栏：后面的换槽（如珍珠槽就是中转槽）会把它挤回主背包，下一 tick 又中转、又被挤走，
         // 来回循环，这件甲就一直穿不上。等它下一 tick 穿上再做别的。
         if (this.armorStagedThisTick) {
            return;
         }

         if (!this.startMove) {
            this.startMove = true;
         }

         // 同一 tick 内一个快捷栏槽位只能被一个类别占用；否则两个类别（如默认的 MobEffects Slot 与
         // Pickaxe Slot 都是 8）会每 tick 互相把对方换出，导致 isMoved() 恒为 true 并卡死 ChestStealer。
         HashSet<Integer> claimedHotbar = new HashSet<>();
         this.reservedHotbar = this.reservedHotbarSlots(
            new SliderValue[]{
               this.swordSlot, this.bowSlot, this.pickaxeSlot, this.axeSlot, this.potionSlot,
               this.gappleSlot, this.throwableSlot, this.bucketSlot, this.pearlSlot, this.blockSlot
            },
            new int[]{var14, var15, var16, var17, var19, var20, var7, var9, var8, var18}
         );
         if (var14 != -1) {
            this.moveItemToSlot(var14, this.swordSlot, claimedHotbar);
         }

         if (var15 != -1) {
            this.moveItemToSlot(var15, this.bowSlot, claimedHotbar);
         }

         if (var16 != -1) {
            this.moveItemToSlot(var16, this.pickaxeSlot, claimedHotbar);
         }

         if (var17 != -1) {
            this.moveItemToSlot(var17, this.axeSlot, claimedHotbar);
         }

         if (var19 != -1) {
            this.moveItemToSlot(var19, this.potionSlot, claimedHotbar);
         }

         if (var20 != -1) {
            this.moveItemToSlot(var20, this.gappleSlot, claimedHotbar);
         }

         if (var7 != -1) {
            this.moveItemToSlot(var7, this.throwableSlot, claimedHotbar);
         }

         if (var9 != -1) {
            this.moveItemToSlot(var9, this.bucketSlot, claimedHotbar);
         }

         if (var8 != -1) {
            this.moveItemToSlot(var8, this.pearlSlot, claimedHotbar);
         }

         if (var18 != -1) {
            if (this.isEnabled(Scaffold.class)) {
               this.refillScaffoldBlocks(var18, claimedHotbar);
            } else {
               this.moveItemToSlot(var18, this.blockSlot, claimedHotbar);
            }
         }

         if (!this.moved && this.stackMerge.get()) {
            this.mergeStacks();
         }

         if (!this.moved && this.stowDuplicates.get()) {
            this.stowDuplicates(claimedHotbar);
         }

         if (this.canOpenInventory() && !this.moved) {
            this.closeInventory();
            this.startEquip = false;
            this.startMove = false;
         }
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

      if (++this.staleContainerTicks < 5) {
         return;
      }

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
    * <li>不往手持槽里换：放进另一个空的快捷栏槽，手上那组用完时 Scaffold 自己切过去（普通 C09）；</li>
    * <li>提前补：快捷栏里除了手上那组没有别的方块就补一组备用，不等用完。</li>
    * </ul>
    */
   private void refillScaffoldBlocks(int sourceSlot, Set<Integer> claimed) {
      if (!mc.player.onGround()) {
         return;
      }

      int[] plan = this.scaffoldRefillPlan(claimed);
      if (plan != null) {
         this.moveToHotbar(plan[0], plan[1]);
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

   /**
    * Scaffold 要补的一组方块：{主背包来源槽, 目标快捷栏槽}；快捷栏除手上那组外已有备用、背包里没有方块、或没地方放时为 null。
    * 快捷栏里已有的方块槽会记进 claimed，别的类别不去占。
    */
   private int[] scaffoldRefillPlan(Set<Integer> claimed) {
      int held = mc.player.getInventory().getSelectedSlot();
      if (wtf.moonlight.util.southside.scaffold.InventoryUtil.isFullBlock(mc.player.getInventory().getItem(held))) {
         claimed.add(held);
      }

      for (int hotbar = 0; hotbar < 9; hotbar++) {
         if (hotbar != held && wtf.moonlight.util.southside.scaffold.InventoryUtil.isFullBlock(mc.player.getInventory().getItem(hotbar))) {
            claimed.add(hotbar);
            return null; // 已有备用的一组
         }
      }

      // 备用的从主背包里找最大的一组
      int sourceSlot = -1;
      int best = 0;
      for (int slot = 9; slot < 36; slot++) {
         ItemStack stack = mc.player.getInventory().getItem(slot);
         if (wtf.moonlight.util.southside.scaffold.InventoryUtil.isFullBlock(stack) && stack.getCount() > best) {
            best = stack.getCount();
            sourceSlot = slot;
         }
      }

      if (sourceSlot == -1) {
         return null;
      }

      int preferred = (int)(this.blockSlot.getValue() - 1.0F);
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

   private void moveItemToSlot(int sourceSlot, SliderValue target, Set<Integer> claimed) {
      float value = target.getValue();
      if (value <= 0.0F) {
         return;
      }

      int targetSlot = (int)(value - 1.0F);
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
   private Set<Integer> reservedHotbarSlots(SliderValue[] values, int[] sources) {
      HashSet<Integer> slots = new HashSet<>();
      for (int i = 0; i < values.length; i++) {
         if (sources[i] != -1 && values[i].getValue() > 0.0F) {
            slots.add((int)(values[i].getValue() - 1.0F));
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
         if (hotbar == held || sourceSlot == held || isWeaponStack(src) || isWeaponStack(dst)) {
            return;
         }
      }

      this.pendingMoveTarget = hotbar;
      this.moveItem(sourceSlot, hotbar - 36);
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
                  this.updateNextClick(this.moveDelay.getValue().intValue());
               }

               return;
            }
         }
      }
   }

   /** 0-35 是否有空槽（shift-click 脱下盔甲能放进去）。 */
   private boolean hasEmptyStorageSlot() {
      for (int i = 0; i < 36; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack == null || stack.getCount() <= 0) {
            return true;
         }
      }

      return false;
   }

   /** 背包满时给主背包里的新甲临时中转的快捷栏槽：不是手持/spoof 槽、不是剑槽，优先没被类别占用的。 */
   private int armorStagingHotbar() {
      int held = mc.player.getInventory().getSelectedSlot();
      int realSlot = SpoofSlotComponent.getRealSlot();
      int swordHotbar = (int)(this.swordSlot.getValue() - 1.0F);
      int fallback = -1;
      for (int hotbar = 8; hotbar >= 0; hotbar--) {
         if (hotbar == held || hotbar == realSlot || hotbar == swordHotbar || this.isHotbarBlocked(hotbar)) {
            continue;
         }

         if (!this.reservedHotbar.contains(hotbar)) {
            return hotbar;
         }

         if (fallback == -1) {
            fallback = hotbar;
         }
      }

      return fallback;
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
      if (!this.modeValue.is("OpenInv") || !this.canMerge() || !mc.player.containerMenu.getCarried().isEmpty()) {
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

            this.doMergeClick(var0);
            this.doMergeClick(var2);
            if (!mc.player.containerMenu.getCarried().isEmpty()) {
               this.doMergeClick(var0);
            }

            this.updateNextClick(this.moveDelay.getValue().intValue());
            return;
         }
      }
   }

   private void doMergeClick(int var1) {
      if (this.canOpenInventory()) {
         this.openInventory();
      }

      this.invClick(this.slot(var1), 0, 0);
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
         return this.keepMultiSword.get() || slot == best.swordSlot;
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
         return InventoryUtil.isBuffPotion(stack) || this.keepDebuffPotions.get() && hasPotionEffects(stack);
      } else if (InventoryUtil.isFood(stack)) {
         return InventoryUtil.isGoodFood(stack);
      } else if (isKnockbackBall(stack)) {
         return this.keepKnockbackBall.get();
      } else if (item instanceof EnderpearlItem) {
         return true;
      } else {
         return InventoryUtil.isGoodItem(stack);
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
      // Scaffold 开着时，不动快捷栏里 Scaffold 正在用的方块（任何一组完整方块）：只允许把方块补进没有方块的快捷栏槽。
      // 日志里"弹一下"都发生在这里：手上那组还剩 60 块就被换出快捷栏 / 被别的物品挤走，几 tick 后再换回一组新的——
      // 每次换动快捷栏方块槽，客户端与服务器对"手里拿的是什么"短暂不一致，期间放的方块被服务器回滚，同一个位置反复放。
      // 刚丢掉一个 Grim 的幽灵 SetSlot、正在等服务器重发背包：客户端背包可能和服务器不一致，按它点会丢错/挪错东西
      if (wtf.moonlight.component.GrimPlaceComponent.inventoryResyncPending()) {
         this.clickDbg("SKIP (GrimPlace inventory resync pending)", slotId, button, mode);
         return false;
      }

      int other = mode == 2 ? button : -1;
      if (this.touchesScaffoldBlocks(slotId) || other >= 0 && this.isScaffoldBlockSlot(other)) {
         this.clickDbg("SKIP (scaffold blocks)", slotId, button, mode);
         return false;
      }

      this.clickDbg("click", slotId, button, mode);
      InventoryUtil.windowClickNoSprint(mc.player.inventoryMenu.containerId, slotId, button, mode);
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

   /** 把背包下标 from（0-35）的盔甲穿进空的盔甲槽 armorSlot（36-39）：快捷栏用数字键一次到位，主背包用拿起 + 放下。 */
   private boolean equipNoShift(int from, int armorSlot) {
      if (from < 9) {
         return this.invClick(this.slot(armorSlot), from, 2);
      }

      return this.pickupPlace(this.slot(from), this.slot(armorSlot));
   }

   /** 脱下盔甲槽 armorSlot 的盔甲：有空快捷栏槽用数字键换过去，否则拿起放进主背包空槽（调用方已确认有空槽）。 */
   private boolean unequipNoShift(int armorSlot) {
      int held = mc.player.getInventory().getSelectedSlot();
      int realSlot = SpoofSlotComponent.getRealSlot();
      for (int hotbar = 0; hotbar < 9; hotbar++) {
         if (hotbar != held && hotbar != realSlot && mc.player.getInventory().getItem(hotbar).isEmpty() && !this.isHotbarBlocked(hotbar)) {
            return this.invClick(this.slot(armorSlot), hotbar, 2);
         }
      }

      int target = this.firstEmptyMainSlot();
      return target != -1 && this.pickupPlace(this.slot(armorSlot), target);
   }

   /** 左键拿起 from 整组、左键放进空槽 to（容器槽号）。放下没发出去时把物品放回原槽，不让它留在光标上（关背包会掉在地上）。 */
   private boolean pickupPlace(int from, int to) {
      if (to < 0 || !mc.player.containerMenu.getCarried().isEmpty() || !this.invClick(from, 0, 0)) {
         return false;
      }

      if (!this.invClick(to, 0, 0) && !mc.player.containerMenu.getCarried().isEmpty()) {
         this.invClick(from, 0, 0);
      }

      return true;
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
         && wtf.moonlight.util.southside.scaffold.InventoryUtil.isFullBlock(mc.player.getInventory().getItem(hotbar));
   }

   private String lastClickDbg = "";

   /** 诊断：Scaffold 开着时把 InvManager 的每次背包点击写进 latest.log（[InvClick]，连续相同的 SKIP 只记一次）。 */
   private void clickDbg(String what, int slotId, int button, int mode) {
      String key = what + slotId + "/" + button + "/" + mode;
      if (what.startsWith("SKIP") && key.equals(this.lastClickDbg)) {
         return;
      }

      this.lastClickDbg = key;
      if (this.debug.get()) {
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
      // Scaffold/Clutch 工作时不丢东西：日志里 Scaffold 用完快捷栏方块后，本模块丢多余的剑（快捷栏 1）→ 同一 tick
      // 又把新的一组方块换进刚空出来的这一槽 → Scaffold 立刻拿它放方块；服务器那边丢弃没生效（或剑被重新捡回）
      // 槽里仍是剑，方块全被回滚，几 tick 后槽又变回剑再丢一次，无限循环（"弹"）。搭路时丢出的东西也会落在桥上被捡回。
      if (this.blockActionActive()) {
         this.throwDbg(var1, "Scaffold/Clutch active");
         return;
      }

      ItemStack stack = mc.player.getInventory().getItem(var1);
      if (stack != null && InventoryUtil.isSword(stack)
         && (var1 == mc.player.getInventory().getSelectedSlot() || var1 == SpoofSlotComponent.getRealSlot())) {
         return;
      }

      boolean weapon = stack != null && (InventoryUtil.isSword(stack) || InventoryUtil.isAxe(stack));
      if (weapon && this.weaponsBusy()) {
         this.throwDbg(var1, "ArmorBreaker busy");
         return;
      }

      if (SelectorDetectionComponent.selector(var1)) {
         this.throwDbg(var1, "server item (selector)");
      } else if (!this.dropItems.get()) {
         this.throwDbg(var1, "Drop Items off");
      }

      if ((!this.moved || this.nextClick <= 0L) && !SelectorDetectionComponent.selector(var1) && this.dropItems.get()) {
         // 丢弃不可逆：这一槽还有在途点击或可能已失步时，客户端看到的内容只是预测，先跳过这一槽（其他槽照丢，等待有上限）。
         // 光标上有物品时 mode 4 在客户端不生效、在服务器上却可能生效，同样不丢。
         // 跳过时不置 moved，不占用本 tick 的整理（换槽/装备照常进行）。
         if (!this.isSlotThrowSafe(var1) || !mc.player.containerMenu.getCarried().isEmpty()) {
            this.throwDbg(var1, !mc.player.containerMenu.getCarried().isEmpty() ? "cursor not empty"
               : "slot unconfirmed (pending=" + this.pendingInvClicks.size() + " suspect=" + Long.toHexString(this.suspectSlots) + ")");
            return;
         }

         if (this.canOpenInventory()) {
            this.openInventory();
         }

         if (this.invClick(this.slot(var1), 1, 4)) {
            this.updateNextClick(this.throwDelay.getValue().intValue());
            if (weapon && this.debug.get()) {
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
      int hotbarInv = var2 + 36 >= 0 && var2 + 36 < 9 ? var2 + 36 : -1;
      if (this.blockActionActive() && (!this.isSlotThrowSafe(var1) || hotbarInv >= 0 && !this.isSlotThrowSafe(hotbarInv))) {
         return;
      }

      if (!this.moved || this.nextClick <= 0L) {
         if (this.canOpenInventory()) {
            this.openInventory();
         }

         if (this.invClick(this.slot(var1), this.slot(var2), 2)) {
            this.updateNextClick(this.moveDelay.getValue().intValue());
         }
      }
   }

   private void equipItem(int var1) {
      // 同 moveItem：装备护甲只是背包内移动，不需要改名保护。
      // 已有一件甲中转进快捷栏时，本 tick 不再处理其他部位：Equip Delay 为 0 时同一 tick 会连续调用，几件甲都挑中同一个中转槽，
      // 后一件把前一件换回主背包。头盔总是第一个处理，于是总是被挤走、永远穿不上（"有时候不穿头盔"）。
      if (this.armorStagedThisTick) {
         return;
      }

      if ((!this.moved || this.nextClick <= 0L) && this.autoArmor.get()) {
         ItemStack var2 = mc.player.getInventory().getItem(var1);
         if (InventoryUtil.isArmor(var2)) {
            int var3 = 39 - armorType(var2);
            ItemStack var4 = mc.player.getInventory().getItem(var3);
            if (var4.isEmpty() || !(InventoryUtil.getArmorScore(var4) >= InventoryUtil.getArmorScore(var2))) {
               if (this.canOpenInventory()) {
                  this.openInventory();
               }

               boolean sent;
               if (!var4.isEmpty() && !this.hasEmptyStorageSlot()) {
                  // 背包满时 shift-click 脱下旧甲没地方放，服务器和客户端都不做任何事，失效检测连续三次后会把整个模块锁住。
                  // 改用数字键交换（mode 2）：新甲在快捷栏时直接与盔甲槽互换，旧甲落回新甲原来的位置；
                  // 新甲在主背包时先换到一个非手持的快捷栏槽，下一轮再互换。
                  if (var1 < 9) {
                     sent = this.invClick(this.slot(var3), var1, 2);
                  } else {
                     int hotbar = this.armorStagingHotbar();
                     if (hotbar == -1) {
                        return;
                     }

                     sent = this.invClick(this.slot(var1), hotbar, 2);
                     this.armorStagedThisTick = sent;
                  }
               } else if (!var4.isEmpty()) {
                  sent = this.noShiftClick() ? this.unequipNoShift(var3) : this.invClick(this.slot(var3), 0, 1);
               } else {
                  sent = this.noShiftClick() ? this.equipNoShift(var1, var3) : this.invClick(this.slot(var1), 0, 1);
               }

               if (sent) {
                  this.updateNextClick(this.equipDelay.getValue().intValue());
               }
            }
         }
      }
   }

   /**
    * 战斗中补碎甲：某个盔甲槽为空（盔甲被打碎）且背包里有同部位盔甲时，shift-click 把最好的一件穿上。
    * 不受攻击/放置/进食暂停与 No Armor Near Players 限制（目标槽是空的，不涉及脱甲），每 tick 最多一次点击，
    * 仍遵守点击间隔、OpenInv 模式与在途点击。盔甲槽为空时原版 shift-click 会优先把盔甲放进盔甲槽。
    * @return 本 tick 是否发出了点击
    */
   private boolean equipBrokenArmor() {
      if (!this.autoArmor.get() || mc.player.isRemoved() || !mc.player.containerMenu.getCarried().isEmpty()) {
         return false;
      }

      if (this.nextClick > 0L && !this.timerUtil.hasTimeElapsed(this.nextClick)) {
         return false;
      }

      if (this.modeValue.is("OpenInv") && !(mc.gui.screen() instanceof InventoryScreen)) {
         return false;
      }

      long now = System.currentTimeMillis();
      for (int armorType = 0; armorType < 4; armorType++) {
         int armorSlot = 39 - armorType;
         if (!mc.player.getInventory().getItem(armorSlot).isEmpty() || now < this.brokenArmorRetryAt[armorType]
            || !this.isSlotThrowSafe(armorSlot)) {
            continue;
         }

         int bestSlot = -1;
         double bestScore = -1.0;
         for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (!stack.isEmpty() && armorType(stack) == armorType) {
               double score = InventoryUtil.getArmorScore(stack);
               if (score > bestScore && this.isSlotThrowSafe(i)) {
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

         if (!(this.noShiftClick() ? this.equipNoShift(bestSlot, armorSlot) : this.invClick(this.slot(bestSlot), 0, 1))) {
            continue;
         }

         // 被服务器回滚（槽又变空）时不要每 tick 重试，隔一个往返再试。
         this.brokenArmorRetryAt[armorType] = now + Math.max(250L, Math.min(1500L, this.currentPing() * 2L + 100L));
         this.nextClick = this.equipDelay.getValue().intValue();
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
            if (this.debug.get()) {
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

   private boolean throwsItems() {
      return this.isEnabled() && this.dropItems.get();
   }

   /** 不论背包现状都会被丢的物品（只看物品本身和设置）：铲子、未开启对应保留选项的矿物/击退球/普通食物。 */
   public boolean isJunk(ItemStack stack) {
      if (!this.throwsItems() || stack == null || this.shouldKeepArmor(stack)) {
         return false;
      }

      Item item = stack.getItem();
      if (InventoryUtil.isOre(stack)) {
         return !this.keepOre.get();
      } else if (isKnockbackBall(stack)) {
         return !this.keepKnockbackBall.get();
      } else if (stack.is(ItemTags.SHOVELS)) {
         return true;
      } else {
         return InventoryUtil.isFood(stack) && !InventoryUtil.isGoldenApple(stack) && !this.keepOtherFood.get();
      }
   }

   /** 把一组新物品放进当前背包后，下一轮整理会不会把它丢掉（各组数上限、多剑保留数量等）。 */
   public boolean wouldDiscard(ItemStack stack) {
      if (!this.throwsItems() || stack == null) {
         return false;
      }

      if (this.isJunk(stack)) {
         return true;
      }

      Item item = stack.getItem();
      if (InventoryUtil.isOre(stack)) {
         return this.exceedsGroupLimit(stack, InventoryUtil::isOre, (int)this.keepOres.getValue().floatValue());
      } else if (isKnockbackBall(stack)) {
         return this.exceedsGroupLimit(stack, InvManager::isKnockbackBall, (int)this.keepKnockbackBalls.getValue().floatValue());
      } else if (item instanceof BlockItem) {
         return !this.blockActionActive()
            && InventoryUtil.isGoodBlockStack(stack)
            && this.exceedsGroupLimit(stack, s -> InventoryUtil.isBlock(s) && !InventoryUtil.isOre(s) && InventoryUtil.isGoodBlockStack(s), (int)this.keepBlocks.getValue().floatValue());
      } else if (stack.is(Items.ARROW)) {
         return this.exceedsGroupLimit(stack, s -> s.is(Items.ARROW), (int)this.keepArrows.getValue().floatValue());
      } else if (item instanceof EnderpearlItem) {
         return this.exceedsGroupLimit(stack, s -> s.getItem() instanceof EnderpearlItem, (int)this.keepPearls.getValue().floatValue());
      } else if (InventoryUtil.isSword(stack) && this.keepMultiSword.get()) {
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

         int limit = Math.max(this.maxKeepFor(item), otherVariant ? 2 : 1);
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
      } else if (item instanceof SnowballItem || item instanceof EggItem) {
         return this.keepProjectiles.get() ? 6 : -1;
      } else if (item instanceof BucketItem) {
         return this.keepBucket.get() ? 7 : -1;
      } else if (item instanceof EnderpearlItem) {
         return 8;
      } else {
         return item instanceof BlockItem && !InventoryUtil.isOre(stack) && InventoryUtil.isGoodBlockStack(stack) ? 9 : -1;
      }
   }

   private SliderValue hotbarSlotValue(int category) {
      return switch (category) {
         case 0 -> this.swordSlot;
         case 1 -> this.bowSlot;
         case 2 -> this.pickaxeSlot;
         case 3 -> this.axeSlot;
         case 4 -> this.potionSlot;
         case 5 -> this.gappleSlot;
         case 6 -> this.throwableSlot;
         case 7 -> this.bucketSlot;
         case 8 -> this.pearlSlot;
         default -> this.blockSlot;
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

   /**
    * 从箱子拿这组物品时可以直接放进的快捷栏槽（0-8），没有返回 -1。只在结果与本模块之后的归位决定一致时给出：
    * 目标槽为空、未被锁、不是手持槽；更高优先级类别不占同一个槽；
    * 剑/弓/镐/斧必须严格优于背包里现有的同类，其余类别要求背包里还没有同类（有的话 shift-click 会先合并进去）。
    */
   public int preferredHotbarSlot(ItemStack stack) {
      if (!this.isEnabled() || mc.player == null) {
         return -1;
      }

      int category = this.hotbarCategory(stack);
      if (category == -1) {
         return -1;
      }

      float value = this.hotbarSlotValue(category).getValue();
      if (value <= 0.0F) {
         return -1;
      }

      int target = (int)(value - 1.0F);
      if (target < 0
         || target > 8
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

         if (other < category && this.hotbarSlotValue(other).getValue() == value) {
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
      double bestScore = Double.NEGATIVE_INFINITY;
      for (int slot = 0; slot < 40; slot++) {
         ItemStack current = mc.player.getInventory().getItem(slot);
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

      // 与 keepSpareArmor 一致：身上穿的不占名额，背包最佳甲计入 N 件保留总数。
      double score = InventoryUtil.getArmorScore(stack);
      int betterSpares = 0;
      for (int slot = 0; slot < 40; slot++) {
         ItemStack current = mc.player.getInventory().getItem(slot);
         if (slot != equippedSlot && current != stack && armorType(current) == armorType
            && InventoryUtil.getArmorScore(current) >= score) {
            betterSpares++;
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

   private int maxKeepFor(Item var1) {
      if (var1 == Items.DIAMOND_SWORD) {
         return this.keepDiamondSword.getValue().intValue();
      } else if (var1 == Items.IRON_SWORD) {
         return this.keepIronSword.getValue().intValue();
      } else if (var1 == Items.GOLDEN_SWORD) {
         return this.keepGoldSword.getValue().intValue();
      } else if (var1 == Items.STONE_SWORD) {
         return this.keepStoneSword.getValue().intValue();
      } else if (var1 == Items.WOODEN_SWORD) {
         return this.keepWoodSword.getValue().intValue();
      } else {
         return 1;
      }
   }

   private static int foodCategory(Item var0) {
      if (var0 == Items.ENCHANTED_GOLDEN_APPLE) {
         return 2;
      } else {
         return var0 == Items.GOLDEN_APPLE ? 1 : 0;
      }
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
            + (var2.isEmpty() ? 0L : ((long)Item.getId(var2.getItem()) * 31L + var2.getDamageValue()) * 31L + var2.getCount());
      }

      return signature;
   }

   private void closeInventory() {
      if (this.open) {
         // 原版服务端处理 C0D 时忽略 windowId，直接关闭当前打开的容器。
         // 此时若箱子等外部容器已打开，发 C0D 会把箱子在服务端关掉，之后 ChestStealer 的点击全部被丢弃（客户端预测已拿走 → 漏拿/幽灵物品）。
         if (this.sendInvStatus.get() && mc.player != null && mc.player.containerMenu == mc.player.inventoryMenu) {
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
