package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 攻击者眼睛到受害者碰撞箱的距离。攻击者看到的是受害者"过去"的位置（攻击者延迟 + 广播间隔），
 * 所以在一段时间窗里取最近距离，只有窗内所有组合都超过 3.0+宽容 才算。
 */
public class ReachCheck extends Check {
   @Override
   public String getName() {
      return "Reach";
   }

   @Override
   public void onHit(PlayerData attacker, PlayerData victim, HitInfo hit) {
      if (attacker.player == mc.thePlayer || hit.sweep || attacker.lastTeleportTick > hit.tick - 20 || victim.lastTeleportTick > hit.tick - 20) {
         return;
      }

      int back = attacker.pingTicks() + 4;
      double best = Double.MAX_VALUE;

      for (int i = 0; i < attacker.size(); i++) {
         PlayerData.Sample a = attacker.get(i);
         if (a.tick > hit.tick + 2) {
            continue;
         }

         if (a.tick < hit.tick - 3) {
            break;
         }

         // 1.14+ 潜行眼高 1.27，取两种眼高里更近的
         double eye = a.y + (a.sneaking ? (PlayerUtil.v114() ? 1.27 : 1.54) : 1.62);
         for (int j = 0; j < victim.size(); j++) {
            PlayerData.Sample v = victim.get(j);
            if (v.tick > hit.tick + 1) {
               continue;
            }

            if (v.tick < hit.tick - back) {
               break;
            }

            // 1.8 碰撞箱 0.6x1.8，客户端判定再扩 0.1
            best = Math.min(best, PlayerUtil.distToBox(a.x, eye, a.z, v.box(0.8, 2.0)));
         }
      }

      if (best == Double.MAX_VALUE) {
         return;
      }

      double limit = 3.3;
      if (best > limit) {
         double b = attacker.addBuffer(this.key("reach"), best > 4.0 ? 1.5 : 1.0);
         if (b >= 3.0) {
            attacker.setBuffer(this.key("reach"), 1.5);
            this.flag(attacker, String.format("Reach %.2f (ping %dms)", best, attacker.ping()));
         }
      } else {
         attacker.decay(this.key("reach"), 0.35);
      }
   }
}
