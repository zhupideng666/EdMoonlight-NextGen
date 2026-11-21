package wtf.moonlight.module.impl.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.player.InventoryUtil;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import wtf.moonlight.Client;

/**
 * ArmorBreaker 逐包追踪（Debug + Trace Log 都开、有战斗目标时才写，默认关）：{@code EdMoonlight/ab-trace/yyyyMMdd-HHmmss.log}，每次开启一个文件、8MB 封顶、只留最近 3 个。
 * 用来离线对账"本端预测被接受的击"与服务端回执：
 * <ul>
 *   <li>出站（dispatchPacket 线级，真实写出顺序）：C03（是否带位置/转头、此刻手持 attr）、C0E、C09、C02（预测结算值、标签）；</li>
 *   <li>入站（NetworkManager 收包最早处，Disabler Post 延后之前）：目标的 S0B（4 = 暴击被接受，5 = 带附魔加成的击被接受）
 *       与 S04（护甲耐久）。</li>
 * </ul>
 * 每行：{@code 毫秒 类型 字段...}。bench/ab_trace_stats.py 读它。
 */
public final class ArmorBreakerTrace {
   static volatile boolean enabled;
   /** 当前/最近目标的实体 id（只记它的 S0B/S04 和打它的 C02）。 */
   static volatile int targetId = -1;
   /** 下一个写出的 C02 的标签（主线程在 C02 发出前设，dispatchPacket 同线程读走）。 */
   static String nextLabel;
   static int tick;

   /** 自己的实体 id（记对方打自己的 S0B）与上次记下的自己护甲 itemDamage（变了才写 SELF 行）。 */
   static volatile int selfId = -1;
   private static final int[] selfArmor = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};

   /** 单个文件上限（约 2 万次攻击的量），到了就停写，不再另开文件。 */
   private static final long MAX_BYTES = 8L * 1024 * 1024;
   /** ab-trace 目录最多保留的文件数（开新文件时删最旧的）。 */
   private static final int KEEP_FILES = 3;

   private static BufferedWriter out;
   private static long lastFlush;
   private static long written;
   /** 本局（模块开着期间）文件已写满或写失败：不再写，直到 close() 重置。 */
   private static boolean stopped;

   private ArmorBreakerTrace() {
   }

   static void label(String label) {
      nextLabel = label;
   }

   private static synchronized void write(String line) {
      if (!enabled || stopped) {
         return;
      }

      try {
         long now = System.currentTimeMillis();
         if (out == null) {
            // 每次开启只开一个文件（不再按"一分钟没写"拆文件）
            File dir = new File(Minecraft.getInstance().gameDirectory, Client.DATA_DIR + "/ab-trace");
            dir.mkdirs();
            prune(dir);
            File f = new File(dir, new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + ".log");
            out = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8));
            written = 0L;
         }

         String s = now + " " + line;
         out.write(s);
         out.newLine();
         written += s.length() + 2;
         if (written >= MAX_BYTES) {
            out.write(now + " END size limit");
            out.newLine();
            close();
            stopped = true;
            return;
         }

         if (now - lastFlush > 1000L) {
            out.flush();
            lastFlush = now;
         }
      } catch (IOException e) {
         close();
         stopped = true;
      }
   }

   /** 删到只剩 KEEP_FILES - 1 个（加上即将新建的那个 = KEEP_FILES）。文件名是时间戳，按名字排序即按时间。 */
   private static void prune(File dir) {
      File[] logs = dir.listFiles((d, name) -> name.endsWith(".log"));
      if (logs == null || logs.length < KEEP_FILES) {
         return;
      }

      java.util.Arrays.sort(logs, java.util.Comparator.comparing(File::getName));
      for (int k = 0; k <= logs.length - KEEP_FILES; k++) {
         logs[k].delete();
      }
   }

   /** 关文件；也重置"已写满"，下次开启另起一个文件。 */
   static synchronized void close() {
      stopped = false;
      if (out != null) {
         try {
            out.close();
         } catch (IOException ignored) {
         }

         out = null;
      }
   }

   /** 主线程：每 tick 一行（tick 号 + ping + 到目标碰撞箱的距离（眼睛到最近点）+ 客户端/上报的疾跑），对齐用。 */
   static void tick(int preTick, int ping, LivingEntity target) {
      tick = preTick;
      if (!enabled && out != null) {
         close();
      }

      if (enabled && targetId >= 0) {
         Minecraft m = Minecraft.getInstance();
         if (target != null && m.player != null) {
            AABB b = target.getBoundingBox();
            double ex = m.player.getX();
            double ey = m.player.getY() + m.player.getEyeHeight();
            double ez = m.player.getZ();
            double dx = ex - Math.max(b.minX, Math.min(ex, b.maxX));
            double dy = ey - Math.max(b.minY, Math.min(ey, b.maxY));
            double dz = ez - Math.max(b.minZ, Math.min(ez, b.maxZ));
            // 末尾 6 列（10-25 加）：自己 posY / motionY / onGround / 客户端 fallDistance / 模型的服务端 fallDistance / 服务端 onGround
            // 最后一列（11-21 加）：目标在格挡（1.8 剑格挡 / 盾）
            write(String.format("T %d %d %.3f %d %d %d %.4f %.4f %d %.4f %.4f %d %d", preTick, ping, Math.sqrt(dx * dx + dy * dy + dz * dz),
               m.player.isSprinting() ? 1 : 0, m.player.wasSprinting ? 1 : 0, target.hurtTime,
               m.player.getY(), m.player.getDeltaMovement().y, m.player.onGround() ? 1 : 0, m.player.fallDistance,
               ArmorBreakerServerModel.wireFallDistance(), ArmorBreakerServerModel.lastGround() ? 1 : 0,
               NewArmorBreaker.targetBlocking(target) ? 1 : 0));
         } else {
            write("T " + preTick + " " + ping);
         }
         Minecraft mc = Minecraft.getInstance();
         backTrack(mc, target);
         if (mc.player != null) {
            selfId = mc.player.getId();
            // 自己的护甲耐久：和对方的 S04 同一单位（itemDamage），离线对比双方破甲速度。槽位 1–4 = 靴/腿/胸/头，与 S04 一致
            for (int k = 0; k < 4; k++) {
               ItemStack a = InventoryUtil.armor(mc.player)[k];
               int d = a == null || a.isEmpty() ? -1 : a.getDamageValue();
               if (d != selfArmor[k]) {
                  selfArmor[k] = d;
                  write("SELF " + (k + 1) + " " + d);
               }
            }
         }
      }
   }

   /**
    * BackTrack / PingSpoof 扣包状态（10-27 加，查"对手乱动时变慢"是不是 BackTrack 造成）：
    * {@code B on 扣包中 队列里出站数 入站数 最老一个已扣ms 真实距离 客户端距离}。BackTrack 关着不写。
    */
   private static void backTrack(Minecraft mc, LivingEntity target) {
      BackTrack bt = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(BackTrack.class);
      if (bt == null || !bt.isEnabled() || mc.player == null) {
         return;
      }

      int out = 0;
      int in = 0;
      long oldest = 0L;
      long now = System.currentTimeMillis();
      for (wtf.moonlight.util.packet.TimedPacket p : wtf.moonlight.component.PingSpoofComponent.packets) {
         if (p.getPacket().getClass().getName().contains(".client.")) {
            out++;
         } else {
            in++;
         }

         oldest = Math.max(oldest, now - p.getMillis());
      }

      double real = bt.target == null ? -1.0 : bt.realPosition.distanceTo(mc.player.position());
      double client = bt.target == null ? -1.0 : bt.target.distanceTo(mc.player);
      write(String.format("B %d %d %d %d %d %.2f %.2f", bt.isOn() ? 1 : 0, wtf.moonlight.component.PingSpoofComponent.enabled ? 1 : 0, out, in, oldest,
         real, client));
   }

   /** 出站，dispatchPacket 内调用（ArmorBreakerServerModel.onWire 之前：attr 字段是这个包写出前的服务端 attr）。 */
   static void onWire(Packet<?> packet, float attrBefore, float heldAttr) {
      if (!enabled || targetId < 0) {
         return;
      }

      if (packet instanceof ServerboundMovePlayerPacket c03) {
         write(String.format("C03 %d %d %d %.2f %.2f", tick, c03.hasPos ? 1 : 0, c03.hasRot ? 1 : 0, attrBefore, heldAttr));
      } else if (packet instanceof ServerboundContainerClickPacket c0e) {
         write(String.format("C0E %d %d %d %.2f", tick, c0e.slotNum(), c0e.buttonNum(), heldAttr));
      } else if (packet instanceof ServerboundUseItemPacket) {
         write("C08 " + tick);
      } else if (packet instanceof ServerboundPlayerActionPacket c07) {
         write("C07 " + tick + " " + c07.getAction());
      } else if (packet instanceof ServerboundSetCarriedItemPacket c09) {
         write("C09 " + tick + " " + c09.getSlot());
      } else if (packet instanceof ServerboundPlayerCommandPacket c0b) {
         write("C0B " + tick + " " + c0b.getAction());
      }
   }

   /**
    * 规划器这次决策看到的暴击预报（10-26 加，离线算各步预报准确率、回放"实服预报"）：
    * {@code F tick 种类 预报 无击退预报 下次击退步}。种类 h = KillAura 击（UpdateEvent），m = 补击（PRE 已移动），
    * s = planStage 预备（第 0 位 = 下一 tick）。预报每位 C/. = 那一 tick 的 C02 暴击/不暴击；无击退预报 = 同一状态关掉
    * Knockback Forecast 的结果；下次击退步 = 预计挨打的 tick 号 - 本 tick（-1 = 不预测）。
    */
   static void forecast(int preTick, char kind, boolean[] plan, boolean[] noKb, int len, int kbIn) {
      if (!enabled || targetId < 0) {
         return;
      }

      StringBuilder a = new StringBuilder(len);
      StringBuilder b = new StringBuilder(len);
      for (int k = 0; k < len; k++) {
         a.append(plan[k] ? 'C' : '.');
         b.append(noKb[k] ? 'C' : '.');
      }

      write("F " + preTick + " " + kind + " " + a + " " + b + " " + kbIn);
   }

   /** 出站 C02 ATTACK（ServerModel 已算好预测值）。 */
   static void onWireAttack(net.minecraft.network.protocol.game.ServerboundAttackPacket c02, int entityId, float attr, boolean crit, float bonus, float amount, int grimCancel, boolean aim,
      double grimBuffer) {
      String label = nextLabel;
      nextLabel = null;
      if (!enabled || entityId != targetId) {
         return;
      }

      // 末尾（10-27 加）：G<预计被 Grim Reach 取消 0/1><当前转头打得中 0/1> <之后的 cancelBuffer 估计>
      write(String.format("C02 %d %d %.2f %d %.2f %.2f %s G%d%d %.2f", tick, entityId, attr, crit ? 1 : 0, bonus, amount, label == null ? "ext" : label,
         grimCancel, aim ? 1 : 0, grimBuffer));
   }

   /** 入站（netty 线程，任何延后/取消之前）。 */
   public static void onRawReceive(Packet<?> packet) {
      ArmorBreakerDebugStats.onRaw(packet);
      int id = targetId;
      if (!enabled || id < 0) {
         return;
      }

      if (packet instanceof ClientboundAnimatePacket anim && anim.getId() == id && (anim.getAction() == 4 || anim.getAction() == 5)) {
         write("S0B " + id + " " + anim.getAction());
      } else if (packet instanceof ClientboundSetEntityMotionPacket v && v.id() == id) {
         // 目标被击退（服务端 velocityChanged 广播给追踪者）：单位 1/8000 方块/tick
         write(String.format("S12T %.3f %.3f %.3f", v.movement().x, v.movement().y, v.movement().z));
      } else if (packet instanceof ClientboundSetEntityMotionPacket v && v.id() == selfId) {
         // 自己被击退（Velocity 修改之前的原始值）
         write(String.format("S12SELF %.3f %.3f %.3f", v.movement().x, v.movement().y, v.movement().z));
      } else if (packet instanceof ClientboundEntityEventPacket st && st.getEventId() == 2
         && Minecraft.getInstance().level != null && st.getEntity(Minecraft.getInstance().level) != null
         && st.getEntity(Minecraft.getInstance().level).getId() == selfId) {
         // 自己吃了一次新周期首击
         write("S19SELF");
      } else if (packet instanceof ClientboundAnimatePacket anim && anim.getId() == selfId && (anim.getAction() == 4 || anim.getAction() == 5)) {
         // 对方打自己被接受的暴击 / 附魔加成击
         write("S0BSELF " + anim.getAction());
      } else if (packet instanceof ClientboundSetEquipmentPacket s04 && s04.getEntity() == id) {
         for (com.mojang.datafixers.util.Pair<net.minecraft.world.entity.EquipmentSlot, ItemStack> entry : s04.getSlots()) {
            int slot = switch (entry.getFirst()) {
               case FEET -> 1;
               case LEGS -> 2;
               case CHEST -> 3;
               case HEAD -> 4;
               default -> 0;
            };
            if (slot != 0) {
               ItemStack stack = entry.getSecond();
               write("S04 " + id + " " + slot + " " + (stack == null || stack.isEmpty() ? -1 : stack.getDamageValue()));
            }
         }
      }
   }
}
