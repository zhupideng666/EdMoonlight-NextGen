package wtf.moonlight.module.impl.combat;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.login.ServerboundKeyPacket;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.network.protocol.status.ServerboundStatusRequestPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.component.GrimPlaceComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.packet.PacketEvent.State;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.MoveMathEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.misc.Debug;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.Client;
import wtf.moonlight.util.render.ProgressBarRenderer;

@ModuleInfo(
   name = "AutoGapple",
   category = Categor.Combat
)
public class AutoGapple extends Module {
  /** Packet：快捷栏金苹果，攒 32 个 C03 一次放出（原 AutoGapple）。 */
   private static final String MODE_PACKET = "Packet";
  /** Instant：C09 → C08 → 32 个 C03 一次发完 → C09 切回（Moonlight-Recovered 原生 instantUse 还原）。 */
   private static final String MODE_INSTANT = "Instant";
   private final ListValue mode = new ListValue("Mode", new String[]{MODE_PACKET, MODE_INSTANT}, MODE_PACKET, this);
   private final SliderValue delay = new SliderValue("Delay", 50.0F, 0.0F, 1000.0F, 50.0F, this);
   private final SliderValue health = new SliderValue("Health", 15.0F, 0.0F, 40.0F, 0.5F, this);
  // ---- Instant（Moonlight-Recovered 原版设置） ----
   private final BoolValue includeOtherFood = new BoolValue("Include Other Food", false, this, this::isInstantMode);
   private final SliderValue minHunger = new SliderValue("Min Hunger", 12.0F, 1.0F, 20.0F, 1.0F, this,
      () -> this.isInstantMode() && this.includeOtherFood.get());
   private final BoolValue afterBlock = new BoolValue("After Block", false, this, this::isInstantMode);
   private final BoolValue noRegen = new BoolValue("No Regeneration", false, this, () -> !this.isPacketMode());
   private final BoolValue noAbsorption = new BoolValue("Stop When Absorption", false, this);
   private final BoolValue smartMode = new BoolValue("Smart Mode", false, this, this::isPacketMode);
   private final SliderValue count = new SliderValue("Use Count", 5.0F, 3.0F, 10.0F, 1.0F, this, () -> this.isPacketMode() && !this.smartMode.get());
   private final BoolValue noMove = new BoolValue("Stop Move When Eating", false, this, this::isPacketMode);
   public final BoolValue alwaysAttack = new BoolValue("Always Attack", false, this, this::isPacketMode);
   private final BoolValue autoClose = new BoolValue("Close When No Golden Apple", true, this);
   private final BoolValue lagValue = new BoolValue("Lag When In Air", false, this, this::isPacketMode);
   private final BoolValue invalidC03 = new BoolValue("Send Invalid C03", false, this, this::isPacketMode);
  /**
  * ArmorBreaker Attr Refresh（Always Attack 时）：吃苹果时 C03 全进缓存，服务端 attr 和暴击状态整口冻结，
  * ArmorBreaker 的梯子塌成"锋利种类数"级（10-23 trace：吃苹果时 ~4.4 dur/s/piece，平时 ~9）。
  * 开启后 ArmorBreaker 每个免疫周期可以让这里提前放出最早的一个缓存 C03（按原顺序，不改内容），
  * 服务端处理它时按当时手持刷新 attr，梯子多出一段 attr 级。只在一口苹果的前 3 tick 内放：再晚放，Grim Timer 的余额下限
  * 跟到放包那一刻，爆发的 32 个 C03 超出余额被取消，苹果吃不进去（见 ATTR_REFRESH_TIMER_SAFE）。
  */
   public final BoolValue attrRefresh = new BoolValue("ArmorBreaker Attr Refresh", false, this, () -> this.isPacketMode() && this.alwaysAttack.get());
   private final SliderValue attrRefreshCount = new SliderValue("Attr Refresh Per Cycle", 2.0F, 1.0F, 4.0F, 1.0F, this,
      () -> this.isPacketMode() && this.alwaysAttack.get() && this.attrRefresh.get());
  /**
  * Crit Freeze（Always Attack + ArmorBreaker）：整口苹果服务端暴击状态也冻结在开吃前最后一个写出的 C03。
  * 10-24 20:29/20:47 trace：在地面开吃 → 整口 predCrit 0 / S0B4 0，梯子 12/13.25/18.25 塌成 8/9.25/14.25。
  * 开新一口前服务端不在暴击状态就最多等 N tick（等的时候没冻结，ArmorBreaker 照常打满梯子），下落段再开吃。
  */
   private final BoolValue critFreeze = new BoolValue("Crit Freeze", true, this, () -> this.isPacketMode() && this.alwaysAttack.get());
   private final SliderValue critFreezeWait = new SliderValue("Crit Freeze Max Wait", 10.0F, 1.0F, 20.0F, 1.0F, this,
      () -> this.isPacketMode() && this.alwaysAttack.get() && this.critFreeze.get());
  /** 低于这个血量不等暴击，直接吃。 */
   private static final float CRIT_FREEZE_URGENT_HP = 8.0F;
   private int critWaitTicks = 0;
   private int lastCritWait = -1;
  /**
  * Aim Freeze（Always Attack）：整口苹果服务端转头冻结在开吃前最后一个写出的 C03，转头没对准目标时 Grim 会取消这口期间的刀。
  * 开新一口前目标在攻击距离内、服务端转头的射线没打中目标中间部分就最多等 N tick（等的时候没冻结，KillAura 照常转头），
  * 对准了再开吃；血量低于 CRIT_FREEZE_URGENT_HP 不等。
  */
   private final BoolValue aimFreeze = new BoolValue("Aim Freeze", true, this, () -> this.isPacketMode() && this.alwaysAttack.get());
   private final SliderValue aimFreezeWait = new SliderValue("Aim Freeze Max Wait", 4.0F, 1.0F, 10.0F, 1.0F, this,
      () -> this.isPacketMode() && this.alwaysAttack.get() && this.aimFreeze.get());
  /** 对准要打中目标碰撞箱往里缩这么多的部分，给吃的过程中目标移动留余量。 */
   private static final double AIM_FREEZE_MARGIN = 0.15;
   private int aimWaitTicks = 0;
   private int lastAimWait = -1;
  /**
  * Attr freeze (Always Attack + ArmorBreaker): the last written C03 before an apple also fixes the server attackDamage for
  * the whole apple. Only the chained burst put the best sword in that C03; the first apple and apples after a Crit/Aim wait
  * froze whatever ArmorBreaker had staged (11-19 trace: 15 of 26 such apples at the stone sword, attr 6). Wait up to
  * ATTR_FREEZE_MAX_WAIT ticks with the best sword in hand before starting.
  */
   private static final int ATTR_FREEZE_MAX_WAIT = 2;
   private int attrWaitTicks = 0;
   private int lastAttrWait = -1;
  /** Set while this tick returned from a Crit/Aim/Attr wait: the next C03 may freeze attr (read by ArmorBreaker). */
   private boolean freezeWaiting;
  /** 搭路中不开始（并中止）卡包吃苹果：卡包会把 Scaffold 的放置包扣到吃完才发，期间脚下没方块 → 掉落；
  * 爆发释放时服务器手持金苹果，扣住的放置包也会失败。 */
   private final BoolValue pauseOnScaffold = new BoolValue("Pause While Bridging", true, this, this::isPacketMode);
  // ---- Packet / Instant 共用状态 ----
   private final TimerUtil timer = new TimerUtil();
   public boolean eating = false;
   private int movingPackets = 0;
   private int slot = 0;
   private final LinkedBlockingQueue<Packet<?>> packets = new LinkedBlockingQueue<>();
   private boolean needSkip = false;
  /** 击退已把玩家带离地面（needSkip 期间），落地后才恢复空中卡包。 */
   private boolean velocityLifted = false;
   private int skipTicks = 0;
  /** 网络线程收到 S08 回拉后置位：主线程据此中止本次吃苹果、清缓存。 */
   private volatile boolean setbackPending = false;
  /** 回拉后的冷却 tick：期间不开始新的吃苹果，让服务器位置先同步。 */
   private int setbackCooldown = 0;
   private static final int SETBACK_COOLDOWN_TICKS = 10;
   private boolean attackedCheck = false;
   private boolean endCheck = false;
   private int eatFinishTicks = 0;
   private long eatStartTime = 0L;
   private float lastYaw;
   private float lastPitch;
  /**
  * 26.2：1.8 客户端每 tick 都发 C03（站着不动也发一个空的），这一口苹果正是靠攒满 32 个 C03（= 服务端 32 tick）一次放出吃完的。
  * 1.17+/26.2 客户端站着不动约 20 tick 才发一个移动包，攒不起来（进度一直 0）。吃的期间这一 tick 没有移动包进缓存时，
  * 补一个空的 C03 进缓存，和 1.8 客户端发出的包一致（经 Via 翻译后服务端收到的也一样）。
  */
   private boolean movedThisTick;
  /** Burst tick: this tick's own movement packet goes out directly (weapon attackDamage refresh, no extra Timer cost). */
   private boolean passMoveThisTick;
  /** Attacks saved during the apple, sent right after the burst tick's C03 (see passMoveThisTick). */
   private List<Packet<?>> attacksAfterMove;
   private final ProgressBarRenderer progressBar = new ProgressBarRenderer(30);

   public void onDisable() {
      this.eating = false;
      this.eatFinishTicks = 0;
      this.release();
   }

   public void onEnable() {
      this.packets.clear();
      this.endCheck = true;
      this.slot = -1;
      this.needSkip = false;
      this.velocityLifted = false;
      this.skipTicks = 0;
      this.setbackPending = false;
      this.setbackCooldown = 0;
      this.movingPackets = 0;
      this.eating = false;
      this.eatFinishTicks = 0;
   }

   private boolean isPacketMode() {
      return this.mode.is(MODE_PACKET);
   }

   private boolean isInstantMode() {
      return this.mode.is(MODE_INSTANT);
   }

   public boolean isEating() {
      return this.eating;
   }

  /**
  * ArmorBreaker 换武器的 C0E 是否要跟攻击一起进缓存。吃苹果攒包时 C02/C03 进缓存、C0E 直接发出，
  * 服务端先收到这一口里所有换手、最后才收到攻击 → 每一击都按"最后那把"结算，轮换完全失效。
  * Always Attack 开着时 C02 本身直接发出，C0E 也直接发才保持顺序，所以只在 C02 会进缓存时排队。
  */
   public boolean shouldQueueWeaponSwap() {
      return this.isEnabled() && this.eating && !this.alwaysAttack.get();
   }

  /**
  * 吃苹果 + Always Attack：C03 进缓存、C0E/C02 直接发出 → 服务端 attackDamage 属性停在"上一个真正放出的 C03 时的手持"，
  * 直到下一次放包（爆发后那一 tick 的放包、或没开 Send Invalid C03 时的分批放包）。
  */
   public boolean freezesAttr() {
      return this.isEnabled() && this.eating && this.alwaysAttack.get();
   }

  /** This tick's C03 goes out right after the burst and is the only C03 until the next burst (it fixes attr for the next apple). */
   public boolean freezeMoveThisTick() {
      return this.passMoveThisTick;
   }

  /** Waiting to start an apple (Crit/Aim/Attr Freeze): this tick's C03 may be the one that freezes attr for the apple. */
   public boolean freezeWaiting() {
      return this.isEnabled() && this.freezeWaiting;
   }

  /** ArmorBreaker 规划用：吃苹果冻结 attr 时每个免疫周期最多刷新几次（0 = 没开 / 没在冻结）。 */
   public int attrRefreshMax() {
      return this.freezesAttr() && this.attrRefresh.get() ? this.attrRefreshCount.getValue().intValue() : 0;
   }

  /**
  * Grim Timer: a movement packet in the middle of an apple moves the balance floor to that moment (lastMovementPlayerClock
  * minus 120 ms drift). The burst then spends 32 more ticks of balance from there, but only (33 - q) real ticks passed
  * since the refresh at queue size q. For q > 3 the last burst C03s go over and are cancelled: the server never finishes
  * the apple (12-05: "misses apples whenever KillAura attacks", Attr Refresh only fires with a KillAura target).
  */
   private static final int ATTR_REFRESH_TIMER_SAFE = 3;

  /** 现在能不能放：缓存里有 C03，且这一口才刚开始（见 ATTR_REFRESH_TIMER_SAFE，晚了放会让爆发超出 Timer 余额）。 */
   public boolean canRefreshAttr() {
      return this.attrRefreshMax() > 0 && this.movingPackets > 0 && this.movingPackets <= ATTR_REFRESH_TIMER_SAFE && !this.packets.isEmpty();
   }

  /**
  * 按原顺序放出缓存队首直到（含）第一个 C03（之前的非 C03 包一起放，保持顺序）。ArmorBreaker 先发 C0E 换手再调用，
  * 服务端处理这个 C03 时按新手持刷新 attackDamage 属性。主线程调用（MotionEvent PRE）。
  * @return 放出了一个 C03
  */
   public boolean refreshAttr() {
      if (!this.canRefreshAttr()) {
         return false;
      }

      while (!this.packets.isEmpty()) {
         Packet<?> packet = this.packets.poll();
         if (packet instanceof ServerboundChatPacket) {
  // 每 tick 的分隔标记（从不发出）。以前遇到就停：第一次刷新放走某 tick 的 C03 后队首就是它的标记，
  // 之后这口苹果的刷新全部失败（11-29 trace：每口苹果只刷新 0–1 次，规划器按能刷新把 attr 降到 6 后整口卡在 9.00）。
  // 丢掉它只是把那个已空的 tick 和下一 tick 合成一批，C03 数量和顺序都不变。
            continue;
         }

         this.sendPacketNoEvent(packet);
         if (packet instanceof ServerboundMovePlayerPacket) {
            this.movingPackets--;
            return true;
         }
      }

      return false;
   }

  /**
  * 复刻 Grim Reach 的 cancelBuffer：一刀射线没打中 → 1，之后每一刀命中 -0.25（每 tick 最多记一次）。
  * 大于 0 时 Grim 对每一刀都按转头做射线，打不中的直接取消。
  */
   private double reachBuffer = 0.0;
   private int reachBufferTick = -1;

  /**
  * Always Attack 吃苹果时 KillAura 的直发攻击：C02 直接发出、C03 全在缓存里，服务端（Grim Reach）按最后一个真正写出的
  * C03 的位置 + 转头做射线。整口苹果转头都停在开吃那一刻，目标一动 / KillAura 一转头射线就打不中 → Grim 判 Missed hitbox，
  * cancelBuffer=1 后接下来的刀全按转头校验、全被取消 = 空刀，而且吃完后还要再打中 4 刀才恢复。
  * 不能为此提前放 C03 补转头：吃的中途服务端一收到移动包，Timer 的下限就跟到当时，爆发那 32 个 C03 超出余额被 Timer 取消
  * （苹果吃不进去）并回拉。所以只挑能结算的刀发：服务端视角打得中的照发；打不中的只在 cancelBuffer 为 0 时发
  * （Grim 这时只查距离，这一刀会结算，随后被标记），其余不发。
  * KillAura 每次攻击前调用（不在冻结时也调，用来衰减 reachBuffer）。
  * @return 这一刀可以发
  */
   public boolean prepareDirectAttack(Entity target) {
      boolean hit = !this.freezesAttr() || target == null || this.serverCanHit(target);
      if (hit) {
         if (this.reachBufferTick != mc.player.tickCount) {
            this.reachBufferTick = mc.player.tickCount;
            this.reachBuffer = Math.max(0.0, this.reachBuffer - 0.25);
         }

         return true;
      }

      if (this.reachBuffer > 0.0 || this.serverReachDistance(target) > 3.0) {
         return false;
      }

      this.reachBuffer = 1.0;
      if (Debug.on(Debug.Channel.AUTO_GAPPLE)) {
         DebugUtil.sendMessage("Direct attack off aim (server rotation frozen), further misses held");
      }

      return true;
   }

  /**
  * Grim Reach 的目标碰撞箱：插值范围内所有可能位置的并集（这里用上一 tick 到当前位置近似）+ threshold 0.0005，
  * 1.8 客户端 +0.1，1.9+ 客户端 + movement threshold（1.18.2 以下 0.03，否则 0.0002）。
  */
   private AABB grimTargetBox(Entity target) {
      ProtocolUtil.Version version = ProtocolUtil.targetVersion();
      AABB box = target.getBoundingBox();
      AABB prev = box.move(target.xOld - target.getX(), target.yOld - target.getY(), target.zOld - target.getZ());
      box = box.minmax(prev);
      double expand = 0.0005 + (version.olderThanOrEqualTo(ProtocolUtil.Version.v1_8) ? 0.1 : (version.olderThan(ProtocolUtil.Version.v1_18_2) ? 0.03 : 0.0002));
      return box.inflate(expand, expand, expand);
   }

  /** Grim GrimPlayer.getPossibleEyeHeights */
   private static double[] grimEyeHeights() {
      ProtocolUtil.Version version = ProtocolUtil.targetVersion();
      if (version.newerThanOrEqualTo(ProtocolUtil.Version.v1_14)) {
         return new double[]{0.4, 1.27, 1.62};
      } else if (version.newerThanOrEqualTo(ProtocolUtil.Version.v1_9)) {
         return new double[]{0.4, 1.54, 1.62};
      } else {
         return new double[]{1.62F - 0.08F, 1.62F};
      }
   }

  /** 按最后写出的位置 / 转头（GrimPlaceComponent 记录）复刻 Grim Reach：服务端眼睛沿转头 3 格内能不能打中目标碰撞箱。 */
   private boolean serverCanHit(Entity target) {
      float[] rot = GrimPlaceComponent.lastSentRotation();
      if (rot == null) {
         return true;
      }

      return this.rayHits(rot, GrimPlaceComponent.claimedFeet(), this.grimTargetBox(target), grimEyeHeights());
   }

  /** 服务端眼睛（eyes 里的各个眼高）沿 rot 方向 3 格内能不能打中 box。 */
   private boolean rayHits(float[] rot, Vec3 feet, AABB box, double[] eyes) {
      Vec3 look = mc.player.getLookCustom(rot[0], rot[1]);
      for (double eye : eyes) {
         Vec3 eyePos = new Vec3(feet.x, feet.y + eye, feet.z);
         if (box.contains(eyePos)) {
            return true;
         }

         Vec3 end = eyePos.add(look.x * 6.0, look.y * 6.0, look.z * 6.0);
         Optional<Vec3> intercept = box.clip(eyePos, end);
         if (intercept.isPresent() && eyePos.distanceTo(intercept.get()) <= 3.0) {
            return true;
         }
      }

      return false;
   }

  /** Grim cancelBuffer 为 0 时的预检（getMinReachToBox）：服务端眼睛到目标碰撞箱的最近距离，不看转头。 */
   private double serverReachDistance(Entity target) {
      Vec3 feet = GrimPlaceComponent.claimedFeet();
      AABB box = this.grimTargetBox(target);
      double min = Double.MAX_VALUE;
      for (double eye : grimEyeHeights()) {
         double ex = feet.x;
         double ey = feet.y + eye;
         double ez = feet.z;
         double dx = ex - Math.max(box.minX, Math.min(ex, box.maxX));
         double dy = ey - Math.max(box.minY, Math.min(ey, box.maxY));
         double dz = ez - Math.max(box.minZ, Math.min(ez, box.maxZ));
         min = Math.min(min, Math.sqrt(dx * dx + dy * dy + dz * dz));
      }

      return min;
   }

  /** 由 ArmorBreaker 在 windowClick 前后置位（PacketEvent 同步触发），只对这一个 C0E 生效。 */
   public static boolean queueNextClick;

   public boolean isEatBurstNear() {
      return this.isEatBurstNear(4);
   }

   public boolean isEatBurstNear(int ticks) {
      return this.eating && this.movingPackets >= 32 - ticks;
   }

   public boolean isEatJustFinished() {
      return this.eatFinishTicks > 0;
   }

   /** Packet / Instant 会攒或一次放出移动包；Critical Grim / MoreKB / 破甲 Blink 不用为它让路。 */
   public boolean burstsMovePackets() {
      return this.isEnabled();
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (this.isInstantMode()) {
         if (this.eating || !this.packets.isEmpty()) {
            this.eating = false;
            this.release();
         }

         if (event.isPre()) {
            this.instantTick();
         }

         return;
      }

      if (event.isPost()) {
         this.passMoveThisTick = false;
         if (this.attacksAfterMove != null) {
  // no movement packet this tick after all (should not happen on 1.8): still send them
            List<Packet<?>> attacks = this.attacksAfterMove;
            this.attacksAfterMove = null;
            this.sendDeferredAttacks(attacks);
         }
      }

      if (event.isPost() && this.eating) {
         if (!this.movedThisTick) {
            this.movingPackets++;
            this.packets.add(new ServerboundMovePlayerPacket.StatusOnly(mc.player.onGround(), mc.player.horizontalCollision));
         }

         this.packets.add(new ServerboundChatPacket(
            "release", java.time.Instant.EPOCH, 0L, null,
            new net.minecraft.network.chat.LastSeenMessages.Update(0, new java.util.BitSet(20), net.minecraft.network.chat.LastSeenMessages.Update.IGNORE_CHECKSUM)
         ));
      }

      if (event.isPre()) {
         this.movedThisTick = false;
         this.freezeWaiting = false;
         if (mc.player == null || !mc.player.isAlive()) {
            this.eating = false;
            this.packets.clear();
            this.movingPackets = 0;
            this.endCheck = true;
            return;
         }

         if (this.eatFinishTicks > 0) {
            this.eatFinishTicks--;
         }

  // 被回拉：通常网络线程已经中止过（见 onPacket），这里兜底并进入冷却
         if (this.setbackPending) {
            this.abortForSetback();
         }

         if (this.setbackCooldown > 0) {
            this.setbackCooldown--;
            if (this.eating) {
               this.eating = false;
               this.release();
            }

            return;
         }

         if (!mc.gameMode.getPlayerMode().isSurvival() || !this.timer.hasTimeElapsed(this.delay.getValue().floatValue())) {
            this.eating = false;
            this.release();
            return;
         }

         LivingEntity target = ((KillAura)this.getModule(KillAura.class)).target;
         this.slot = this.getGApple();
         if (this.slot == -1 && this.autoClose.get() && !this.hasGappleInInventory()) {
            this.toggle();
            return;
         }

  // 滞回：这一口已经攒了包（movingPackets > 0）时，回血越过阈值也吃完这一口，不中途 release 丢进度；
  // 吃完（release 后 movingPackets = 0）就按阈值重新判断，不会一直吃到满血、一直处于减速状态。
         float hp = mc.player.getHealth();
         boolean wantEat = (hp < this.health.getValue() || this.eating && this.movingPackets > 0 && hp < mc.player.getMaxHealth())
            && !(this.noAbsorption.get() && !(this.eating && this.movingPackets > 0) && mc.player.getAbsorptionAmount() > 0.0F);
  // Clutch 自救期间（静默方块槽 / 珍珠冻结）同样暂停：爆发释放会发 C09 切回 currentItem，覆盖 Clutch 的服务器手持
         boolean clutchWorking = Clutch.isWorking();
         if (wantEat && (clutchWorking || this.pauseOnScaffold.get() && this.getModule(Scaffold.class).isBridging())) {
  // 普通 release：缓存包按原顺序发出（此时服务器手持仍是方块），已扣住的放置包照常生效
            if (this.eating) {
               this.eating = false;
               this.release();
               if (Debug.on(Debug.Channel.AUTO_GAPPLE)) {
                  DebugUtil.sendMessage(clutchWorking ? "Eat aborted: clutch" : "Eat aborted: bridging");
               }
            }

            return;
         }
         if (!wantEat) {
            this.critWaitTicks = 0;
            this.aimWaitTicks = 0;
            this.attrWaitTicks = 0;
         }

  // 新一口的冻结点：没在吃 → 上一个写出的 C03；刚爆发完接着吃（eating && endCheck）→ 下面 endCheck 放出的队首 C03
         if (this.slot != -1 && wantEat && (!this.eating || this.endCheck)
            && (this.waitCritFreeze(hp, target) || this.waitAimFreeze(hp, target) || this.waitAttrFreeze(hp, target))) {
            if (this.eating) {
               this.eating = false;
               this.release();
            }

  // This tick's C03 may be the freeze point of the next apple: put the highest attr sword in hand before it
  // (ArmorBreaker would otherwise stage its next attr source, often the stone sword, and the apple froze at 6)
            this.freezeWaiting = true;
            if (this.alwaysAttack.get() && this.isEnabled(NewArmorBreaker.class)) {
               this.getModule(NewArmorBreaker.class).beforeAttrFreeze(true);
            }

            return;
         }

         if (this.slot != -1 && wantEat) {
            if (!this.eating) {
               this.eatStartTime = System.currentTimeMillis();
            }

            if (!this.eating || this.endCheck) {
               this.lastCritWait = this.critWaitTicks;
               this.critWaitTicks = 0;
               this.lastAimWait = this.aimWaitTicks;
               this.aimWaitTicks = 0;
               this.lastAttrWait = this.attrWaitTicks;
               this.attrWaitTicks = 0;
            }

            this.eating = true;
            if (this.movingPackets >= 32) {
               if (this.slot != mc.player.getInventory().getSelectedSlot()) {
                  this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(this.slot));
               }

               this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
  // 1.9+ client on a 1.8 server (server-side ViaVersion WorldPacketRewriter1_9): a main hand USE_ITEM is checked
  // against Via's cached hand item, which is still the sword when C09 + USE go out together → cancelled as shield
  // blocking, the apple never starts. The off hand USE_ITEM is not cancelled and becomes the 1.8 right click with
  // the item really in hand (the apple after the C09). On a 1.9+ server it uses the off hand item (usually none).
               if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_9)) {
                  this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.OFF_HAND));
               }
  // 爆发释放：缓存的攻击包延后到切回武器之后再发（否则服务器按手持金苹果结算 = 空刀），
  // 缓存的右键使用包丢弃（否则会在服务器端重启 useItem，把这次吃苹果重置掉 = 漏吃）。
               List<Packet<?>> deferredAttacks = this.release(true);
               if (this.slot != mc.player.getInventory().getSelectedSlot()) {
                  this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
  // This tick's C03 (passMoveThisTick below) is the only C03 written until the next burst, so it fixes the
  // server attackDamage for the whole next apple: put the highest attr sword in hand first (C0E before that
  // C03). Without it the attr stayed at whatever ArmorBreaker last swapped in for sharpness (often the stone
  // sword) for the whole apple. The C08 below re-blocks, so ArmorBreaker must not block again here.
                  if (this.freezesAttr() && this.isEnabled(NewArmorBreaker.class)) {
                     this.getModule(NewArmorBreaker.class).beforeAttrFreeze(false);
                  }
  // No extra movement packet here: a 33rd C03/C04 per apple overspends Grim Timer by one tick each
  // apple; after 2-3 apples Timer sets back and every attack/block is dropped until the teleport is
  // accepted (11-16 logs). Instead this tick's own C03 (sent right after, from sendPosition) goes out
  // directly instead of into the next apple's queue: it refreshes attackDamage with the weapon before
  // KillAura's next attack and costs no extra Timer balance.
                  this.passMoveThisTick = true;
  // saved attacks resolve with the weapon only after that C03: send them right behind it
                  this.attacksAfterMove = deferredAttacks;
               } else {
                  this.sendDeferredAttacks(deferredAttacks);
               }

               ItemStack held = mc.player.getMainHandItem();
               if (held != null && InventoryUtil.isSword(held)) {
                  if (((KillAura)this.getModule(KillAura.class)).via.get()) {
                     PlayerUtil.sendViaC08(mc.player.getMainHandItem());
                  } else {
                     this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
                  }
               }

               if (Debug.on(Debug.Channel.AUTO_GAPPLE)) {
  // exact packets around the burst (held sword or not), to compare a working and a failing eat
                  GrimPlaceComponent.logWire("AutoGapple burst, held " + mc.player.getMainHandItem().getItem().getDescriptionId()
                     + " slot " + mc.player.getInventory().getSelectedSlot() + " gapple slot " + this.slot + " hp " + mc.player.getHealth());
                  DebugUtil.sendMessage("Ate gapple in " + (System.currentTimeMillis() - this.eatStartTime) + " ms"
                     + (this.lastCritWait > 0 ? " (crit wait " + this.lastCritWait + "t)" : "")
                     + (this.lastAimWait > 0 ? " (aim wait " + this.lastAimWait + "t)" : "")
                     + (this.lastAttrWait > 0 ? " (attr wait " + this.lastAttrWait + "t)" : ""));
               }

               this.eatStartTime = System.currentTimeMillis();
               this.eatFinishTicks = 3;
               this.timer.reset();
            } else if (this.endCheck
               || (
                  this.smartMode.get()
                     ? ((KillAura)this.getModule(KillAura.class)).targets.size() <= 1 && target != null && target.hurtTime <= 1 && !this.attackedCheck
                        || ((KillAura)this.getModule(KillAura.class)).targets.size() > 1 && mc.player.tickCount % 10 == 0
                     : mc.player.tickCount % this.count.getValue() == 0.0F
               )) {
               if (target != null && target.hurtTime == 0) {
                  this.attackedCheck = true;
               }

               if (this.invalidC03.get() && !this.endCheck) {
                  return;
               }

               this.endCheck = false;
  // 这批放出的 C03 会把服务端 attr 定格到放包时的手持（直到下次放包）：先让 ArmorBreaker 换上 attr 最高的剑
               if (this.freezesAttr() && !this.packets.isEmpty() && this.isEnabled(NewArmorBreaker.class)) {
                  this.getModule(NewArmorBreaker.class).beforeAttrFreeze(true);
               }

               while (!this.packets.isEmpty()) {
                  Packet<?> packet = this.packets.poll();
                  if (packet instanceof ServerboundChatPacket) {
                     break;
                  }

                  if (packet instanceof ServerboundMovePlayerPacket) {
                     this.movingPackets--;
                  }

                  this.sendPacketNoEvent(packet);
               }
            } else {
               this.attackedCheck = false;
            }
         } else if (this.eating) {
            this.eating = false;
            this.release();
         }
      }
   }

  /**
  * 开新一口前要不要再等一 tick：MotionEvent PRE 时上一个写出的 C03 就是这口苹果冻结用的服务端状态，
  * 它不暴击（站地上/上升段）就等，直到暴击、等满 Max Wait 或血量告急。
  */
   private boolean waitCritFreeze(float hp, LivingEntity target) {
      if (!this.alwaysAttack.get()
         || !this.critFreeze.get()
         || target == null
         || hp < CRIT_FREEZE_URGENT_HP
         || !this.isEnabled(NewArmorBreaker.class)
         || this.critWaitTicks >= this.critFreezeWait.getValue().intValue()
         || this.freezeCrit()) {
         return false;
      }

      this.critWaitTicks++;
      return true;
   }

  /**
  * 开新一口前要不要再等一 tick 让服务端转头对准目标：冻结用的转头 / 位置（见 freezeAimHits）打不中目标中间部分就等，
  * 直到对准、等满 Aim Freeze Max Wait、目标出了攻击距离或血量告急。
  */
   private boolean waitAimFreeze(float hp, LivingEntity target) {
      if (!this.alwaysAttack.get()
         || !this.aimFreeze.get()
         || target == null
         || hp < CRIT_FREEZE_URGENT_HP
         || this.aimWaitTicks >= this.aimFreezeWait.getValue().intValue()
         || this.serverReachDistance(target) > 3.0
         || this.freezeAimHits(target)) {
         return false;
      }

      this.aimWaitTicks++;
      return true;
   }

  /**
  * Wait a tick before a new apple while the last written C03 does not carry the highest attr sword: the wait branch swaps
  * it in, so the next tick's freeze point has it. A chained apple normally passes at once (the burst swaps before its own
  * C03); not below CRIT_FREEZE_URGENT_HP.
  */
   private boolean waitAttrFreeze(float hp, LivingEntity target) {
      if (!this.alwaysAttack.get()
         || target == null
         || hp < CRIT_FREEZE_URGENT_HP
         || !this.isEnabled(NewArmorBreaker.class)
         || this.attrWaitTicks >= ATTR_FREEZE_MAX_WAIT
         || this.getModule(NewArmorBreaker.class).attrFreezeReady()) {
         return false;
      }

      this.attrWaitTicks++;
      return true;
   }

  /** 这口苹果冻结的转头能打中目标中间部分吗：缓存里有待放的 C03 就用它的转头 / 位置（endCheck 只放到第一个 C01 为止），否则用上一个写出的。 */
   private boolean freezeAimHits(Entity target) {
      float[] rot = GrimPlaceComponent.lastSentRotation();
      Vec3 feet = GrimPlaceComponent.claimedFeet();
      if (this.eating) {
         for (Packet<?> packet : this.packets) {
            if (packet instanceof ServerboundChatPacket) {
               break;
            }

            if (packet instanceof ServerboundMovePlayerPacket c03) {
               if (c03.hasRot) {
                  rot = new float[]{c03.yRot, c03.xRot};
               }

               if (c03.hasPos) {
                  feet = new Vec3(c03.getX(feet.x), c03.getY(feet.y), c03.getZ(feet.z));
               }

               break;
            }
         }
      }

      if (rot == null) {
         return true;
      }

      AABB box = target.getBoundingBox().deflate(AIM_FREEZE_MARGIN, AIM_FREEZE_MARGIN, AIM_FREEZE_MARGIN);
  // 只用真实眼高：Grim 的 0.4 等备选眼高能蹭到腿，不代表转头对准了
      return this.rayHits(rot, feet, box, new double[]{mc.player.getEyeHeight()});
   }

  /** 这口苹果会冻结成暴击状态吗：缓存里有待放的 C03 就看它（endCheck 只放到第一个 C01 为止），否则看上一个写出的。 */
   private boolean freezeCrit() {
      if (this.eating) {
         for (Packet<?> packet : this.packets) {
            if (packet instanceof ServerboundChatPacket) {
               break;
            }

            if (packet instanceof ServerboundMovePlayerPacket c03) {
               return ArmorBreakerServerModel.predictCritAfter(mc.player, c03);
            }
         }
      }

      return ArmorBreakerServerModel.predictCrit(mc.player);
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (this.isInstantMode()) {
         return;
      }

      if (mc.player != null && mc.gameMode.getPlayerMode().isSurvival()) {
         Packet<?> packet = event.getPacket();
         if (event.getState() == State.OUTGOING) {
            if (packet instanceof ClientIntentionPacket
               || packet instanceof ServerboundHelloPacket
               || packet instanceof ServerboundStatusRequestPacket
               || packet instanceof ServerboundPingRequestPacket
               || packet instanceof ServerboundKeyPacket
               || packet instanceof ServerboundChatPacket) {
               return;
            }

  // 已被优先级更高的处理器（如 BlinkComponent）取消并接管的包不再重复缓存，否则释放时会发两遍
            if (event.isCancelled()) {
               return;
            }
  // Always Attack 的攻击、挥手和解除格挡必须同路发送，不能只直发攻击却缓存配套动作。
             if (this.eating && this.alwaysAttack.get()
                && (packet instanceof ServerboundAttackPacket || packet instanceof ServerboundSwingPacket
                   || packet instanceof ServerboundPlayerActionPacket action
                      && action.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM)) {
                return;
             }
            if (!(packet instanceof ServerboundSetCarriedItemPacket)
               && !(packet instanceof ServerboundContainerClickPacket && !queueNextClick)
               && !(packet instanceof ServerboundClientCommandPacket)
               && !(packet instanceof ServerboundContainerClosePacket)
  // Chunk batch flow control is a 26.2 client reply to the server's batch: holding it for a whole apple
  // stalls chunk loading, and it has no movement/attack ordering to preserve (1.8.9 had no such packet).
               && !(packet instanceof ServerboundChunkBatchReceivedPacket)
               && this.eating) {
               if (packet instanceof ServerboundMovePlayerPacket && this.passMoveThisTick) {
                  this.passMoveThisTick = false;
                  this.movedThisTick = true;
                  if (this.attacksAfterMove != null) {
                     List<Packet<?>> attacks = this.attacksAfterMove;
                     this.attacksAfterMove = null;
                     event.setCancelled(true);
                     this.sendPacketNoEvent(packet);
                     this.sendDeferredAttacks(attacks);
                  }
                  return;
               }

               if (packet instanceof ServerboundMovePlayerPacket c03) {
                  this.movingPackets++;
                  this.movedThisTick = true;
  // ArmorBreaker 的服务端 attr 模型按"产生时的手持"记：服务端处理这批缓存时，每个 C03 刷新的正是那时的手持
  // （C0E 也按序进了缓存）；只在发出时记会一直停在吃苹果前的那把
  // 只有换手 C0E 也进缓存时才按"产生时手持"记；Always Attack 开着时 C0E 直接发出，
  // 服务端 attr 一直停在上次真正写出的 C03，写出时再记才对
                  if (this.shouldQueueWeaponSwap()) {
                     ArmorBreakerServerModel.onQueued(c03);
                  }
                  if (c03.hasRot) {
                     this.lastYaw = c03.yRot;
                     this.lastPitch = c03.xRot;
                  }
               } else if (this.invalidC03.get()) {
                  return;
               }

               event.setCancelled(true);
               this.packets.add(packet);
            }
         } else if (packet instanceof ClientboundSetEntityMotionPacket wrapped && wrapped.id() == mc.player.getId()
            || packet instanceof ClientboundExplodePacket explosion
               && explosion.playerKnockback().filter(k -> k.x != 0.0 || k.y != 0.0 || k.z != 0.0).isPresent()) {
  // 击退：暂停空中卡包，直到击退把人带离地面再落地（见 onMoveMath），否则卡包会把击退位移吃掉 → 服务器回拉
            this.needSkip = true;
            this.velocityLifted = false;
            this.skipTicks = 0;
         } else if (packet instanceof ClientboundPlayerPositionPacket && this.eating) {
  // 吃的过程中被回拉：必须在客户端回复 C06 确认之前停止缓存，否则确认包被扣住、
  // 服务器一直等确认 → 之后所有移动和攻击都被忽略（持续漏吃 + 空刀，直到重开模块才恢复）。
            this.setbackPending = true;
            this.eating = false;
         }
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
  // 换世界/重生时丢弃旧世界的缓存包并重置状态，不再直接关闭模块（否则重生后模块一直是关的，表现为“不吃”）
      this.packets.clear();
      this.eating = false;
      this.movingPackets = 0;
      this.eatFinishTicks = 0;
      this.endCheck = true;
      this.needSkip = false;
      this.attackedCheck = false;
   }

   @EventTarget
   public void onMoveMath(MoveMathEvent event) {
      if (this.invalidC03.get()) {
         if (this.lagValue.get() && this.eating) {
            event.setCancelled(true);
         }
      } else if (this.eating
         && this.lagValue.get()
         && positionUpdateTicks() < 19
         && !this.needSkip
         && !mc.player.onGround()) {
         mc.player.setSprinting(false);
         mc.player.setDeltaMovement(0.0, 0.0, 0.0);
         event.setCancelled(true);
      } else if (this.needSkip) {
  // 击退期间正常走物理，等击退真正把人打飞再落地后才恢复卡包；
  // 地面上 5 tick 都没被带起来（击退被 Velocity 等吃掉）也恢复。
  // 只放一 tick 就恢复卡包会把剩余击退速度清零，服务器按击退轨迹校验不过 → 回拉。
         if (!mc.player.onGround()) {
            this.velocityLifted = true;
            this.skipTicks = 0;
         } else if (this.velocityLifted || ++this.skipTicks > 5) {
            this.needSkip = false;
            this.velocityLifted = false;
            this.skipTicks = 0;
         }
      }
   }

   private static java.lang.reflect.Field positionReminder;

   private static int positionUpdateTicks() {
      try {
         if (positionReminder == null) {
            positionReminder = net.minecraft.client.player.LocalPlayer.class.getDeclaredField("positionReminder");
            positionReminder.setAccessible(true);
         }

         return positionReminder.getInt(mc.player);
      } catch (ReflectiveOperationException e) {
         return 0;
      }
   }

  /**
  * 回拉后中止。客户端的 C06 确认（eating 已在网络线程置 false，不会被缓存）先于这里发出，
  * 此时再放出回拉前的旧移动包会被服务器当成新移动 → 再次回拉，所以丢弃缓存里的移动/攻击/挥手包，
  * 其余包（KeepAlive、挖掘、交易等）照常按顺序发出。冷却期内不开始新的吃苹果，空中卡包也随之停止。
  */
   private void abortForSetback() {
      this.setbackPending = false;
      this.eating = false;
      while (!this.packets.isEmpty()) {
         Packet<?> packet = this.packets.poll();
         if (!(packet instanceof ServerboundChatPacket)
            && !(packet instanceof ServerboundMovePlayerPacket)
            && !PacketUtils.isUseEntity(packet)
            && !(packet instanceof ServerboundSwingPacket)
            && !(packet instanceof ServerboundUseItemPacket)) {
            this.sendPacketNoEvent(packet);
         }
      }

      this.movingPackets = 0;
      this.endCheck = true;
      this.needSkip = false;
      this.velocityLifted = false;
      this.skipTicks = 0;
      this.setbackCooldown = SETBACK_COOLDOWN_TICKS;
      if (Debug.on(Debug.Channel.AUTO_GAPPLE)) {
         GrimPlaceComponent.logWire("AutoGapple setback while eating, held " + mc.player.getMainHandItem().getItem().getDescriptionId());
         DebugUtil.sendMessage("Setback while eating, eat aborted");
      }
   }

   @EventTarget
   @EventPriority(0)
   public void onSlowDown(SlowDownEvent event) {
      if (this.shouldSlow()) {
         event.setCancelled(false);
         event.setForward(0.0F);
         event.setStrafe(0.0F);
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.shouldSlow()) {
         if (this.noMove.get()) {
            event.setForward(0.0F);
            event.setStrafe(0.0F);
         } else {
            if (Math.abs(event.getForward()) > 0.2F) {
               event.setForward(event.getForward() * 0.2F);
            }

            if (Math.abs(event.getStrafe()) > 0.2F) {
               event.setStrafe(event.getStrafe() * 0.2F);
            }
         }
      }
   }

   private void release() {
      this.release(false);
   }

  /**
  * 释放缓存包。
  *
  * @param burst true = 吃完苹果的爆发释放（此时服务器手持金苹果）：攻击/挥手包不在这里发，按目标去重后返回给调用者，
  *  在切回武器后补发；右键使用（face=255 的 C08）丢弃，避免重启服务器端 useItem。
  */
   private List<Packet<?>> release(boolean burst) {
      List<Packet<?>> deferred = new ArrayList<>();
      if (mc.getConnection() != null) {
         int count = 0;
         boolean airRelease = this.lagValue.get() && mc.player != null && !mc.player.onGround();

         while (!this.packets.isEmpty()) {
            Packet<?> packet = this.packets.poll();
            if (burst) {
               if (packet instanceof ServerboundAttackPacket
                  || packet instanceof ServerboundSwingPacket) {
                  deferred.add(packet);
                  continue;
               }

               if (packet instanceof ServerboundUseItemPacket) {
                  continue;
               }
            }

  // 只丢弃 RELEASE_USE_ITEM（吃的过程中 KillAura 解格挡发的）；挖掘类 C07 照常发出，避免 BedNuker 等挖掘状态不同步
            boolean releaseUse = packet instanceof ServerboundPlayerActionPacket c07 && c07.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM;
  // C0E 只会是 ArmorBreaker 排进来的换武器（queueNextClick），必须照原顺序发出，丢了客户端/服务端背包就错位
            if (!(packet instanceof ServerboundChatPacket)
               && !releaseUse
               && !(packet instanceof ServerboundContainerClosePacket)) {
               if (this.invalidC03.get()) {
                  if (packet instanceof ServerboundMovePlayerPacket) {
                     if (count == 0) {
                        this.sendPacketNoEvent(new ServerboundMovePlayerPacket.Rot(this.lastYaw, this.lastPitch, mc.player.onGround(), mc.player.horizontalCollision));
                     } else {
                        this.sendPacketNoEvent(new ServerboundMovePlayerPacket.StatusOnly(mc.player.onGround(), mc.player.horizontalCollision));
                     }

                     count++;
                  }
               } else if (airRelease && packet instanceof ServerboundMovePlayerPacket) {
                  if (count == 0) {
                     this.sendPacketNoEvent(new ServerboundMovePlayerPacket.Rot(this.lastYaw, this.lastPitch, mc.player.onGround(), mc.player.horizontalCollision));
                  } else {
                     this.sendPacketNoEvent(new ServerboundMovePlayerPacket.StatusOnly(mc.player.onGround(), mc.player.horizontalCollision));
                  }

                  count++;
               } else {
                  this.sendPacketNoEvent(packet);
               }
            }
         }

         this.endCheck = true;
         this.movingPackets = 0;
      }

      return deferred;
   }

  /**
  * 补发爆发期间缓存的攻击：服务器受击无敌帧内同一目标只会结算一次，所以每个目标只保留最后一次攻击，
  * 挥手顺序与 AttackOrder 一致（1.8 先挥手后攻击，高版本反之）。
  */
   private void sendDeferredAttacks(List<Packet<?>> deferred) {
      LinkedHashMap<Integer, ServerboundAttackPacket> lastAttack = new LinkedHashMap<>();
      for (Packet<?> packet : deferred) {
         if (packet instanceof ServerboundAttackPacket c02) {
            int id = c02.entityId();
            lastAttack.remove(id);
            lastAttack.put(id, c02);
         }
      }

      boolean swingFirst = ProtocolUtil.isOlderThanOrEqual1_8();
      for (ServerboundAttackPacket attack : lastAttack.values()) {
         if (!wtf.moonlight.util.player.AuraAttackGuard.allowReplay(attack)) {
            continue;
         }
         if (swingFirst) {
            this.sendPacketNoEvent(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
            this.sendPacketNoEvent(attack);
         } else {
            this.sendPacketNoEvent(attack);
            this.sendPacketNoEvent(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
         }
      }
   }

  /**
  * 需要按“正在吃东西”减速：正在攒包吃，或下一 tick 就会开始吃（MoveInput 在 onMotion 之前，提前一 tick 减速，
  * 保证缓存进来的第一个 C03 也是减速后的，服务端按吃东西校验 NoSlow 不会出问题）。
  * 以前只要快捷栏里有金苹果就一直 20% 速度 + 不能疾跑（格挡时直接 0 速度），满血也一样，打架时站桩挨打、没有疾跑击退，
  * 受到的总伤害明显比别人高。
  */
   private boolean shouldSlow() {
      if (mc.player == null || !this.isPacketMode() || this.getGApple() == -1) {
         return false;
      }

      if (this.eating) {
         return true;
      }

      return this.setbackCooldown <= 0
         && mc.gameMode.getPlayerMode().isSurvival()
         && this.timer.hasTimeElapsed(this.delay.getValue().floatValue())
         && mc.player.getHealth() < this.health.getValue();
   }

  /** 快捷栏里的金苹果槽位；纯查询，无副作用（SlowDown/MoveInput 每帧都会调用）。 */
   private int getGApple() {
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack != null && InventoryUtil.isGoldenApple(stack)) {
            return i;
         }
      }

      return -1;
   }

  /** 整个背包（含主背包）是否还有金苹果。快捷栏没有但背包有时等 InvManager 拿上来，不自动关闭。 */
   private boolean hasGappleInInventory() {
      for (int i = 0; i < 36; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack != null && InventoryUtil.isGoldenApple(stack)) {
            return true;
         }
      }

      return false;
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.isInstantMode()) {
         this.progressBar.submit("Eating", 0.0F, "0/32", false);
         return;
      }

  // 进食需要攒 32 个移动包：直接显示 n/32，比百分比更直观
      this.progressBar.submit("Eating", (float)this.movingPackets / 32.0F, Math.min(32, this.movingPackets) + "/32", this.eating);
   }
  /** No Regeneration：已有生命恢复时不吃；Stop When Absorption：还有伤害吸收时不吃。 */
   private boolean blockedByEffects() {
      return this.noRegen.get() && mc.player.hasEffect(MobEffects.REGENERATION)
         || this.noAbsorption.get() && mc.player.getAbsorptionAmount() > 0.0F;
   }

  // ================= Instant（Moonlight-Recovered AutoGapple.instantUse，原生代码按调用序列还原） =================

   private void instantTick() {
      if (mc.player == null || !mc.player.isAlive() || !mc.gameMode.getPlayerMode().isSurvival()) {
         return;
      }

      if (!this.timer.hasTimeElapsed(this.delay.getValue().floatValue())) {
         return;
      }

      int gapple = this.getGApple();
      if (gapple == -1 && this.autoClose.get() && !this.hasGappleInInventory()) {
         this.toggle();
         return;
      }

      if (gapple != -1 && mc.player.getHealth() < this.health.getValue() && !this.blockedByEffects()) {
         this.instantUse(gapple, "gapple");
         this.timer.reset();
         return;
      }

  // Include Other Food：饥饿值低于 Min Hunger 时吃快捷栏里饱和度最高的其他食物
      if (this.includeOtherFood.get() && mc.player.getFoodData().getFoodLevel() < this.minHunger.getValue()) {
         int food = this.getOtherFood();
         if (food != -1) {
            this.instantUse(food, "food");
            this.timer.reset();
         }
      }
   }

  /** 快捷栏里饱和度最高的非金苹果食物（原版 getOtherFood：ItemFood 且不是 ItemAppleGold，按 getSaturationModifier 取最大）。 */
   private int getOtherFood() {
      int best = -1;
      float bestSaturation = -1.0F;
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack == null || InventoryUtil.isGoldenApple(stack)) {
            continue;
         }

         FoodProperties food = stack.get(DataComponents.FOOD);
         if (food != null && food.saturation() > bestSaturation) {
            bestSaturation = food.saturation();
            best = i;
         }
      }

      return best;
   }

  /**
  * 原版（1.8）序列：C09(slot) → C08(该槽物品) → 32 × C03 → C09(currentItem) → C03 → 手持剑时重新格挡。
  * 32 个 C03 让服务端一 tick 内走完 32 tick 的进食。
  */
   private void instantUse(int gapple, String what) {
      int current = mc.player.getInventory().getSelectedSlot();
      if (gapple != current) {
         this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(gapple));
      }

      this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
  // 同 Packet 爆发：服务端 Via（1.8 服）按缓存的手持判主手 USE_ITEM，副手 USE_ITEM 才会变成 1.8 右键
      if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_9)) {
         this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.OFF_HAND));
      }

      boolean onGround = mc.player.onGround();
      boolean collision = mc.player.horizontalCollision;
      for (int i = 0; i < 32; i++) {
         this.sendPacketNoEvent(new ServerboundMovePlayerPacket.StatusOnly(onGround, collision));
      }

      if (gapple != current) {
         this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(current));
      }

      this.sendPacketNoEvent(new ServerboundMovePlayerPacket.StatusOnly(onGround, collision));
  // After Block：吃完手持剑时重新格挡
      ItemStack held = mc.player.getMainHandItem();
      if (this.afterBlock.get() && held != null && InventoryUtil.isSword(held)) {
         if (((KillAura)this.getModule(KillAura.class)).via.get()) {
            PlayerUtil.sendViaC08(held);
         } else {
            this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
         }
      }

      if (Debug.on(Debug.Channel.AUTO_GAPPLE)) {
         DebugUtil.sendMessage("[Instant] ate " + what + " from slot " + gapple + ", hp " + mc.player.getHealth()
            + ", food " + mc.player.getFoodData().getFoodLevel());
      }
   }
}
