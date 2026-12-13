package wtf.moonlight.component;

import com.cubk.EventTarget;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemUseAnimation;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.InventoryUtil;

/**
 * 防砍率统计（KillAura → Block Rate Display 的数据源）。
 *
 * <p><b>服务端格挡状态</b>按真正发到网络上的包推断（{@link #onWire} 由 NetworkManager.dispatchPacket 调用，
 * Blink / AutoGapple 缓存的包在真正发出时才计入，被扣下或丢弃的包不计）：
 * 手持剑的 C08 (face = 255) → 格挡；C07 RELEASE_USE_ITEM、开始使用其他物品 → 立即取消；
 * 切到不同的快捷栏槽（C09）、对当前手持槽的换物点击（C0E）→ 到下一个 C03 时才取消（服务端在处理移动包时才检查手持）。</p>
 *
 * <p>两个指标：</p>
 * <ul>
 *  <li><b>Uptime</b>：最近 {@link #WINDOW} tick 里，目标在 KillAura 格挡距离内的 tick 中，服务端处于格挡的占比；</li>
 *  <li><b>Hits</b>：战斗中自己收到 DamageEvent（含 Via 翻译的旧版受击）时服务端是否在格挡，保留最近 {@link #HIT_HISTORY} 次。</li>
 * </ul>
 * 脱战超过 {@link #IDLE_RESET_TICKS} tick 后下次进入战斗重新统计。
 */
public final class BlockRateComponent implements InstanceAccess {
   public static final int WINDOW = 100;
   public static final int HIT_HISTORY = 10;
   private static final int IDLE_RESET_TICKS = 60;

  /** 推断出的服务端格挡状态（网络线程/主线程都会写）。 */
   private static volatile boolean serverBlocking;
   private static volatile int serverSlot = -1;

   private static final boolean[] window = new boolean[WINDOW];
   private static int windowSize;
   private static int windowHead;
   private static int windowBlocked;

  /** 受击记录：0 = 空，1 = 格挡中受击，2 = 未格挡受击；hitHistory[0] 为最新。 */
   private static final byte[] hitHistory = new byte[HIT_HISTORY];
   private static int hitsTotal;
   private static int hitsBlocked;
   private static final ConcurrentLinkedQueue<Boolean> pendingHits = new ConcurrentLinkedQueue<>();

   private static int idleTicks = IDLE_RESET_TICKS;
   private static volatile long lastCombatTime;

  /** 开始格挡时服务端的手持槽；手持物被换掉（C0E 换物）时置 true。两者都只在下一个 C03 才生效。 */
   private static volatile int blockSlot = -1;
   private static volatile boolean heldSwapped;

  /**
  * NetworkManager.dispatchPacket 调用：只看真正写进网络的包。
  *
  * <p>按原版服务端时序建模：换手（C09 / C0E）本身不会取消格挡，服务端是在处理 C03
  * （EntityPlayerMP.onUpdateEntity → itemInUse != 当前手持 → clearItemInUse）时才清掉的。
  * 所以 AutoGapple 扣住 C03 期间、或 C08 先于 C03 把剑重新举起来时，服务端一直在格挡。</p>
  */
   public static void onWire(Packet<?> packet) {
      TargetBlockRate.onWire(packet);
      if (packet instanceof ServerboundUseItemPacket use) {
         ItemStack stack = mc.player == null ? ItemStack.EMPTY : mc.player.getItemBySlot(use.getHand() == InteractionHand.MAIN_HAND ? net.minecraft.world.entity.EquipmentSlot.MAINHAND : net.minecraft.world.entity.EquipmentSlot.OFFHAND);
  // ViaFabricPlus 在 ≤1.8 服上把剑右键翻译为旧格挡；新服则只有盾牌等真实使用物品会格挡。
         boolean blocking = InventoryUtil.isSword(stack) && ProtocolUtil.isOlderThanOrEqual1_8()
            || stack.is(Items.SHIELD) && ProtocolUtil.isNewerThanOrEqual1_9();
         if (blocking) {
            serverBlocking = true;
            blockSlot = serverSlot;
            heldSwapped = false;
         } else if (stack.getUseAnimation() != ItemUseAnimation.NONE) {
  // 金苹果/弓/药水等开始使用：itemInUse 被替换，不再是格挡
            serverBlocking = false;
         }
      } else if (packet instanceof ServerboundPlayerActionPacket action) {
         if (action.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
            serverBlocking = false;
         }
      } else if (packet instanceof ServerboundSetCarriedItemPacket held) {
         serverSlot = held.getSlot();
      } else if (packet instanceof ServerboundContainerClickPacket click) {
  // 玩家背包容器里快捷栏 n 的槽号是 36 + n；SWAP 的 button 是被交换的快捷栏下标
         int slot = serverSlot;
         if (serverBlocking && slot >= 0 && (click.containerInput() == ContainerInput.SWAP && click.buttonNum() == slot || click.slotNum() == 36 + slot)) {
            heldSwapped = true;
         }
      } else if (packet instanceof ServerboundMovePlayerPacket) {
         if (serverBlocking && (heldSwapped || serverSlot != blockSlot)) {
            serverBlocking = false;
         }
      }
   }

   public static boolean isServerBlocking() {
      return serverBlocking;
   }

  /** 最近窗口内的格挡覆盖率，没有样本时返回 -1。 */
   public static float uptime() {
      return windowSize == 0 ? -1.0F : (float)windowBlocked / windowSize;
   }

   public static int hitsTotal() {
      return hitsTotal;
   }

   public static int hitsBlocked() {
      return hitsBlocked;
   }

   public static byte hitAt(int index) {
      return hitHistory[index];
   }

  /** 正在战斗（或刚脱战 2 秒内）：控件据此淡入淡出。 */
   public static boolean inCombat() {
      return System.currentTimeMillis() - lastCombatTime < 1000L;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING || mc.player == null) {
         return;
      }

  // 26.2 uses DamageEvent for damage; HurtAnimation only controls the camera's hurt direction.
  // Via also translates legacy status 2 into DamageEvent. Count one authoritative signal per hit.
      if (event.getPacket() instanceof ClientboundDamageEventPacket hurt && hurt.entityId() == mc.player.getId()
         && (inCombat() || combatOpportunity())) {
         pendingHits.add(serverBlocking);
      }
   }

   private static boolean combatOpportunity() {
      KillAura ka = INSTANCE.getModuleManager().getModule(KillAura.class);
      return ka.isEnabled() && !ka.autoBlock.is("None") && ka.target != null && mc.player != null
         && mc.player.isAlive() && mc.player.distanceTo(ka.target) <= ka.blockRange.getValue() + 1.0F;
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null) {
         return;
      }

  // 当前手持槽与服务端同步（登录后服务端默认 0，客户端发 C09 才会变）
      if (serverSlot < 0) {
         serverSlot = mc.player.getInventory().getSelectedSlot();
         if (blockSlot < 0) {
            blockSlot = serverSlot;
         }
      }

      boolean opportunity = combatOpportunity();

      if (opportunity) {
         if (idleTicks >= IDLE_RESET_TICKS) {
            resetSamples();
         }

         idleTicks = 0;
         lastCombatTime = System.currentTimeMillis();
         push(serverBlocking);
      } else if (idleTicks < IDLE_RESET_TICKS) {
         idleTicks++;
      }

      Boolean hit;
      while ((hit = pendingHits.poll()) != null) {
         System.arraycopy(hitHistory, 0, hitHistory, 1, HIT_HISTORY - 1);
         hitHistory[0] = (byte)(hit ? 1 : 2);
         hitsTotal++;
         if (hit) {
            hitsBlocked++;
         }
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      serverBlocking = false;
      serverSlot = -1;
      blockSlot = -1;
      heldSwapped = false;
      idleTicks = IDLE_RESET_TICKS;
      lastCombatTime = 0L;
      resetSamples();
      pendingHits.clear();
   }

   private static void push(boolean blocked) {
      if (windowSize == WINDOW) {
         if (window[windowHead]) {
            windowBlocked--;
         }
      } else {
         windowSize++;
      }

      window[windowHead] = blocked;
      if (blocked) {
         windowBlocked++;
      }

      windowHead = (windowHead + 1) % WINDOW;
   }

   private static void resetSamples() {
      windowSize = 0;
      windowHead = 0;
      windowBlocked = 0;
      hitsTotal = 0;
      hitsBlocked = 0;
      java.util.Arrays.fill(hitHistory, (byte)0);
   }
}
