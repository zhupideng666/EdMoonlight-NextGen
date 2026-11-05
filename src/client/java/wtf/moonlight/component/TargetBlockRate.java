package wtf.moonlight.component;

import com.cubk.EventTarget;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.InventoryUtil;

/**
 * 对方防砍率：我打中对方的攻击里，对方正在格挡的占比（TargetHUD Duel / Armor 显示）。
 *
 * <p>判定以<b>受击包到达的时刻</b>为准，而不是我发攻击的时刻：攻击要半个 ping 才到服务端，服务端判定时对方的格挡状态
 * 再过半个 ping 才传回来，所以受击包到达时我们看到的状态才和服务端判定时一致。格挡状态直接取自网络线程上的
 * S1C 实体元数据并记录到达时间，不用 EntityOtherPlayerMP.isBlocking()
 * ——那个要等下一个客户端 tick 才同步，又晚一 tick。</p>
 *
 * <p>服务端受击包（S19）是当场写出的，元数据（S1C）要到 tick 末尾才统一发，同一 tick 里刚举剑的格挡会比受击包
 * 晚到一点，所以受击后再等 {@link #FLUSH_MS} 才判定：受击时或其后这一小段内处于格挡都算格挡。</p>
 *
 * <p>只统计我打的：受击前 {@link #ATTACK_WINDOW_MS} 内必须有我发给该实体的 C02 ATTACK（每次受击消耗掉窗口内的攻击，
 * 无敌帧里多点的攻击不会再匹配到后面的受击，比如着火掉血）。每个目标保留最近 {@link #HISTORY} 次。</p>
 */
public final class TargetBlockRate implements InstanceAccess {
   public static final int HISTORY = 20;
   private static final long FLUSH_MS = 70L;
   private static final long ATTACK_WINDOW_MS = 800L;
   private static final int USING_ITEM = 1;
   private static final ConcurrentLinkedQueue<long[]> pendingAttacks = new ConcurrentLinkedQueue<>();
   private static final ConcurrentLinkedQueue<long[]> pendingHurts = new ConcurrentLinkedQueue<>();
   /** 网络线程写入：每个实体"使用物品"标志的变化时间线 {时间, 0/1}，只留最近几条 */
   private static final Map<Integer, ArrayDeque<long[]>> useFlag = new ConcurrentHashMap<>();
   private static final Map<Integer, ArrayDeque<Long>> attacks = new HashMap<>();
   private static final ArrayDeque<long[]> waiting = new ArrayDeque<>();
   private static final Map<Integer, Stats> stats = new HashMap<>();
   private static Field interactEntityId;

   /** NetworkManager.dispatchPacket → BlockRateComponent.onWire 转调：只看真正写进网络的攻击包。 */
   public static void onWire(Packet<?> packet) {
      if (packet instanceof ServerboundInteractPacket interact && isAttack(interact)) {
         int entityId = entityId(interact);
         if (entityId >= 0) {
            pendingAttacks.add(new long[]{entityId, System.currentTimeMillis()});
         }
      }
   }

   private static boolean isAttack(ServerboundInteractPacket packet) {
      boolean[] attack = {false};
      packet.dispatch(new ServerboundInteractPacket.Handler() {
         @Override
         public void onInteraction(InteractionHand hand, Vec3 location) {
         }

         @Override
         public void onInteraction(InteractionHand hand) {
         }

         @Override
         public void onAttack() {
            attack[0] = true;
         }
      });
      return attack[0];
   }

   private static int entityId(ServerboundInteractPacket packet) {
      try {
         if (interactEntityId == null) {
            interactEntityId = ServerboundInteractPacket.class.getDeclaredField("entityId");
            interactEntityId.setAccessible(true);
         }

         return interactEntityId.getInt(packet);
      } catch (ReflectiveOperationException | RuntimeException e) {
         wtf.moonlight.Client.LOGGER.error("Failed to read interaction target id", e);
         return -1;
      }
   }

   /** 最近的打中里对方格挡的比例；还没有样本返回 -1。 */
   public static float rate(Player target) {
      Stats s = stats.get(target.getId());
      return s == null || s.count == 0 ? -1.0F : (float)s.blocked / s.count;
   }

   public static int samples(Player target) {
      Stats s = stats.get(target.getId());
      return s == null ? 0 : s.count;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING) {
         return;
      }

      // 网络线程：只记 id 和到达时间，判定在主线程
      long now = System.currentTimeMillis();
      if (event.getPacket() instanceof ClientboundEntityEventPacket status && status.getEventId() == 2) {
         Entity self = mc.player;
         Entity entity = status.getEntity(mc.level);
         if (entity == null) {
            return;
         }

         if (self == null || entity != self) {
            pendingHurts.add(new long[]{entity.getId(), now});
         }
      } else if (event.getPacket() instanceof ClientboundSetEntityDataPacket meta && meta.packedItems() != null) {
         for (net.minecraft.network.syncher.SynchedEntityData.DataValue<?> obj : meta.packedItems()) {
            if (obj.id() == 1 && obj.value() instanceof Byte flags) {
               long on = (flags & USING_ITEM) != 0 ? 1L : 0L;
               ArrayDeque<long[]> line = useFlag.computeIfAbsent(meta.id(), id -> new ArrayDeque<>());
               synchronized (line) {
                  long[] last = line.peekLast();
                  if (last == null || last[1] != on) {
                     line.addLast(new long[]{now, on});
                     while (line.size() > 8) {
                        line.pollFirst();
                     }
                  }
               }
            }
         }
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.level == null) {
         return;
      }

      long now = System.currentTimeMillis();
      long[] a;
      while ((a = pendingAttacks.poll()) != null) {
         attacks.computeIfAbsent((int)a[0], id -> new ArrayDeque<>()).addLast(a[1]);
      }

      long[] h;
      while ((h = pendingHurts.poll()) != null) {
         waiting.addLast(h);
      }

      // 受击后等一个 flush 窗口，同一 tick 里晚到的元数据也收齐了再判定
      while (!waiting.isEmpty() && now - waiting.peekFirst()[1] >= FLUSH_MS) {
         long[] hurt = waiting.pollFirst();
         this.resolve((int)hurt[0], hurt[1]);
      }

      attacks.values().forEach(q -> {
         while (!q.isEmpty() && now - q.peekFirst() > ATTACK_WINDOW_MS) {
            q.pollFirst();
         }
      });
      attacks.values().removeIf(ArrayDeque::isEmpty);
      stats.keySet().removeIf(id -> mc.level.getEntity(id) == null);
      useFlag.keySet().removeIf(id -> mc.level.getEntity(id) == null);
   }

   private void resolve(int id, long hurtAt) {
      ArrayDeque<Long> q = attacks.get(id);
      if (q == null) {
         return;
      }

      boolean mine = false;
      while (!q.isEmpty() && q.peekFirst() <= hurtAt) {
         // 消耗受击之前的所有攻击：只要窗口内有一次就算我打中的
         mine |= hurtAt - q.pollFirst() <= ATTACK_WINDOW_MS;
      }

      Entity e = mc.level.getEntity(id);
      if (!mine || !(e instanceof Player player) || player == mc.player) {
         return;
      }

      ItemStack held = player.getMainHandItem();
      boolean sword = InventoryUtil.isSword(held) && ProtocolUtil.isOlderThanOrEqual1_8();
      boolean shield = ProtocolUtil.isNewerThanOrEqual1_9()
         && (held.is(net.minecraft.world.item.Items.SHIELD) || player.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD));
      boolean blocking = (sword || shield) && usingAround(id, hurtAt, player);
      stats.computeIfAbsent(id, k -> new Stats()).push(blocking);
   }

   /** 受击时刻处于"使用物品"，或之后 FLUSH_MS 内变成使用（同一 tick 里举剑、元数据晚到）。 */
   private static boolean usingAround(int id, long t, Player player) {
      ArrayDeque<long[]> line = useFlag.get(id);
      if (line == null) {
         // 生成后还没收到过变化：用实体当前的标志
         return player.isUsingItem();
      }

      synchronized (line) {
         Boolean before = null;
         for (long[] change : line) {
            if (change[0] <= t) {
               before = change[1] == 1L;
            } else if (change[0] <= t + FLUSH_MS && change[1] == 1L) {
               return true;
            }
         }

         // 时间线里最早的变化都在受击之后：受击时处于它之前的状态
         if (before == null) {
            long[] first = line.peekFirst();
            return first != null && first[1] == 0L;
         }

         return before;
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      stats.clear();
      attacks.clear();
      waiting.clear();
      useFlag.clear();
      pendingAttacks.clear();
      pendingHurts.clear();
   }

   private static final class Stats {
      final boolean[] ring = new boolean[HISTORY];
      int head;
      int count;
      int blocked;

      void push(boolean wasBlocking) {
         if (this.count == HISTORY) {
            if (this.ring[this.head]) {
               this.blocked--;
            }
         } else {
            this.count++;
         }

         this.ring[this.head] = wasBlocking;
         if (wasBlocking) {
            this.blocked++;
         }

         this.head = (this.head + 1) % HISTORY;
      }
   }
}
