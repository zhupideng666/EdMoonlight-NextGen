package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 1. 打中时服务端广播的视角根本没朝向目标（不转头的 Aura / 只在发攻击包那 1 tick 转头）。
 * 2. 极短时间内打中两个方向相差很大的目标（Multi/Switch Aura）。1.9+ 横扫会同时打到附近的人，已排除。
 */
public class KillAuraCheck extends Check {
   @Override
   public String getName() {
      return "Kill Aura";
   }

   @Override
   public void onHit(PlayerData attacker, PlayerData victim, HitInfo hit) {
      if (attacker.player == mc.thePlayer || attacker.lastTeleportTick > hit.tick - 10) {
         return;
      }

      PlayerData.Sample a = attacker.at(hit.tick);
      PlayerData.Sample v = victim.at(hit.tick);
      if (a == null || v == null) {
         return;
      }

      double dist = Math.hypot(v.x - a.x, v.z - a.z);
      float need = PlayerUtil.yawTo(a.x, a.z, v.x, v.z);
      if (dist >= 1.5) {
         // 视角每 2 tick 广播一次且可能比攻击晚到，取命中前后几帧里最接近的
         float best = 180.0F;
         for (int i = 0; i < attacker.size(); i++) {
            PlayerData.Sample s = attacker.get(i);
            if (s.tick > hit.tick + 3) {
               continue;
            }

            if (s.tick < hit.tick - 4) {
               break;
            }

            best = Math.min(best, PlayerUtil.angleDiff(s.yaw, need));
         }

         // 近距离时目标碰撞箱本身就占很大角度
         float allowed = (float)(45.0 + Math.toDegrees(Math.atan(0.6 / dist)));
         if (best > allowed) {
            if (attacker.addBuffer(this.key("facing"), 1.0) >= 3.0) {
               attacker.setBuffer(this.key("facing"), 1.0);
               this.flag(attacker, String.format("Hit without facing target (%.0f°, %.1fm)", best, dist));
            }
         } else {
            attacker.decay(this.key("facing"), 0.25);
         }
      }

      Integer lastVictim = attacker.state(this.key("lastVictim"));
      Integer lastTick = attacker.state(this.key("lastTick"));
      Float lastYaw = attacker.state(this.key("lastYaw"));
      if (lastVictim != null && lastVictim != victim.entityId && hit.tick - lastTick <= 2 && !hit.sweep && dist >= 1.0) {
         float spread = PlayerUtil.angleDiff(lastYaw, need);
         if (spread > 90.0F) {
            if (attacker.addBuffer(this.key("multi"), 1.0) >= 2.0) {
               attacker.setBuffer(this.key("multi"), 0.0);
               this.flag(attacker, String.format("Hit 2 targets in %d ticks (%.0f° apart)", hit.tick - lastTick, spread));
            }
         }
      } else {
         attacker.decay(this.key("multi"), 0.1);
      }

      attacker.state(this.key("lastVictim"), victim.entityId);
      attacker.state(this.key("lastTick"), hit.tick);
      attacker.state(this.key("lastYaw"), need);
   }
}
