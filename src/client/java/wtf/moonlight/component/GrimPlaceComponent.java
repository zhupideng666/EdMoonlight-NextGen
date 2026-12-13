package wtf.moonlight.component;

import com.cubk.EventTarget;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.TeleportEvent;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * 按真实写进网络的包顺序，在客户端复刻 Grim 2.3.65 的放置检查（RotationPlace / FarPlace / PositionPlace / AirLiquidPlace），
 * 供 Scaffold 在发 C08 之前判断这次放置会不会被标记。
 *
 * <p>为什么需要：Grim 的放置检查到 VL &gt;= cancelVL(5) 才开始取消放置，测试服搭几格就退，VL 到不了 5，
 * 实战一直搭 VL 累积上去之后每一次标记都会把方块吞掉（resync）。RotationPlace 还有自锁：一次 post-flying
 * 没看到被点方块 → flagBuffer=1 → 之后每次放置还要过 pre-flying（C08 之前那个 C03 的转头），不过就取消，
 * 而且 ignorePost 让 buffer 无法衰减。
 *
 * <p>复刻按 Grim 源码（CheckManagerListener.handleFlying / handleQueuedPlaces、RotationPlace、FarPlace、PositionPlace）：
 * 位置 = 最近一个带位置的飞行包（lastClaimedPosition），转头 = 最近两个带转头的飞行包（xRot/lastXRot）。
 * 1.8 规则：post-flying 用 (lastYaw, pitch) 与 (yaw, pitch)，pre-flying 用 C08 到达时的 (lastYaw, pitch) 与 (yaw, pitch)。
 * 命中判定比 Grim 严一点（方块缩 0.01、射线短 0.01、不做 0.03 眼睛扩展），宁可多等一 tick 也不让 Grim 标记。
 *
 * <p>另外记录诊断（只写 latest.log，前缀 [GrimPlace]）：预测会被标记的放置、被服务器回滚成空气的方块（吞方块）、
 * 搭路中收到的回弹（S08）。
 */
public final class GrimPlaceComponent implements InstanceAccess {
  /** Grim 1.8：站立 1.62F、潜行 1.62F-0.08F（两个都算，任一命中即可）。 */
   private static final double[] EYE_HEIGHTS = new double[]{(double)(1.62F - 0.08F), (double)1.62F};
   private static final double REACH = 4.5 - 0.01;
   private static final double MARGIN = 0.01;

   private static boolean hasClaim;
   private static double claimX;
   private static double claimY;
   private static double claimZ;
   private static boolean hasRot;
   private static float yaw;
   private static float pitch;
   private static float lastYaw;
   private static float lastPitch;
  /** 最近一个飞行包的 onGround（Grim packetPlayerOnGround）。 */
   private static boolean lastGround;
  /** RotationPlace.flagBuffer 的估计值（post-flying 没命中 = 1，命中 -0.1）。 */
   private static double rotBuffer;
  /** 本连接预测到的 PositionPlace / FarPlace 标记次数（Grim 这两个检查的 VL 不衰减）。 */
   private static int positionVL;
   private static int farVL;
  /** RotationPlace.ignorePost：pre-flying 标记过的下一次 post 不再检查。 */
   private static boolean ignorePost;
  /** 已发出、等下一个飞行包做 post-flying 检查的放置（被点方块坐标）。 */
   private static final List<BlockPos> pendingPost = new ArrayList<>();

  /** 最近收到 S08（netty 线程收到）但客户端还没处理（TeleportEvent）的时间；0 = 没有待处理的回弹。 */
   private static volatile long setbackReceivedAt;

  /** 最近的放置，用来认出被服务器回滚（吞掉）的方块。 */
   private static final ArrayDeque<Placed> recent = new ArrayDeque<>();

   private static final class Placed {
      final BlockPos target;
      final long time;
      final String verdict;

      Placed(BlockPos target, long time, String verdict) {
         this.target = target;
         this.time = time;
         this.verdict = verdict;
      }
   }

  // ---------------------------------------------------------------------------------------------
  // 包钩子
  // ---------------------------------------------------------------------------------------------

  /** NetworkManager.dispatchPacket：每个真正写进网络的客户端包（含 sendPacketNoEvent、Blink 释放的缓存包）。 */
   public static synchronized void onWire(Packet<?> packet) {
      trackWire(packet);
      if (packet instanceof ServerboundMovePlayerPacket flying) {
         onFlying(flying);
      } else if (packet instanceof ServerboundUseItemOnPacket place) {
         ItemStack stack = mc.player == null ? ItemStack.EMPTY : mc.player.getItemInHand(place.getHand());
         if (stack.getItem() instanceof BlockItem) {
            placedSlot = serverSlot;
            placedItem = stack.getItem();
            placedAt = System.currentTimeMillis();
         }

         onPlace(place);
      } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket) {
  // 1.8 C08 face=255 ("use item")
         useItemWireCount++;
      } else if (packet instanceof ServerboundSetCarriedItemPacket held) {
         serverSlot = held.getSlot();
      }
   }

  // ---------------------------------------------------------------------------------------------
  // 诊断：最近写出的包序列。搭路中收到回弹 / 预测干净却被吞方块时整段打到 latest.log（[GrimWire]），
  // 用来找出是哪个包让 Grim 标记（回弹多半是移动检查，吞方块是放置检查或回弹窗口）。
  // ---------------------------------------------------------------------------------------------

   private static final int WIRE_LOG_SIZE = 48;
   private static final ArrayDeque<String> wireLog = new ArrayDeque<>();
   private static long lastWireDump;

   private static void trackWire(Packet<?> packet) {
      String s;
      if (packet instanceof ServerboundMovePlayerPacket f) {
         boolean pos = f.hasPosition();
         boolean look = f.hasRotation();
         s = (pos && look ? "C06" : pos ? "C04" : look ? "C05" : "C03")
            + (pos ? String.format(" %.3f,%.3f,%.3f", f.getX(0), f.getY(0), f.getZ(0)) : "")
            + (look ? String.format(" r=%.2f/%.2f", f.getYRot(0), f.getXRot(0)) : "")
            + (f.isOnGround() ? " g" : "");
      } else if (packet instanceof ServerboundUseItemOnPacket p) {
         ItemStack stack = mc.player == null ? ItemStack.EMPTY : mc.player.getItemInHand(p.getHand());
         s = "C08 " + p.getHitResult().getBlockPos() + " d=" + p.getHitResult().getDirection().get3DDataValue() + " " + stack.getItem().getDescriptionId();
      } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket u) {
         ItemStack stack = mc.player == null ? ItemStack.EMPTY : mc.player.getItemInHand(u.getHand());
         s = "USE " + u.getHand() + " (client hand: " + stack.getItem().getDescriptionId() + ")";
      } else if (packet instanceof ServerboundSetCarriedItemPacket h) {
         s = "C09 " + h.getSlot();
      } else if (packet instanceof ServerboundPlayerCommandPacket a) {
         s = "C0B " + a.getAction();
      } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket u) {
         s = "C02 ATTACK #" + u.entityId();
      } else if (packet instanceof ServerboundInteractPacket u) {
         s = "C02 INTERACT #" + u.entityId();
      } else if (packet instanceof ServerboundContainerClickPacket c) {
         s = "C0E w=" + c.containerId() + " slot=" + c.slotNum() + " b=" + c.buttonNum() + " m=" + c.containerInput();
      } else if (packet instanceof ServerboundPlayerActionPacket d) {
         s = "C07 " + d.getAction();
      } else if (packet instanceof ServerboundSwingPacket) {
         s = "C0A";
      } else {
         s = packet.getClass().getSimpleName();
      }

      synchronized (wireLog) {
         wireLog.addLast(System.currentTimeMillis() % 100000L + " " + s);
         while (wireLog.size() > WIRE_LOG_SIZE) {
            wireLog.removeFirst();
         }
      }
   }


   private static void dumpWire(String reason) {
      long now = System.currentTimeMillis();
      if (now - lastWireDump < 3000L) {
         return; // 连锁吞方块/回弹只打第一段
      }

      lastWireDump = now;
      logWire(reason);
   }

  /** The last outbound packets as they reached the wire (after every module), to latest.log as [GrimWire]. */
   public static void logWire(String reason) {
      long now = System.currentTimeMillis();
      StringBuilder sb = new StringBuilder();
      synchronized (wireLog) {
         for (String s : wireLog) {
            sb.append("\n    ").append(s);
         }
      }

      wtf.moonlight.Client.LOGGER.info("[GrimWire] {} at {}, last {} outbound packets:{}", reason, now % 100000L, WIRE_LOG_SIZE, sb);
   }

  // ---------------------------------------------------------------------------------------------
  // 幽灵物品：Grim 取消放置后发的 S2F 用的是"上一个手持物品"
  // Grim（netty 线程）取消 C08 后立刻发 SetSlot(36 + lastSlotSelected, bukkit.getItemInHand())。lastSlotSelected
  // 已经按刚收到的 C09 改成方块槽，但服务器主线程还没处理那个 C09，getItemInHand() 仍是切换前的物品（Spoof 下
  // 就是手上那把剑）。结果客户端方块那一栏被写成了剑——服务器里那一栏其实还是方块。之后 InvManager 看到"两把剑"
  // 去丢/挪那一栏，服务器那边动的是方块或别的东西（乱丢物品），Scaffold 拿着"剑"那一栏放方块也全被吞。
  // 处理：刚在某个快捷栏槽用方块放过（1.5 秒内），服务器却说这一栏是一个非方块物品 → 不应用这个包，
  // 让服务器重发整个背包（requestWindowResync），以服务器真实内容为准。
  // ---------------------------------------------------------------------------------------------

  /** 服务端认为的手持快捷栏槽（最近一个写出的 C09）。 */
   private static volatile int serverSlot = -1;
  /** 真正写出的"使用物品" C08（face=255）计数：被 Blink / AutoGapple 等扣住或取消的不算。 */
   private static volatile int useItemWireCount;
   private static volatile int placedSlot = -1;

  /** 最近一个真正写进网络的 C09 的槽位；还没发过时 -1。 */
   public static int serverSlot() {
      return serverSlot;
   }

   public static int useItemWireCount() {
      return useItemWireCount;
   }
   private static volatile long placedAt;
   private static volatile Item placedItem;
   private static volatile long resyncRequestedAt;

  /** 正在等服务器重发背包：期间 InvManager 等不要按（可能是幽灵的）客户端背包做操作。 */
   public static boolean inventoryResyncPending() {
      return resyncRequestedAt != 0L && System.currentTimeMillis() - resyncRequestedAt < 600L;
   }

  /**
  * NetworkManager.messageReceived 开头（netty 线程，任何模块延迟/取消之前）。
  * 返回 true = 这个包是 Grim 取消放置后的幽灵 SetSlot，不要处理。
  */
   public static boolean onRawReceive(Packet<?> packet) {
      if (packet instanceof ClientboundContainerSetSlotPacket setSlot) {
         return ghostSetSlot(setSlot);
      }

      if (packet instanceof ClientboundContainerSetContentPacket items && items.containerId() == 0) {
         resyncRequestedAt = 0L;
      }

      onRawReceiveOther(packet);
      return false;
   }

  /**
  * 只做诊断的收包钩子（netty 线程，ConnectionMixin 调用）：记录吞方块（BlockUpdate 改回空气）、搭路中的 S08、
  * 刚放方块那一栏的 S2F。不丢包、不请求重发背包，不改变任何包流程。
  */
   public static void observeReceive(Packet<?> packet) {
      if (packet instanceof ClientboundContainerSetSlotPacket setSlot) {
         int hotbar = setSlot.getSlot() - 36;
         if (setSlot.getContainerId() == 0 && hotbar >= 0 && hotbar <= 8 && hotbar == placedSlot) {
            heldSetSlotAt = System.currentTimeMillis();
         }
         return;
      }

      onRawReceiveOther(packet);
   }

  /** 最近一次收到"刚放方块那一栏"的 S2F 的时间：Grim 取消放置会立刻发它，原版服务端放置失败（物品没变）不发。 */
   private static volatile long heldSetSlotAt;

   private static boolean ghostSetSlot(ClientboundContainerSetSlotPacket setSlot) {
      int hotbar = setSlot.getSlot() - 36;
      if (setSlot.getContainerId() == 0 && hotbar >= 0 && hotbar <= 8 && hotbar == placedSlot) {
         heldSetSlotAt = System.currentTimeMillis();
      }

      ItemStack stack = setSlot.getItem();
      if (setSlot.getContainerId() != 0
         || hotbar < 0
         || hotbar > 8
         || hotbar != placedSlot
         || System.currentTimeMillis() - placedAt > 1500L
         || stack.isEmpty()
         || stack.getItem() instanceof BlockItem && stack.getItem() == placedItem) {
         return false;
      }

  // 这一栏刚用方块放过，服务器却说它是别的东西：Grim 取消放置时的幽灵 SetSlot
      wtf.moonlight.Client.LOGGER
         .info(
            "[GrimPlace] ghost SetSlot dropped: hotbar {} -> {} (just placed {} from it {}ms ago), requesting inventory resync",
            hotbar,
            stack,
            placedItem == null ? "?" : BuiltInRegistries.ITEM.getKey(placedItem),
            System.currentTimeMillis() - placedAt
         );
      long now = System.currentTimeMillis();
      if (now - resyncRequestedAt > 400L) {
         resyncRequestedAt = now;
         mc.execute(() -> {
            if (mc.player != null && mc.player.containerMenu == mc.player.inventoryMenu) {
               wtf.moonlight.util.player.InventoryUtil.requestWindowResync(mc.player.inventoryMenu);
            }
         });
      }

      return true;
   }

   private static void onRawReceiveOther(Packet<?> packet) {
      if (packet instanceof net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket held) {
         serverSlot = held.slot(); // 服务端自己改了手持（进服 / 换子服）
      }

      if (packet instanceof ClientboundPlayerPositionPacket) {
         setbackReceivedAt = System.currentTimeMillis();
         synchronized (recent) {
            long now = System.currentTimeMillis();
            for (Placed p : recent) {
               if (now - p.time < 1000L) {
                  wtf.moonlight.Client.LOGGER.info("[GrimPlace] setback (S08) while bridging, last place {}ms ago", now - p.time);
                  dumpWire("setback (S08)");
                  break;
               }
            }
         }
      } else if (packet instanceof ClientboundBlockUpdatePacket change) {
         checkReverted(change.getPos(), change.getBlockState());
      } else if (packet instanceof ClientboundSectionBlocksUpdatePacket multi) {
         multi.runUpdates(GrimPlaceComponent::checkReverted);
      } else if (packet instanceof ClientboundLoginPacket) {
         synchronized (GrimPlaceComponent.class) {
            hasClaim = false;
            hasRot = false;
            rotBuffer = 0.0;
            ignorePost = false;
            pendingPost.clear();
            positionVL = 0;
            farVL = 0;
         }

         setbackReceivedAt = 0L;
      }
   }

  /** 客户端处理 S08（随后马上回 C06），回弹窗口结束。 */
   @EventTarget
   public void onTeleport(TeleportEvent event) {
      setbackReceivedAt = 0L;
   }
  /**
  * Grim handleFlying：有转头时 lastXRot = xRot，然后处理排队的放置（post-flying，1.8 用新 pitch 配新/旧 yaw），
  * 之后才更新位置与 xRot/yRot。
  */
   private static void onFlying(ServerboundMovePlayerPacket flying) {
      boolean hasLook = flying.hasRotation();
      boolean hasPos = flying.hasPosition();
      float newYaw = hasLook ? flying.getYRot(0) : yaw;
      float newPitch = hasLook ? flying.getXRot(0) : pitch;
      boolean dup = isDuplicate(flying, hasPos, hasLook);
      boolean modern = modern();
  // Grim：重复包只在转头变了时才更新 lastXRot；普通带转头的包总是更新
      if (hasLook && hasRot && !(dup && newYaw == yaw && newPitch == pitch)) {
         lastYaw = yaw;
         lastPitch = pitch;
      }

      if (!pendingPost.isEmpty()) {
         for (BlockPos target : pendingPost) {
            if (ignorePost) {
               ignorePost = false;
            } else if (hasClaim && hasRot && !(hitsAny(target, lastYaw, newPitch, newYaw, newPitch) || modern && rayHits(target, lastYaw, lastPitch))) {
               rotBuffer = 1.0;
               wtf.moonlight.Client.LOGGER.info("[GrimPlace] post-flying miss on {} (look={} dup={} rot={}/{}) -> RotationPlace buffer=1", target, hasLook, dup, newYaw, newPitch);
            } else {
               rotBuffer = Math.max(0.0, rotBuffer - 0.1);
            }
         }

         pendingPost.clear();
      }

      if (hasPos && !dup) {
         claimX = flying.getX(0);
         claimY = flying.getY(0);
         claimZ = flying.getZ(0);
         hasClaim = true;
      }

      lastGround = flying.isOnGround();
      if (hasLook) {
         if (!hasRot) {
            lastYaw = newYaw;
            lastPitch = newPitch;
         }

         yaw = newYaw;
         pitch = newPitch;
         hasRot = true;
      }
   }

  /** 1.9+ 客户端没有 idle 包，Grim 的 RotationPlace 多给一个 (lastXRot, lastYRot)。 */
   private static boolean modern() {
      return ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_9);
   }

  /** 现在的目标版本下 Grim 会不会把"位置不变的 C06"当成 1.17 重复包（不算一 tick：不模拟、不算 Timer/Post/AimDuplicateLook）。 */
   public static boolean duplicatePacketsExempt() {
      return ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_17);
   }

  /**
  * Grim isMojangStupid：1.17+、C06、onGround 不变、离最近一个真实位置 &lt; 移动阈值（1.18.2 以下 0.03，以上 0.0002）。
  */
   private static boolean isDuplicate(ServerboundMovePlayerPacket flying, boolean hasPos, boolean hasLook) {
      if (!hasPos || !hasLook || !hasClaim || flying.isOnGround() != lastGround || !duplicatePacketsExempt()) {
         return false;
      }

      double threshold = ProtocolUtil.targetVersion().olderThan(ProtocolUtil.Version.v1_18_2) ? 0.03 : 0.0002;
      double dx = flying.getX(0) - claimX;
      double dy = flying.getY(0) - claimY;
      double dz = flying.getZ(0) - claimZ;
      return dx * dx + dy * dy + dz * dz < threshold * threshold;
   }

   private static void onPlace(ServerboundUseItemOnPacket place) {
      BlockPos target = place.getHitResult().getBlockPos();
      Direction face = place.getHitResult().getDirection();
      StringBuilder flags = new StringBuilder();
      boolean preMiss = rotBuffer > 0.0 && hasClaim && hasRot && !hitsAny(target, lastYaw, pitch, yaw, pitch) && !(modern() && rayHits(target, lastYaw, lastPitch));
      if (preMiss) {
         flags.append(" RotationPlace(pre-flying)");
      }

      if (hasClaim) {
         if (!withinReach(target)) {
            flags.append(" FarPlace");
            farVL++;
         }

         if (mc.level != null && !faceVisible(face, worldBox(target))) {
            flags.append(" PositionPlace");
            positionVL++;
         }
      }

      if (mc.level != null) {
         BlockState state = mc.level.getBlockState(target);
         if (state.isAir() || !state.getFluidState().isEmpty()) {
            flags.append(" AirLiquidPlace");
         }
      }

      if (setbackReceivedAt != 0L) {
         flags.append(" setback-pending");
      }

      if (flags.length() > 0) {
         wtf.moonlight.Client.LOGGER
            .info("[GrimPlace] predicted flag on {} {}:{} buffer={} rot={}/{}", target, face, flags, String.format("%.1f", rotBuffer), yaw, pitch);
      }

      if (preMiss) {
         ignorePost = true; // Grim：pre 标记后跳过下一次 post，且这次放置被取消、不进队列
      } else {
         pendingPost.add(target);
      }

      ItemStack stack = mc.player == null ? ItemStack.EMPTY : mc.player.getItemInHand(place.getHand());
      if (!(stack.getItem() instanceof BlockItem)) {
         return; // 拿剑/开箱右键方块：服务端照常回发两格 S23，不是吞方块
      }

      synchronized (recent) {
         recent.addLast(new Placed(target.relative(face), System.currentTimeMillis(), flags.length() == 0 ? "clean" : flags.toString().trim()));
         while (recent.size() > 64) {
            recent.removeFirst();
         }
      }
   }

  /** 刚放的方块 2 秒内被服务器改回空气 = 放置被取消（吞方块）。 */
   private static void checkReverted(BlockPos pos, BlockState state) {
      if (state != null && state.isAir()) {
         long now = System.currentTimeMillis();
         synchronized (recent) {
            Iterator<Placed> it = recent.iterator();
            while (it.hasNext()) {
               Placed p = it.next();
               if (now - p.time > 2000L) {
                  it.remove();
               } else if (p.target.equals(pos)) {
                  it.remove();
                  wtf.moonlight.Client.LOGGER
                     .info(
                        "[GrimPlace] block EATEN at {} ({}ms after place, predicted: {}) buffer={} by={}",
                        pos,
                        now - p.time,
                        p.verdict,
                        String.format("%.1f", rotBuffer),
                        now - heldSetSlotAt < 300L ? "grim-cancel(SetSlot " + (now - heldSetSlotAt) + "ms before)" : "server(no SetSlot)"
                     );
                  if ("clean".equals(p.verdict)) {
                     dumpWire("unpredicted EATEN " + pos);
                  }
                  break;
               }
            }
         }
      }
   }
  // ---------------------------------------------------------------------------------------------
  // Grim 的几何判定（RotationPlace.didRayTraceHit / FarPlace / PositionPlace），统一按"更严"取舍
  // ---------------------------------------------------------------------------------------------

   private static boolean hitsAny(BlockPos target, float yaw1, float pitch1, float yaw2, float pitch2) {
      return rayHits(target, yaw1, pitch1) || rayHits(target, yaw2, pitch2);
   }

  /** RotationPlace：被点方块按整格算（Grim 用 new SimpleCollisionBox(pos)），任一眼高的射线（4.5 格）穿过即命中。 */
   private static boolean rayHits(BlockPos target, float rotYaw, float rotPitch) {
      AABB box = new AABB(target).deflate(MARGIN);
      Vec3 look = getLook(rotYaw, rotPitch);
      for (double eye : EYE_HEIGHTS) {
         Vec3 start = new Vec3(claimX, claimY + eye, claimZ);
         if (box.contains(start)) {
            return true;
         }

         Vec3 end = start.add(look.x * REACH, look.y * REACH, look.z * REACH);
         if (box.clip(start, end).isPresent()) {
            return true;
         }
      }

      return false;
   }

  /** Grim ReachUtils.getLook（1.12.2 及以下），与原版 Entity.getVectorForRotation 相同。 */
   private static Vec3 getLook(float rotYaw, float rotPitch) {
      float f = Mth.cos(-rotYaw * 0.017453292F - (float)Math.PI);
      float f1 = Mth.sin(-rotYaw * 0.017453292F - (float)Math.PI);
      float f2 = -Mth.cos(-rotPitch * 0.017453292F);
      float f3 = Mth.sin(-rotPitch * 0.017453292F);
      return new Vec3(f1 * f2, f3, f * f2);
   }

  /** FarPlace：眼睛到被点方块整格的最近距离 &lt;= 4.5（Grim 另给 0.042 宽限，这里不给）。 */
   private static boolean withinReach(BlockPos target) {
      for (double eye : EYE_HEIGHTS) {
         double ex = claimX;
         double ey = claimY + eye;
         double ez = claimZ;
         double dx = ex - Mth.clamp(ex, target.getX(), target.getX() + 1);
         double dy = ey - Mth.clamp(ey, target.getY(), target.getY() + 1);
         double dz = ez - Mth.clamp(ez, target.getZ(), target.getZ() + 1);
         if (dx * dx + dy * dy + dz * dz <= 4.5 * 4.5) {
            return true;
         }
      }

      return false;
   }

  /**
  * PositionPlace：眼睛（脚 + 1.54~1.62，竖直方向是一段）必须在被点那一面的外侧。
  * box = 被点方块碰撞箱与整格的交集（Grim getCombinedBox）。Grim 1.8 带位置时不做 0.03 扩展。
  */
   private static boolean faceVisible(Direction face, AABB box) {
      double minEye = claimY + EYE_HEIGHTS[0];
      double maxEye = claimY + EYE_HEIGHTS[1];
      return switch (face) {
         case NORTH -> !(claimZ > box.minZ);
         case SOUTH -> !(claimZ < box.maxZ);
         case EAST -> !(claimX < box.maxX);
         case WEST -> !(claimX > box.minX);
         case UP -> !(maxEye < box.maxY);
         case DOWN -> !(minEye > box.minY);
      };
   }

   private static AABB worldBox(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      AABB cube = new AABB(pos);
      var shape = state.getCollisionShape(mc.level, pos);
      return shape.isEmpty() ? cube : intersect(shape.bounds().move(pos), cube);
   }

   private static AABB intersect(AABB a, AABB b) {
      return new AABB(
         Math.max(a.minX, b.minX), Math.max(a.minY, b.minY), Math.max(a.minZ, b.minZ), Math.min(a.maxX, b.maxX), Math.min(a.maxY, b.maxY), Math.min(a.maxZ, b.maxZ)
      );
   }

  // ---------------------------------------------------------------------------------------------
  // 给 Scaffold 用的查询（主线程）
  // ---------------------------------------------------------------------------------------------

  /** 服务端认为的玩家脚下位置（最近一个带位置的飞行包）；还没有时用当前位置。 */
   public static synchronized Vec3 claimedFeet() {
      return hasClaim ? new Vec3(claimX, claimY, claimZ) : mc.player.position();
   }

  /**
  * 现在立刻发 C08 点 target 的 face：FarPlace / PositionPlace 不会标记，且从服务端眼睛看向 aim 的射线能点到 target
  * （放完紧跟的 C03 就是这个转头 → post-flying 命中）。box = 被点方块的真实碰撞箱。
  */
   public static synchronized boolean legalPlace(BlockPos target, Direction face, AABB box, Vec3 aim) {
      if (!hasClaim) {
         return true;
      } else if (!withinReach(target) || !faceVisible(face, intersect(box, new AABB(target)))) {
         return false;
      } else {
         double ex = aim.x - claimX;
         double ey = aim.y - (claimY + EYE_HEIGHTS[1]);
         double ez = aim.z - claimZ;
         float aimYaw = (float)(Math.toDegrees(Math.atan2(ez, ex)) - 90.0);
         float aimPitch = (float)(-Math.toDegrees(Math.atan2(ey, Math.sqrt(ex * ex + ez * ez))));
         return rayHits(target, aimYaw, aimPitch);
      }
   }

  /**
  * 和 {@link #legalPlace} 一样，但把 PositionPlace 单独分出来：
  * -1 = FarPlace 或射线打不中（不要放）；0 = 干净；1 = 只会被 PositionPlace 标记。
  * 悬空往脚下接方块时眼睛在被点方块上方、点的却是底面，PositionPlace 无论如何躲不掉。
  */
   public static synchronized int placeVerdict(BlockPos target, Direction face, AABB box, Vec3 aim) {
      if (!hasClaim) {
         return 0;
      }

      if (!withinReach(target)) {
         return -1;
      }

      double ex = aim.x - claimX;
      double ey = aim.y - (claimY + EYE_HEIGHTS[1]);
      double ez = aim.z - claimZ;
      float aimYaw = (float)(Math.toDegrees(Math.atan2(ez, ex)) - 90.0);
      float aimPitch = (float)(-Math.toDegrees(Math.atan2(ey, Math.sqrt(ex * ex + ez * ez))));
      if (!rayHits(target, aimYaw, aimPitch)) {
         return -1;
      }

      return faceVisible(face, intersect(box, new AABB(target))) ? 0 : 1;
   }

  /** 同 {@link #placeVerdict}，但假设服务端位置是 (x, y, z)（预测下一 tick 发出的位置）。 */
   public static synchronized int placeVerdictAt(double x, double y, double z, BlockPos target, Direction face, AABB box, Vec3 aim) {
      boolean oldHas = hasClaim;
      double ox = claimX;
      double oy = claimY;
      double oz = claimZ;
      hasClaim = true;
      claimX = x;
      claimY = y;
      claimZ = z;
      try {
         return placeVerdict(target, face, box, aim);
      } finally {
         hasClaim = oldHas;
         claimX = ox;
         claimY = oy;
         claimZ = oz;
      }
   }

  /**
  * Grim PositionPlace 的 VL 估计（本连接预测到的标记次数）。这个检查从不 reward()，VL 不会衰减，
  * 到 cancelVL（默认 5）后每次标记的放置都会被取消 = 吞方块。进新服（S01）清零。
  */
   public static synchronized int positionVL() {
      return positionVL;
   }

  /** FarPlace：从服务端位置的眼睛到 target 整格的距离在 Grim 方块交互距离内。 */
   public static synchronized boolean inPlaceReach(BlockPos target) {
      return !hasClaim || withinReach(target);
   }

  /**
  * 交互类 C08（开箱子等）也走 Grim 的放置检查（FarPlace / PositionPlace / RotationPlace）。
  * 现在发 C08 点 target 的 face 会不会被标记：距离、面朝向，以及最近发出的转头能射中 target
  * （之后的 C03 保持同一转头 → post-flying 命中；buffer&gt;0 时 pre-flying 也用它）。
  */
   public static synchronized boolean legalInteract(BlockPos target, Direction face) {
      if (!hasClaim || mc.level == null) {
         return true;
      }

      return withinReach(target) && faceVisible(face, worldBox(target)) && (!hasRot || hitsAny(target, lastYaw, pitch, yaw, pitch));
   }

  /** RotationPlace pre-flying：Grim 现在（C08 到达时）会不会因为 C08 之前的转头没看着 target 而取消这次放置。 */
   public static synchronized boolean preFlyingOk(BlockPos target) {
      return rotBuffer <= 0.0 || !hasClaim || !hasRot || hitsAny(target, lastYaw, pitch, yaw, pitch);
   }

  /**
  * RotationPlace post-flying（1.8）：现在发 C08，紧跟着的飞行包转头是 (nextYaw, nextPitch) 时能不能射中 target。
  * Grim 用 (上一个 yaw, 新 pitch) 与 (新 yaw, 新 pitch)，眼睛在 C08 时的服务端位置。
  */
   public static synchronized boolean postFlyingHits(BlockPos target, float nextYaw, float nextPitch) {
      return !hasClaim || hitsAny(target, hasRot ? yaw : nextYaw, nextPitch, nextYaw, nextPitch);
   }

  /** 最近一个发出去的飞行包的 onGround。 */
   public static synchronized boolean lastSentOnGround() {
      return lastGround;
   }

  /** 最近一个发给服务端的转头（yaw, pitch），还没有时 null。 */
   public static synchronized float[] lastSentRotation() {
      return hasRot ? new float[]{yaw, pitch} : null;
   }

   public static synchronized double rotationBuffer() {
      return rotBuffer;
   }

  /** 收到了 S08 但客户端还没处理：这段时间发出的放置 Grim 一律取消（setback 未完成）。超过 1.5 秒视为丢失。 */
   public static boolean setbackPending() {
      long t = setbackReceivedAt;
      return t != 0L && System.currentTimeMillis() - t < 1500L;
   }
}
