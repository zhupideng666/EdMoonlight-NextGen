package wtf.moonlight.module.impl.combat;
import net.minecraft.world.phys.AABB;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;

import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.InventoryUtil;

/**
 * ArmorBreaker Smart Rung 用的"服务端视角"估计，按真正写进网络的包推断（NetworkManager.dispatchPacket 调用 {@link #onWire}，
 * Blink / AutoGapple 缓存的包在真正发出时才计入）。
 *
 * <p>1.8.9 服务端 C02 结算（Player.attackTargetEntityWithCurrentItem）：
 * {@code amount = attackDamage属性 × (暴击 ? 1.5 : 1) + 附魔加成(当前手持)}。</p>
 * <ul>
 *   <li>attackDamage 属性里的物品修饰只在处理 C03 时刷新（NetHandlerPlayServer.processPlayer → onUpdateEntity →
 *       LivingEntity.onUpdate 装备比对），所以取的是"上一个 C03 写出时的手持"；</li>
 *   <li>暴击看服务端的 onGround / fallDistance，它们同样来自 C03（processPlayer 设 onGround、handleFalling 累积下落）；</li>
 *   <li>附魔加成实时读当前手持，所以换手当 tick 就生效。</li>
 * </ul>
 * 只读写几个 volatile 标量，网络线程/主线程都可能调用 onWire。
 */
public final class ArmorBreakerServerModel {
   /** 上一个写出的 C03 时手持物品的 attr（不含药水）；NaN = 还没观察到 C03。 */
   private static volatile float wireItemAttr = Float.NaN;
   private static volatile boolean serverOnGround = true;
   private static volatile float serverFallDistance;
   private static volatile double lastY = Double.NaN;
   private static volatile double lastX;
   private static volatile double lastZ;
   /** 服务端手持的快捷栏槽位（最后一个写出的 C09）；-1 = 还没观察到，退回客户端 currentItem。
    * AutoGapple 爆发释放时服务端手持是金苹果（C09 切过去）而客户端 currentItem 仍是剑，只看客户端会把这批 C03 记成剑的 attr。 */
   private static volatile int wireSlot = -1;

   private ArmorBreakerServerModel() {
   }

   /** 服务端此刻手持的物品（按写出的 C09）。 */
   static ItemStack wireHeld(LocalPlayer player) {
      int slot = wireSlot;
      return slot >= 0 && slot < 9 ? player.getInventory().getItem(slot) : player.getMainHandItem();
   }

   /** AutoGapple 缓存时已按产生时刻记过的 C03；真正写出时跳过，不用"写出时的手持"覆盖。 */
   /** 弱引用：AutoGapple 丢弃（回拉 / 换世界 / 死亡）的缓存包不会写出，GC 后自动消失，不会越积越多。
    * C03 没有重写 equals/hashCode，WeakHashMap 即按引用比较。主线程写、netty 线程删，所以加锁。 */
   private static final java.util.Set<Packet<?>> queued = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));

   /** AutoGapple 把 C03 放进缓存时调用（主线程）：服务端处理缓存时这个 C03 刷新的是产生时的手持。 */
   public static void onQueued(Packet<?> packet) {
      if (packet instanceof ServerboundMovePlayerPacket) {
         queuing = true;
         onWire(packet);
         queuing = false;
         queued.add(packet);
      }
   }

   /** onQueued 里的那次 onWire：包还没真正写出（Grim 还没收到），不推 ArmorBreakerGrimReach。 */
   private static boolean queuing;

   /** 真正写出的 C02 ATTACK：{entityId, 预测结算值}。别的模块（Velocity Grim 一次 5 个 C02、BackTrack/AutoGapple 放出的旧包）
    * 打出的攻击同样会抬高目标服务端的 lastDamage，ArmorBreaker 每 tick 取出来对账，否则本端以为的"本周期最高"偏低，
    * 后面挑的武器全被拒。网络线程写、主线程读。 */
   public static final java.util.concurrent.ConcurrentLinkedQueue<float[]> wireHits = new java.util.concurrent.ConcurrentLinkedQueue<>();
   /** 下一个写出的 C02 是 ArmorBreaker 自己决策过的（Tick Hit 已在决策时记账）；主线程设，dispatchPacket 同线程读走。 */
   static boolean nextOwn;
   /** ArmorBreaker 的 preTick（MotionEvent PRE 末尾 +1 后写入）：每个写出的 C02 记下它属于哪一 tick。
    * 同 tick 里 KillAura 的第 2 下等没标记的 C02 下一 tick 才被取出，以前按"取出的 tick"记账 → 周期相位晚 1 tick 且 resync 认不出。 */
   static volatile int wireTick;

   private static final java.lang.reflect.Field INTERACT_ENTITY_ID;
   private static final java.lang.reflect.Field JUMP_TRIGGER_TIME;

   static {
      try {
         INTERACT_ENTITY_ID = ServerboundInteractPacket.class.getDeclaredField("entityId");
         INTERACT_ENTITY_ID.setAccessible(true);
         JUMP_TRIGGER_TIME = net.minecraft.world.entity.player.Player.class.getDeclaredField("jumpTriggerTime");
         JUMP_TRIGGER_TIME.setAccessible(true);
      } catch (NoSuchFieldException e) {
         throw new ExceptionInInitializerError(e);
      }
   }

   private static int interactEntityId(ServerboundInteractPacket packet) {
      try {
         return INTERACT_ENTITY_ID.getInt(packet);
      } catch (IllegalAccessException e) {
         throw new RuntimeException(e);
      }
   }

   private static int jumpTriggerTime(LocalPlayer player) {
      try {
         return JUMP_TRIGGER_TIME.getInt(player);
      } catch (IllegalAccessException e) {
         throw new RuntimeException(e);
      }
   }

   private static void onWireAttack(ServerboundInteractPacket c02) {
      if (ProtocolUtil.isNewerThanOrEqual1_9()) {
         // EdMoonlight-TODO: 1.9+ 需要按攻击冷却、当前属性结算和护甲耐久规则重做，不能沿用 1.8 的 lastDamage 模型。
         return;
      }

      LocalPlayer player = Minecraft.getInstance().player;
      if (player == null || c02.getAction().getType() != ServerboundInteractPacket.ActionType.ATTACK || wireHits.size() > 64) {
         return;
      }

      Entity e = player.level() == null ? null : player.level().getEntity(interactEntityId(c02));
      LivingEntity target = e instanceof LivingEntity l ? l : null;
      if (target == null) {
         return;
      }

      // 写出时刻的服务端视角：attr = 上一个写出的 C03 的手持；锋利 = 现在的手持（C0E 已先于本包写出）
      float attr = serverAttr(player);
      boolean crit = predictCrit(player);
      float amount = predictAmount(attr, crit, wireHeld(player), target);
      // {entityId, 结算值, 1 = 自己决策过的击, 写出时的 tick}
      boolean aim = ArmorBreakerGrimReach.aimNow(target);
      int grim = ArmorBreakerGrimReach.onAttack(target);
      wireHits.add(new float[]{target.getId(), amount, nextOwn ? 1.0F : 0.0F, wireTick});
      nextOwn = false;
      ArmorBreakerTrace.onWireAttack(c02, target.getId(), attr, crit, predictAmount(0.0F, false, wireHeld(player), target), amount,
         grim, aim, ArmorBreakerGrimReach.buffer);
   }

   public static void onWire(Packet<?> packet) {
      if (packet instanceof ServerboundMovePlayerPacket flying && !queuing) {
         // Grim 收到飞行包的时刻 = 真正写出（缓存的 C03 在放出时走到这里）
         ArmorBreakerGrimReach.onFlying(flying);
      }

      if (ArmorBreakerTrace.enabled && !(packet instanceof ServerboundInteractPacket) && !queued.contains(packet)) {
         LocalPlayer p = Minecraft.getInstance().player;
         if (p != null) {
            ArmorBreakerTrace.onWire(packet, wireItemAttr, ArmorBreakerLadder.itemAttr(wireHeld(p)));
         }
      }

      if (packet instanceof ServerboundInteractPacket c02) {
         onWireAttack(c02);
         return;
      }

      if (packet instanceof ServerboundUseItemPacket) {
         // 右键使用（格挡）真正写出：换手后欠的格挡已补
         blockOwed = false;
         return;
      }

      if (packet instanceof ServerboundSetCarriedItemPacket c09) {
         wireSlot = c09.getSlot();
         return;
      }

      if (!(packet instanceof ServerboundMovePlayerPacket c03) || queued.remove(packet)) {
         return;
      }

      LocalPlayer player = Minecraft.getInstance().player;
      if (player == null) {
         return;
      }

      wireItemAttr = ArmorBreakerLadder.itemAttr(wireHeld(player));
      boolean ground = c03.isOnGround();
      // 服务端玩家实体自己的 motionY（processPlayer：onUpdateEntity 重力/撞地 → 起跳判定），首击击退的竖直速度由它算
      double fromY = Double.isNaN(lastY) ? (c03.isMoving() ? c03.getPositionY() : player.getY()) : lastY;
      double srvDy = c03.isMoving() && !Double.isNaN(lastY) ? c03.getPositionY() - lastY : 0.0;
      double sm = srvStep(srvMotionY, fromY, srvGroundTop, serverOnGround, ground, srvDy, srvJumpV);
      srvMotionY = sm;
      synchronized (srvHist) {
         srvHist[srvHistN % srvHist.length] = sm;
         srvHistN++;
      }

      if (c03.isMoving()) {
         double y = c03.getPositionY();
         double dy = Double.isNaN(lastY) ? 0.0 : y - lastY;
         lastY = y;
         lastX = c03.getPositionX();
         lastZ = c03.getPositionZ();
         // Entity.updateFallState：落地清零；空中只累积下降量。|dy| 过大当作传送（S08 回执），不累积
         if (ground) {
            serverFallDistance = 0.0F;
         } else if (dy < 0.0 && dy > -10.0) {
            serverFallDistance = (float)(serverFallDistance - dy);
         }
      } else if (ground) {
         // 无位置的 C03：服务端 handleFalling(0, onGround)，落地同样清零
         serverFallDistance = 0.0F;
      }

      serverOnGround = ground;
   }

   /** ArmorBreaker 换过手持、之后还没有右键使用（格挡）包写出：服务端下一次处理 C03 时会因 itemInUse != 手持清掉格挡。 */
   static volatile boolean blockOwed;

   /** 上一个写出的 C03 时手持的 attr（不含药水）；NaN = 未知。 */
   public static float wireAttr() {
      return wireItemAttr;
   }

   // ---- 服务端玩家实体的 motionY ----
   // 1.8 NetHandlerPlayServer.processPlayer 每个 C03：onUpdateEntity（|m| &lt; 0.005 归零 → 从上次位置按 m 竖直移动、撞地 m=0 →
   // m=(m-0.08)*0.98）→ 上个包着地、本包离地且 dy &gt; 0 → jump()（m=0.42）。knockBack 在它上面算：vy = min(0.4, m/2+0.4)，
   // 算完服务端把 motion 还原，所以 m 不受击退影响。10-25 trace：首击 S12 竖直速度 -1.0~0.4 分散，"上次观测值"平均误差 0.18，
   // 这个模型（回看 1–2 个 C03）0.09；站地 = 0.361，刚起跳被打 = 0.4（比正常跳更高，就是"上升时被打高了"）。
   private static volatile double srvMotionY = -0.0784;
   /** 主线程 PRE 时脚下最近的方块顶（服务端重力撞地判断用）；NaN = 下面 4 格没有。 */
   private static volatile double srvGroundTop = Double.NaN;
   private static volatile double srvJumpV = 0.42;
   /** 最近写出的 C03 之后的服务端 motionY（环形，最新在 srvHistN-1）。 */
   private static final double[] srvHist = new double[8];
   private static int srvHistN;
   /** 击退回看几个 C03（服务端算击退时看到的我们最新的 C03 比击退到达早多少）；NewArmorBreaker 按 ping 每 tick 设。 */
   static volatile int kbBack = 2;

   /** processPlayer 里服务端 motionY 的一步。groundTop = NaN 表示脚下没有方块。 */
   static double srvStep(double m, double fromY, double groundTop, boolean prevGround, boolean ground, double dy, double jumpV) {
      if (Math.abs(m) < 0.005) {
         m = 0.0;
      }

      if (m < 0.0 && !Double.isNaN(groundTop) && fromY + m <= groundTop + 1.0E-7) {
         m = 0.0;
      }

      m = (m - 0.08) * 0.98;
      if (prevGround && !ground && dy > 0.0) {
         m = jumpV;
      }

      return m;
   }

   static double kbVyFrom(double m) {
      return Math.min(0.4, m / 2.0 + 0.4);
   }

   /** 按写出的 C03 推的服务端 fallDistance（trace 用）。 */
   static float wireFallDistance() {
      return serverFallDistance;
   }

   /** 上一个写出的 C03 的 onGround（Burst 补发的 C03 沿用它，不改服务端落地/暴击状态）。 */
   public static boolean lastGround() {
      return serverOnGround;
   }

   /**
    * Burst 刷新 attr 用的 C03：优先发"原地位置包"（与上一个写出的位置完全相同，dy = 0，服务端 processPlayer 照常
    * onUpdateEntity，不产生位移/下落）。跨版本（ViaVersion 1.8↔1.12）时无位置的 flying 包可能被翻译层丢弃或合并，
    * 位置包不会。还没观察到位置时退回 flying 包。
    */
   public static ServerboundMovePlayerPacket refreshPacket() {
      if (Double.isNaN(lastY)) {
         return new ServerboundMovePlayerPacket.StatusOnly(serverOnGround, Minecraft.getInstance().player.horizontalCollision);
      }

      return new ServerboundMovePlayerPacket.Pos(lastX, lastY, lastZ, serverOnGround, Minecraft.getInstance().player.horizontalCollision);
   }

   /**
    * Vanilla Burst：用原地 C04 把服务端暴击状态摆成 want（顺带按当前手持刷新 attr）。
    * 暴击：抬 0.0625 再落回、onGround=false → handleFalling 累积 fallDistance=0.0625（落地伤害 = ceil(fd-3) = 0）；
    * 不暴击：原地 onGround=true → fallDistance 清零。包走 sendPacketNoEvent，仍经 dispatchPacket → onWire 更新本模型。
    * 还没观察到位置时什么都不发，返回 false。
    */
   public static boolean setCritState(boolean want) {
      if (Double.isNaN(lastY)) {
         return false;
      }

      double x = lastX;
      double y = lastY;
      double z = lastZ;
      if (want) {
         PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(x, y + 0.0625, z, false, Minecraft.getInstance().player.horizontalCollision));
         PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(x, y, z, false, Minecraft.getInstance().player.horizontalCollision));
      } else {
         PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(x, y, z, true, Minecraft.getInstance().player.horizontalCollision));
      }

      return true;
   }

   /** predictCrit 的"假如先写出 c03"版：按 onWire 同样的落地/下落规则推一步，不改模型状态。 */
   public static boolean predictCritAfter(LocalPlayer player, ServerboundMovePlayerPacket c03) {
      boolean ground = c03.isOnGround();
      float fd = serverFallDistance;
      if (ground) {
         fd = 0.0F;
      } else if (c03.isMoving() && !Double.isNaN(lastY)) {
         double dy = c03.getPositionY() - lastY;
         if (dy < 0.0 && dy > -10.0) {
            fd = (float)(fd - dy);
         }
      }

      return fd > 0.0F
         && !ground
         && !player.onClimbable()
         && !player.isInWater()
         && !player.hasEffect(MobEffects.BLINDNESS)
         && player.getVehicle() == null;
   }

   /** 服务端此刻（按写出的 C03）是否处于暴击状态：只看落地/下落，梯子/水等由 predictCrit 另判。 */
   static boolean wireCritState() {
      return serverFallDistance > 0.0F && !serverOnGround;
   }

   /** 换世界 / 模块关闭时重置。 */
   public static void reset() {
      // 被 AutoGapple 丢弃（回拉/换世界）的缓存 C03 永远不会写出，这里清掉
      queued.clear();
      wireItemAttr = Float.NaN;
      wireSlot = -1;
      serverOnGround = true;
      serverFallDistance = 0.0F;
      lastY = Double.NaN;
   }

   /**
    * 预测：本 tick 发出的 C02 服务端会不会判暴击（Player 的暴击条件）。
    * 落地/下落取服务端视角（上一个 C03），梯子/水/失明/骑乘取客户端当前状态（与服务端最多差 1 tick）。
    */
   public static boolean predictCrit(LocalPlayer player) {
      return serverFallDistance > 0.0F
         && !serverOnGround
         && !player.onClimbable()
         && !player.isInWater()
         && !player.hasEffect(MobEffects.BLINDNESS)
         && player.getVehicle() == null;
   }

   /**
    * 预测：下一 tick 的 C02 会不会暴击 = 本 tick 将要发出的 C03 的状态。
    * <ul>
    *   <li>moved = true（MotionEvent PRE）：本 tick 移动已算完，客户端 onGround / fallDistance 就是这个 C03 的值；</li>
    *   <li>moved = false（UpdateEvent，KillAura 的攻击在这里）：LocalPlayer.onLivingUpdate 先发 UpdateEvent 再移动，
    *       客户端状态还是上一 tick 的。按 1.8 moveEntityWithHeading 推一步：本 tick 竖直位移 = 当前 motionY
    *       （起跳时 jump() 之后 motionY = 0.42 &gt; 0，结果同样是"不暴击"，不必单独判断）；位移方向有方块 = 落地 → 不暴击；
    *       否则下降量累加进 fallDistance（Entity.updateFallState）。</li>
    * </ul>
    * NoFall 等改写 C03 onGround 时会错 1 tick（只影响前瞻排序，不影响本次结算预测）。
    */
   /** 最近一次落地（客户端 onGround 由 false 变 true）的 player.tickCount；连跳判定用。 */
   private static int landedTick = -1000;
   private static boolean lastOnGround = true;
   /** 当前这段跳跃是不是"落地 &lt;= 1 tick 就又起跳"（连跳 / Speed 自动跳）。 */
   private static boolean bhop;

   /** 每 tick（MotionEvent PRE，已移动）调用一次，跟踪落地/起跳节奏。 */
   static void trackJump(LocalPlayer player) {
      boolean ground = player.onGround();
      if (ground && !lastOnGround) {
         landedTick = player.tickCount;
      } else if (!ground && lastOnGround) {
         bhop = player.tickCount - landedTick <= 2;
      } else if (ground && player.tickCount - landedTick > 2) {
         bhop = false;
      }

      lastOnGround = ground;
      kbPreTick = player.tickCount;
      AABB box = player.getBoundingBox();
      double top = Double.NaN;
      for (net.minecraft.world.phys.shapes.VoxelShape shape : player.level().getBlockCollisions(player, box.expandTowards(0.0, -4.0, 0.0))) {
         double shapeTop = shape.max(net.minecraft.core.Direction.Axis.Y);
         if (shapeTop <= box.minY + 1.0E-7 && (Double.isNaN(top) || shapeTop > top)) {
            top = shapeTop;
         }
      }

      srvGroundTop = top;
      MobEffectInstance boost = player.getEffect(MobEffects.JUMP_BOOST);
      srvJumpV = 0.42F + (boost == null ? 0.0 : (boost.getAmplifier() + 1) * 0.1F);
   }

   // ---- 挨打击退：对手的新周期首击 → S19 status 2 + S12 同一次 flush 到达（服务端先 setEntityState 再发 S12）----
   // 对手 KillAura 满速时，首击只能落在我方免疫周期结束后，所以相邻两次间隔 ≈ 10–12 tick 且很稳；
   // 预报按"上次到达 + 上次间隔"把下一次 S12 的竖直速度提前代入（原来只能等它到了才知道，整段起跳/下落都要错一次）。
   // 不看 hurtTime：S06 掉血也会把它设回 10，对手也在破甲（每 tick 一个追击）时 hurtTime 一直停在 9，永远没有上升沿（10-25 02:4x 实测 kb=0/0）。
   /** 最近一次带竖直击退的挨打（ticksExisted）。 */
   private static int kbTick = -1000;
   /** 上两次之间的间隔；0 = 未知 / 不稳（对手停手、只有零星伤害）。 */
   private static int kbInterval;
   /** 最近一次 S12 施加后的实际竖直速度（Velocity 等改过之后）。 */
   private static double kbVy;
   /** netty 线程：最近一个发给自己的 S19 status 2 的时刻（ns）；0 = 已被 S12 用掉。 */
   private static volatile long kbHurtNanos;
   /** 首击的 S12 已 setVelocity（或马上要），下一个 UpdateEvent 记账。 */
   private static boolean kbPending;
   /** 上个 MotionEvent PRE 的 ticksExisted；收包时（runTick 之前）ticksExisted 还等于它。 */
   private static int kbPreTick = -1000;
   /** Debug：挨打次数 / 其中到达 tick 被提前猜中的次数（主线程）。 */
   static int dbgKb;
   static int dbgKbOnTime;

   /** netty 线程：收到自己的 S19 status 2（被打中且是新周期首击，追击不发 S19）。 */
   public static void onSelfHurtPacket() {
      kbHurtNanos = System.nanoTime();
   }

   private static boolean hurtSignal() {
      long t = kbHurtNanos;
      // S19 与 S12 同一批到，150ms 足够覆盖两者之间的一帧；更早的 S19 后面没跟 S12（竖直被取消）
      return t != 0L && System.nanoTime() - t < 150_000_000L;
   }

   /** 主线程 VelocityEvent（S12 即将 setVelocity）：紧跟 S19 的才算首击击退；追击的疾跑 S12 不算。 */
   public static void onSelfVelocity() {
      if (hurtSignal()) {
         kbHurtNanos = 0L;
         kbPending = true;
      }
   }

   /** UpdateEvent 时调用（本 tick 的包已处理、S12 已生效、还没移动；同 tick 多次调用无副作用）。 */
   static void trackKnockback(LocalPlayer player) {
      if (!kbPending) {
         return;
      }

      kbPending = false;
      int now = player.tickCount;
      dbgKb++;
      if (kbInterval > 0 && kbTick + 10 == now) {
         dbgKbOnTime++;
      }

      int gap = now - kbTick;
      kbInterval = gap >= 10 && gap <= 16 ? gap : 0;
      kbTick = now;
      kbVy = player.getDeltaMovement().y;
   }

   /** 预计下一次击退到达的 ticksExisted（&gt; now，本 tick 的包已处理过）；不可预测返回 -1。 */
   static int nextKnockback(int now) {
      if (kbInterval == 0) {
         return -1;
      }

      // 对手满速时首击落在我方免疫刚结束的那一 tick：间隔 10 最常见（10-25 trace 343 对：固定 10 猜中 271，"上次间隔" 246）
      int next = kbTick + 10;
      if (next <= now) {
         // 晚 1–2 tick 算抖动，仍按下一 tick 会到；再晚当对手停手了
         if (now - next >= 2) {
            return -1;
         }

         next = now + 1;
      }

      return next;
   }

   /** 换世界 / 模块关闭时清掉击退节奏。 */
   static void resetKnockback() {
      kbTick = -1000;
      kbInterval = 0;
      kbPending = false;
      kbHurtNanos = 0L;
   }

   /**
    * 暴击预报：out[k] = 规划第 k tick（k = 0 是本次/下一次 C02）的 C02 会不会暴击。按 1.8 竖直物理从当前状态往后推，
    * 碰撞用世界里真实的方块盒（与 Entity.moveEntity 同样逐个 calculateYOffset 裁剪），所以头顶有方块的坑里跳（撞头后
    * motionY 被 onLanded 清零、下一 tick 就开始下落）也能推对——以前不裁剪向上的位移，按整段 0.42 起跳算，卡坑时暴击段整体错位。
    * 再跳：按住跳跃时按原版 jumpTicks（起跳后 10 tick 冷却，松开清零）判断落地后哪一 tick 起跳；NoJumpDelay 开着当没有冷却；
    * 没按跳跃但 trackJump 判为连跳（Speed 等自己调 jump）时落地即跳。
    *
    * @param moved     true = MotionEvent PRE（本 tick 已移动）；false = UpdateEvent（KillAura 攻击处，还没移动）
    * @param firstCrit out[0]：本次 C02 的暴击（服务端视角，predictCrit）或下一 tick 的（predictNextCrit）
    * @param kb        Knockback Forecast：把预计的下一次挨打击退代入
    * @param stepShift 第 k 步移动发生在 tick now+k-1+stepShift：UpdateEvent / moved=true 为 0；planStage（MotionEvent PRE
    *                  已移动、但按 moved=false 从下一 tick 推起）为 1
    */
   static int forecastCrit(LocalPlayer player, boolean moved, boolean firstCrit, boolean[] out, int len, boolean kb, int stepShift) {
      out[0] = firstCrit;
      if (player.onClimbable() || player.isInWater() || player.hasEffect(MobEffects.BLINDNESS) || player.getVehicle() != null || player.getAbilities().flying) {
         for (int k = 1; k < len; k++) {
            out[k] = false;
         }

         return len;
      }

      AABB box = player.getBoundingBox();
      // 视野内最多上下各 ~3 格：一次取出这段竖直范围内的方块盒，逐 tick 只做裁剪
      java.util.List<net.minecraft.world.phys.shapes.VoxelShape> boxes = new java.util.ArrayList<>();
      player.level().getBlockCollisions(player, box.expandTowards(0.0, 3.0, 0.0).expandTowards(0.0, -4.0, 0.0)).forEach(boxes::add);
      double y0 = player.getY();
      ClipY clip = (y, dy) -> {
         AABB b = box.move(0.0, y - y0, 0.0);
         for (int i = 0; i < boxes.size(); i++) {
            dy = boxes.get(i).collide(net.minecraft.core.Direction.Axis.Y, b, dy);
         }

         return dy;
      };
      boolean held = player.input != null && player.input.keyPresses.jump();
      boolean noDelay = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.NoJumpDelay.class).isEnabled();
      MobEffectInstance boost = player.getEffect(MobEffects.JUMP_BOOST);
      double jumpV = 0.42F + (boost == null ? 0.0 : (boost.getAmplifier() + 1) * 0.1F);
      int now = player.tickCount;
      // 收包时（Velocity Old 在 VelocityEvent 里调 beforeExternalHits）：ticksExisted 还是上一 tick 的，S12 还没 setVelocity
      boolean packetTime = now == kbPreTick && !moved && stepShift == 0;
      if (!moved && stepShift == 0 && !packetTime) {
         // KillAura 的 UpdateEvent 可能先于 ArmorBreaker 的：本 tick 刚到的击退先记上，免得再预测一次
         trackKnockback(player);
      }

      // 第 k 步的移动发生在 tick now+k-1+stepShift，S12 在那一 tick 移动前生效
      int next = kb ? nextKnockback(now) : -1;
      int kbStep = next < 0 ? -1 : next - now + 1 - stepShift;
      if (kb && packetTime && (kbPending || hurtSignal())) {
         // 收 S12 时（Velocity Old 的 beforeExternalHits）：击退马上 setVelocity，第 1 步（下一 tick 的移动）就用上
         kbStep = 1;
      }
      double[] hist;
      synchronized (srvHist) {
         int n = Math.min(srvHistN, srvHist.length);
         hist = new double[n];
         for (int i = 0; i < n; i++) {
            hist[i] = srvHist[(srvHistN - n + i) % srvHist.length];
         }
      }

      SrvCtx ctx = new SrvCtx();
      ctx.hist = hist;
      ctx.pending = moved || stepShift == 1;
      ctx.lastY = Double.isNaN(lastY) ? y0 : lastY;
      ctx.ground = serverOnGround;
      ctx.back = kbBack;
      forecast(y0, player.getDeltaMovement().y, player.onGround() ? 0.0F : (float)player.fallDistance, player.onGround(), jumpTriggerTime(player),
         held, noDelay, bhop, jumpV, moved, clip, out, len, kbStep, kbStep > 0 ? 10 : 0, kbVy, ctx);
      return len;
   }

   /** 不带击退预测的版本（bench 用）。 */
   static void forecast(double y, double vy, float fd, boolean ground, int jumpTicks, boolean held, boolean noDelay, boolean hop,
      double jumpV, boolean moved, ClipY clip, boolean[] out, int len) {
      forecast(y, vy, fd, ground, jumpTicks, held, noDelay, hop, jumpV, moved, clip, out, len, -1, 0, 0.0, null);
   }

   static void forecast(double y, double vy, float fd, boolean ground, int jumpTicks, boolean held, boolean noDelay, boolean hop,
      double jumpV, boolean moved, ClipY clip, boolean[] out, int len, int kbStep, int kbEvery, double kbVy) {
      forecast(y, vy, fd, ground, jumpTicks, held, noDelay, hop, jumpV, moved, clip, out, len, kbStep, kbEvery, kbVy, null);
   }

   /** 预报里推服务端 motionY 用：hist = 已写出 C03 之后的 m（旧→新）；pending = 本 tick 的 C03 还没写出（PRE 调用）。 */
   static final class SrvCtx {
      double[] hist = new double[0];
      boolean pending;
      double lastY;
      boolean ground;
      int back = 2;
   }

   /** 竖直位移裁剪：从脚底高度 y 移动 dy 时实际能移动多少（撞到方块就缩短）。 */
   interface ClipY {
      double clip(double y, double dy);
   }

   /**
    * forecastCrit 的纯物理部分（bench 直接调用）。每个移动步与 LivingEntity.onLivingUpdate 同序：
    * jumpTicks--、|motionY| &lt; 0.005 归零、起跳判定、moveEntity（裁剪；撞到 → motionY = 0，向下撞到 = 落地）、
    * updateFallState（落地清零，下降累加）、motionY = (motionY - 0.08) × 0.98。out[k] = 第 k 步移动后的 !onGround &amp;&amp; fallDistance &gt; 0。
    * 击退：kbStep &gt; 0 时第 kbStep 步（之后每 kbEvery 步）移动前 motionY = kbVy（S12 是直接覆盖速度；同 tick 能起跳的话
    * jump() 再覆盖成起跳速度，与原版同序）。上升不清 fallDistance，所以下落中被打飞仍是暴击，地上被打飞要等到开始下落。
    */
   static void forecast(double y, double vy, float fd, boolean ground, int jumpTicks, boolean held, boolean noDelay, boolean hop,
      double jumpV, boolean moved, ClipY clip, boolean[] out, int len, int kbStep, int kbEvery, double kbVy, SrvCtx srv) {
      int jt = noDelay ? 0 : jumpTicks;
      // 服务端 motionY 序列 M（每个写出的 C03 之后一个值）：给了 srv 就沿预报轨迹往后推，击退竖直速度按"那时服务端看到的 m"算
      double[] M = null;
      int mn = 0;
      double sm = -0.0784;
      double sy = y;
      boolean sg = ground;
      if (srv != null) {
         M = new double[srv.hist.length + len + 2];
         for (double v : srv.hist) {
            M[mn++] = v;
         }

         sm = mn > 0 ? M[mn - 1] : -0.0784;
         sy = srv.lastY;
         sg = srv.ground;
         if (srv.pending) {
            // 本 tick 将写出的 C03 = 客户端当前状态
            sm = srvStepClip(sm, sy, clip, sg, ground, y - sy, jumpV);
            sg = ground;
            sy = y;
            M[mn++] = sm;
         }
      }

      // out[0] = 本次 C02（上一个 C03 的状态）。没 moved（UpdateEvent）：客户端状态 = 上一个 C03，out[1] 要先移动一步；
      // moved（MotionEvent PRE 的补击）：客户端状态已经是本 tick 将发出的 C03 = out[1]，第 1 步不移动
      for (int k = 1; k < len; k++) {
         if (k == 1 && moved) {
            out[k] = !ground && fd > 0.0F;
            continue;
         }

         if (kbStep > 0 && k >= kbStep && (kbEvery <= 0 ? k == kbStep : (k - kbStep) % kbEvery == 0)) {
            vy = M != null && mn > 0 ? kbVyFrom(M[Math.max(0, mn - 1 - srv.back)]) : kbVy;
         }

         if (jt > 0) {
            jt--;
         }

         if (Math.abs(vy) < 0.005) {
            vy = 0.0;
         }

         if (held) {
            if (ground && jt == 0) {
               vy = jumpV;
               jt = noDelay ? 0 : 10;
            }
         } else {
            jt = 0;
            if (ground && hop) {
               vy = jumpV;
            }
         }

         double dy = clip.clip(y, vy);
         boolean hit = dy != vy;
         ground = hit && vy < 0.0;
         y += dy;
         if (ground) {
            fd = 0.0F;
         } else if (dy < 0.0) {
            fd = (float)(fd - dy);
         }

         if (hit) {
            vy = 0.0;
         }

         vy = (vy - 0.08) * 0.98;
         out[k] = !ground && fd > 0.0F;
         if (M != null) {
            sm = srvStepClip(sm, sy, clip, sg, ground, y - sy, jumpV);
            sg = ground;
            sy = y;
            M[mn++] = sm;
         }
      }
   }

   /** srvStep 的预报版：撞地用世界方块裁剪（和客户端同一个 clip）。 */
   private static double srvStepClip(double m, double fromY, ClipY clip, boolean prevGround, boolean ground, double dy, double jumpV) {
      if (Math.abs(m) < 0.005) {
         m = 0.0;
      }

      if (m < 0.0 && clip.clip(fromY, m) != m) {
         m = 0.0;
      }

      m = (m - 0.08) * 0.98;
      if (prevGround && !ground && dy > 0.0) {
         m = jumpV;
      }

      return m;
   }

   public static boolean predictNextCrit(LocalPlayer player, boolean moved) {
      if (player.onClimbable() || player.isInWater() || player.hasEffect(MobEffects.BLINDNESS) || player.getVehicle() != null) {
         return false;
      }

      if (moved) {
         return player.fallDistance > 0.0F && !player.onGround();
      }

      double dy = player.getDeltaMovement().y;
      if (dy < 0.0 && player.level().getBlockCollisions(player, player.getBoundingBox().expandTowards(0.0, dy, 0.0)).iterator().hasNext()) {
         return false;
      }

      float fd = player.onGround() ? 0.0F : (float)player.fallDistance;
      // 上升时 fallDistance 不变（起跳那 tick 地面已清零），下降时累加
      return (dy < 0.0 ? fd - dy : fd) > 0.0;
   }

   /** 服务端此刻的 attackDamage 属性估计值（物品部分来自上一个 C03，再叠加力量/虚弱药水）。 */
   public static float serverAttr(LocalPlayer player) {
      float item = wireItemAttr;
      if (Float.isNaN(item)) {
         item = ArmorBreakerLadder.itemAttr(player.getMainHandItem());
      }

      return withPotions(player, item);
   }

   /**
    * 药水修饰（MobEffects.registerPotionAttributeModifier + PotionAttackDamage）：
    * 虚弱 op0 加 -0.5×(amp+1)；力量 op2 乘 (1 + 1.3×(amp+1))。ModifiableAttributeInstance 先算加法，再算 op2 乘法。
    */
   static float withPotions(LocalPlayer player, float base) {
      MobEffectInstance weakness = player.getEffect(MobEffects.WEAKNESS);
      MobEffectInstance strength = player.getEffect(MobEffects.STRENGTH);
      return withPotions(base, weakness == null ? -1 : weakness.getAmplifier(), strength == null ? -1 : strength.getAmplifier());
   }

   /** @param weaknessAmp / strengthAmp 药水等级 amplifier（0 = I 级），-1 = 无 */
   static float withPotions(float base, int weaknessAmp, int strengthAmp) {
      double v = base;
      if (weaknessAmp >= 0) {
         v += -0.5 * (weaknessAmp + 1);
      }

      if (strengthAmp >= 0) {
         v *= 1.0 + 1.3 * (strengthAmp + 1);
      }

      return (float)Math.max(0.0, Math.min(2048.0, v));
   }

   /** 服务端 C02 结算值预测：attr × 暴击 + 附魔加成（锋利/亡灵杀手/节肢杀手，按目标生物类型）。 */
   public static float predictAmount(float attr, boolean crit, ItemStack weapon, LivingEntity target) {
      if (ProtocolUtil.isNewerThanOrEqual1_9()) {
         // EdMoonlight-TODO: 1.9+ 需按新版属性、冷却缩放和附魔组件重算；保留此 1.8 公式供旧服及离线模型使用。
      }

      float bonus = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), weapon) * 1.25F;
      if (target instanceof Zombie || target instanceof AbstractSkeleton || target instanceof WitherBoss) {
         bonus += InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(17), weapon) * 2.5F;
      } else if (target instanceof Spider || target instanceof Silverfish || target instanceof Endermite) {
         bonus += InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(18), weapon) * 2.5F;
      }

      return (crit && attr > 0.0F ? attr * 1.5F : attr) + bonus;
   }
}
