package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import java.util.ArrayList;
import java.util.Iterator;
import net.minecraft.world.phys.AABB;
import wtf.moonlight.module.impl.misc.HackerDetector;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;

/**
 * 服务端不会把玩家间近战的 S12 广播给旁观者（只发给受害者本人），所以按命中自己推算：
 * 站在地上被打一定会被打起来 ~0.36（1.8 和 1.9+ 地面受击都有竖直击退，跳击也是 0.42），
 * 受害者延迟之后服务端位置应当上升。完全没离地 = 竖直击退被取消。
 * 水平：受害者原地不动、没还手、身后没墙时应被推开；还手（攻击减速）和迎面跑都能合法抵消，所以条件很严。
 * 必须先在本服见过一次正常的击退才开始判（防止服务器改了击退）。
 * 旧版条件 hurtResistantTime > 6 && < 1 永远不成立，这项之前实际不会触发。
 */
public class VelocityCheck extends Check {
   @Override
   public String getName() {
      return "Velocity";
   }

   @Override
   public void onHit(PlayerData attacker, PlayerData victim, HitInfo hit) {
      PlayerData.Sample before = victim.at(hit.tick - 1);
      PlayerData.Sample a = attacker.at(hit.tick);
      if (before == null || a == null || !hit.victimGround || before.riding || before.liquid || before.web || before.climb || before.ceiling
         || before.soft || victim.lastTeleportTick > hit.tick - 20 || victim.lastRidingTick > hit.tick - 20) {
         return;
      }

      for (int i = 0; i < 4; i++) {
         PlayerData.Sample s = victim.at(hit.tick - 1 - i * 2);
         if (s == null || !s.ground) {
            return;
         }
      }

      ArrayList<Record> records = victim.state(this.key("records"));
      if (records == null) {
         records = new ArrayList<>();
         victim.state(this.key("records"), records);
      }

      PlayerData.Sample old = victim.at(hit.tick - 6);
      double preSpeed = old == null ? 1.0 : Math.hypot(before.x - old.x, before.z - old.z) / Math.max(1, before.tick - old.tick);
      double dx = before.x - a.x;
      double dz = before.z - a.z;
      double len = Math.hypot(dx, dz);
      records.add(new Record(hit.tick, before, len < 0.01 ? 0.0 : dx / len, len < 0.01 ? 0.0 : dz / len, preSpeed, victim.pingTicks() + 8));
   }

   @Override
   public void onTick(PlayerData victim) {
      ArrayList<Record> records = victim.state(this.key("records"));
      if (records == null || records.isEmpty()) {
         return;
      }

      int t = tick();
      Iterator<Record> it = records.iterator();

      while (it.hasNext()) {
         Record r = it.next();
         if (t < r.tick + r.window) {
            continue;
         }

         it.remove();
         if (victim.lastTeleportTick > r.tick || victim.lastRidingTick > r.tick || victim.lastLiquidTick > r.tick || victim.lastClimbTick > r.tick) {
            continue;
         }

         double rise = -1.0;
         double push = 0.0;
         for (int i = 0; i < victim.size(); i++) {
            PlayerData.Sample s = victim.get(i);
            if (s.tick <= r.tick) {
               break;
            }

            rise = Math.max(rise, s.y - r.start.y);
            push = Math.max(push, (s.x - r.start.x) * r.dirX + (s.z - r.start.z) * r.dirZ);
         }

         HackerDetector detector = detector();
         if (rise <= -0.5) {
            // 被打下了台阶/掉下去了，结果不可信
            continue;
         }

         if (rise >= 0.25) {
            detector.knockbackObserved = true;
            victim.decay(this.key("vertical"), 0.5);
         } else if (detector.knockbackObserved) {
            if (victim.addBuffer(this.key("vertical"), 1.0) >= 3.0) {
               victim.setBuffer(this.key("vertical"), 1.0);
               this.flag(victim, String.format("No vertical knockback (rise %.2f)", Math.max(0.0, rise)));
            }

            continue;
         }

         boolean swung = victim.lastSwingTick > r.tick - 2;
         if (!swung && r.preSpeed < 0.05 && (r.dirX != 0.0 || r.dirZ != 0.0) && !this.wallBehind(victim, r)) {
            if (push < 0.2 && detector.knockbackObserved) {
               if (victim.addBuffer(this.key("horizontal"), 1.0) >= 3.0) {
                  victim.setBuffer(this.key("horizontal"), 1.0);
                  this.flag(victim, String.format("No horizontal knockback (pushed %.2f)", push));
               }
            } else {
               victim.decay(this.key("horizontal"), 0.5);
            }
         }
      }
   }

   private boolean wallBehind(PlayerData victim, Record r) {
      AABB box = r.start.box(0.6, 1.8).move(r.dirX * 0.8, 0.05, r.dirZ * 0.8);
      return mc.level.getCollisions(victim.player, box).iterator().hasNext();
   }

   @Override
   public void reset() {
   }

   private static final class Record {
      final int tick;
      final PlayerData.Sample start;
      final double dirX;
      final double dirZ;
      final double preSpeed;
      final int window;

      Record(int tick, PlayerData.Sample start, double dirX, double dirZ, double preSpeed, int window) {
         this.tick = tick;
         this.start = start;
         this.dirX = dirX;
         this.dirZ = dirZ;
         this.preSpeed = preSpeed;
         this.window = window;
      }
   }
}
