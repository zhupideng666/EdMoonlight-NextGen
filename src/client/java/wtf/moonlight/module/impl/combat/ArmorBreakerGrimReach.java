package wtf.moonlight.module.impl.combat;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.ProtocolUtil;


/**
 * 复刻 Grim Reach（grim-src checks/impl/combat/Reach.java）对每个 C02 的处理，按真正写出的包推，判断这一刀会不会被 Grim 取消。
 * <ul>
 *  <li>cancelBuffer == 0：只查距离（眼睛到目标碰撞箱 &gt; 3 才取消），转头不看；</li>
 *  <li>攻击排队，下一个飞行包到达时按转头（新 / 旧 yaw，1.9+ 再加旧 pitch）做射线（post 检查）：一个都打不中 = Missed hitbox，
 *  cancelBuffer = 1；打中 -0.25；</li>
 *  <li>cancelBuffer != 0：每一刀到达时按当时的转头（上一个飞行包的）做射线，打不中直接取消，并把 buffer 重新置 1。</li>
 * </ul>
 * 所以一旦有一刀转头没对上，之后要连续 4 刀都对上才恢复；期间没对上的刀全部被吞（没有 S0B、没有掉耐久）。
 * 目标移动快 / 乱动时，KillAura 上一 tick 算的转头（C02 在本 tick C03 之前发，服务端用的是上一个 C03 的转头）跟不上 → 连串被吞。
 *
 * <p>目标碰撞箱：Grim 用的是补偿后的"可能位置"并集，这里取客户端插值后的碰撞箱与服务端最新位置（serverPosX/32）的碰撞箱，
 * 任一打中即算打中（与 Grim 的并集相比仍偏严）。只在主线程（dispatchPacket）调用。</p>
 */
final class ArmorBreakerGrimReach {
   private static boolean hasPos;
   private static double x;
   private static double y;
   private static double z;
   private static boolean hasRot;
   private static float yaw;
   private static float pitch;
   private static float lastYaw;
   private static float lastPitch;
  /** Grim Reach.cancelBuffer 的估计值。 */
   static double buffer;
  /** 等下一个飞行包做 post 检查的攻击（Grim 按实体 id 排队，同 tick 多刀只查一次）：目标 + 攻击时的位置。 */
   private static LivingEntity pending;
   private static double px;
   private static double py;
   private static double pz;

  /** Debug：每 2s 清零。attacks = 打当前目标的 C02 数，cancel = 预计被取消，miss = post 检查没打中（把 buffer 置 1）。 */
   static int dbgAttacks;
   static int dbgCancel;
   static int dbgMiss;

   private ArmorBreakerGrimReach() {
   }

   static void reset() {
      hasPos = false;
      hasRot = false;
      buffer = 0.0;
      pending = null;
   }

   private static boolean modern() {
      return ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_9);
   }

  /** 写出的飞行包：Grim 先更新转头（lastXRot = xRot），再跑排队攻击的 post 检查，位置随后更新。 */
   static void onFlying(ServerboundMovePlayerPacket f) {
      boolean look = f.hasRot;
      if (look) {
         if (hasRot) {
            lastYaw = yaw;
            lastPitch = pitch;
         } else {
            lastYaw = f.yRot;
            lastPitch = f.xRot;
         }

         yaw = f.yRot;
         pitch = f.xRot;
         hasRot = true;
      }

      if (pending != null) {
         boolean hit = !hasRot || hits(pending, px, py, pz, yaw, pitch) || hits(pending, px, py, pz, lastYaw, pitch)
            || modern() && hits(pending, px, py, pz, lastYaw, lastPitch);
         if (hit) {
            buffer = Math.max(0.0, buffer - 0.25);
         } else {
            buffer = 1.0;
            dbgMiss++;
         }

         pending = null;
      }

      if (f.hasPos) {
         x = f.x;
         y = f.y;
         z = f.z;
         hasPos = true;
      }
   }

  /**
  * 写出的 C02 ATTACK（在 ServerModel 记账之前）。
  * @return 0 = 会结算；1 = 预计被 Grim 取消（buffer &gt; 0 且当前转头打不中，或距离 &gt; 3）
  */
   static int onAttack(LivingEntity target) {
      if (!hasPos) {
         return 0;
      }

      dbgAttacks++;
      boolean cancel;
      if (buffer != 0.0) {
         boolean hit = !hasRot || hits(target, x, y, z, yaw, pitch);
         cancel = !hit;
         buffer = hit ? Math.max(0.0, buffer - 0.25) : 1.0;
      } else {
         cancel = minReach(target, x, y, z) > 3.0;
      }

      if (pending == null || pending != target) {
         pending = target;
         px = x;
         py = y;
         pz = z;
      }

      if (cancel) {
         dbgCancel++;
      }

      return cancel ? 1 : 0;
   }

  /** 当前转头（上一个写出的飞行包）打不打得中：trace 用。 */
   static boolean aimNow(LivingEntity target) {
      return !hasPos || !hasRot || hits(target, x, y, z, yaw, pitch);
   }

   private static double[] eyes() {
      return modern() ? new double[]{1.62, 1.54} : new double[]{1.62, 1.62 - 0.08};
   }

   private static AABB[] boxes(LivingEntity target) {
      double e = modern() ? 0.03 : 0.1;
      AABB client = target.getBoundingBox().inflate(e, e, e);
      Vec3 serverPos = target.getInterpolation() != null ? target.getInterpolation().position() : target.position();
      double sx = serverPos.x;
      double sy = serverPos.y;
      double sz = serverPos.z;
      double hw = target.getBbWidth() / 2.0 + e;
      AABB server = new AABB(sx - hw, sy - e, sz - hw, sx + hw, sy + target.getBbHeight() + e, sz + hw);
      return new AABB[]{client, server};
   }

   private static boolean hits(LivingEntity target, double fx, double fy, double fz, float yw, float pt) {
      Vec3 look = look(yw, pt);
      AABB[] bs = boxes(target);
      for (double eye : eyes()) {
         Vec3 eyePos = new Vec3(fx, fy + eye, fz);
         Vec3 end = eyePos.add(look.x * 6.0, look.y * 6.0, look.z * 6.0);
         for (AABB b : bs) {
            if (b.contains(eyePos)) {
               return true;
            }

            java.util.Optional<Vec3> hit = b.clip(eyePos, end);
            if (hit.isPresent() && eyePos.distanceTo(hit.get()) <= 3.0) {
               return true;
            }
         }
      }

      return false;
   }

   private static double minReach(LivingEntity target, double fx, double fy, double fz) {
      double min = Double.MAX_VALUE;
      for (double eye : eyes()) {
         double ex = fx;
         double ey = fy + eye;
         double ez = fz;
         for (AABB b : boxes(target)) {
            double dx = ex - Math.max(b.minX, Math.min(ex, b.maxX));
            double dy = ey - Math.max(b.minY, Math.min(ey, b.maxY));
            double dz = ez - Math.max(b.minZ, Math.min(ez, b.maxZ));
            min = Math.min(min, Math.sqrt(dx * dx + dy * dy + dz * dz));
         }
      }

      return min;
   }

  /** 与 Entity.getLook 同一公式。 */
   private static Vec3 look(float yw, float pt) {
      float f = Mth.cos(-yw * 0.017453292F - (float)Math.PI);
      float f1 = Mth.sin(-yw * 0.017453292F - (float)Math.PI);
      float f2 = -Mth.cos(-pt * 0.017453292F);
      float f3 = Mth.sin(-pt * 0.017453292F);
      return new Vec3(f1 * f2, f3, f * f2);
   }
}
