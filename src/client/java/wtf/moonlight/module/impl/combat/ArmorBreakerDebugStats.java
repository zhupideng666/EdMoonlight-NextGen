package wtf.moonlight.module.impl.combat;

import java.util.ArrayDeque;
import java.util.Iterator;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;

/**
 * ArmorBreaker Debug：每 2 秒对账一次"服务端真正接受了几击、按两种 1.8 公式应该扣多少、实际扣了多少"。
 * <ul>
 *   <li>被接受：服务端只在 attackEntityFrom 成功时广播 S0B 4（暴击）/ 5（附魔加成），按发送顺序认领到 170ms 内的 C02；
 *       不暴击且无附魔的击看不见（unverified）。</li>
 *   <li>不格挡：每件 floor(d/4)，至少 1；格挡（EntityPlayer.damageEntity）：先 (1+d)/2，再 /4，至少 1。
 *       d = 首击的结算值，或追击比本周期最高值多出的部分。</li>
 *   <li>首击判定：距上一个首击 &gt;= 480ms，或结算值不高于本周期最高值（被接受说明服务端已开新周期）。</li>
 * </ul>
 * C02 在 dispatch 线程、S0B 在 netty 线程、汇总在主线程，全部 synchronized。
 */
final class ArmorBreakerDebugStats {
   private static final class Hit {
      final long ms;
      final float amount;
      final float noCrit;
      final boolean crit;
      final boolean bonus;
      boolean s4;
      boolean s5;

      Hit(long ms, float amount, float noCrit, boolean crit, boolean bonus) {
         this.ms = ms;
         this.amount = amount;
         this.noCrit = noCrit;
         this.crit = crit;
         this.bonus = bonus;
      }
   }

   static volatile boolean enabled;
   static volatile int targetId = -1;

   private static final ArrayDeque<Hit> pending = new ArrayDeque<>();
   private static float lastDamage = -1.0F;
   private static long freshMs = Long.MIN_VALUE;
   private static int sent;
   private static int accepted;
   private static int unverified;
   private static int rejected;
   private static int lossNormal;
   private static int lossBlocked;
   private static int blockTicks;
   private static int ticks;

   private ArmorBreakerDebugStats() {
   }

   /** 每个写出的 C02（含 Velocity 5 连）。noCrit = 不暴击时的结算值（attr + 附魔）。 */
   static synchronized void onAttack(int entityId, float amount, float noCrit, boolean crit, boolean hasBonus) {
      if (!enabled || entityId != targetId) {
         return;
      }

      sent++;
      if (pending.size() < 256) {
         pending.add(new Hit(System.currentTimeMillis(), amount, noCrit, crit, hasBonus));
      }
   }

   /** 入站（netty 线程，任何模块延后之前）。 */
   static synchronized void onRaw(Packet<?> packet) {
      if (!enabled || !(packet instanceof ClientboundAnimatePacket anim) || anim.getId() != targetId) {
         return;
      }

      int action = anim.getAction();
      if (action != ClientboundAnimatePacket.CRITICAL_HIT && action != ClientboundAnimatePacket.MAGIC_CRITICAL_HIT) {
         return;
      }

      long now = System.currentTimeMillis();
      for (Hit h : pending) {
         if (h.ms < now - 170L || h.ms > now - 10L) {
            continue;
         }

         if (action == ClientboundAnimatePacket.CRITICAL_HIT && h.crit && !h.s4) {
            h.s4 = true;
            return;
         }

         if (action == ClientboundAnimatePacket.MAGIC_CRITICAL_HIT && h.bonus && !h.s5) {
            h.s5 = true;
            return;
         }
      }
   }

   /** 主线程每 tick：采样目标格挡状态，把超过 250ms 的击定案。 */
   static synchronized void tick(boolean targetBlocking) {
      ticks++;
      if (targetBlocking) {
         blockTicks++;
      }

      long now = System.currentTimeMillis();
      Iterator<Hit> it = pending.iterator();
      while (it.hasNext()) {
         Hit h = it.next();
         if (now - h.ms < 250L) {
            break;
         }

         it.remove();
         if (!h.crit && !h.bonus) {
            unverified++;
            continue;
         }

         if (!h.s4 && !h.s5) {
            rejected++;
            continue;
         }

         accepted++;
         // 只回了 S0B 5：服务端按不暴击结算
         float v = h.s4 || !h.crit ? h.amount : h.noCrit;
         float d;
         if (lastDamage < 0.0F || h.ms - freshMs >= 480L || v <= lastDamage) {
            freshMs = h.ms;
            d = v;
            lastDamage = v;
         } else {
            d = v - lastDamage;
            lastDamage = v;
         }

         lossNormal += Math.max(1, (int)(d / 4.0F));
         lossBlocked += Math.max(1, (int)((1.0F + d) * 0.5F / 4.0F));
      }
   }

   /** 本窗口的汇总文字，并清零计数（本周期 lastDamage 保留）。 */
   static synchronized String drain(float realPerPiece) {
      String s = String.format(
         "AB check 2s: real %.1f/piece | sent %d, accepted %d, rejected %d, unverified %d | expect %d (no block) / %d (block) | target blocking %d%%",
         realPerPiece, sent, accepted, rejected, unverified, lossNormal, lossBlocked, ticks == 0 ? 0 : 100 * blockTicks / ticks);
      sent = 0;
      accepted = 0;
      rejected = 0;
      unverified = 0;
      lossNormal = 0;
      lossBlocked = 0;
      blockTicks = 0;
      ticks = 0;
      return s;
   }

   static synchronized void reset() {
      pending.clear();
      lastDamage = -1.0F;
      freshMs = Long.MIN_VALUE;
      drain(0.0F);
   }
}
