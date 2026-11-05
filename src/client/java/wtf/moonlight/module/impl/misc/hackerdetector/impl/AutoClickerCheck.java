package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import java.util.ArrayDeque;
import net.minecraft.entity.player.EntityPlayer;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;

/**
 * 只统计战斗中的挥手（附近 5 格内有别的玩家，且没在挖/放方块）。
 * 挥手到达时间按收包时刻记录；真人点击经服务端 tick 量化后间隔抖动很大，
 * 固定间隔的连点器即使到达也只差网络抖动几毫秒。
 */
public class AutoClickerCheck extends Check {
   @Override
   public String getName() {
      return "Auto Clicker";
   }

   @Override
   public void onSwing(PlayerData data) {
      int t = tick();
      if (t - data.lastBreakTick < 10 || t - data.lastPlaceTick < 5 || !this.inCombat(data)) {
         return;
      }

      ArrayDeque<Long> clicks = data.state(this.key("clicks"));
      if (clicks == null) {
         clicks = new ArrayDeque<>();
         data.state(this.key("clicks"), clicks);
      }

      long now = data.swingTimes.isEmpty() ? System.currentTimeMillis() : data.swingTimes.peekLast();
      if (!clicks.isEmpty() && now - clicks.peekLast() > 600L) {
         clicks.clear();
      }

      clicks.addLast(now);
      while (clicks.size() > 25) {
         clicks.pollFirst();
      }

      int cps = 0;
      for (long c : clicks) {
         if (now - c <= 1000L) {
            cps++;
         }
      }

      if (cps > 22) {
         if (data.addBuffer(this.key("cps"), 1.0) >= 10.0) {
            data.setBuffer(this.key("cps"), 0.0);
            this.flag(data, "CPS " + cps);
         }
      } else {
         data.decay(this.key("cps"), 0.5);
      }

      if (clicks.size() >= 25) {
         long[] intervals = new long[clicks.size() - 1];
         Long prev = null;
         int i = 0;
         for (long c : clicks) {
            if (prev != null) {
               intervals[i++] = c - prev;
            }

            prev = c;
         }

         double mean = 0.0;
         for (long v : intervals) {
            mean += v;
         }

         mean /= intervals.length;
         double var = 0.0;
         for (long v : intervals) {
            var += (v - mean) * (v - mean);
         }

         double std = Math.sqrt(var / intervals.length);
         if (mean <= 125.0 && std < 10.0) {
            clicks.clear();
            this.flag(data, String.format("Consistent clicks %.1f CPS, std %.1fms", 1000.0 / mean, std));
         }
      }
   }

   private boolean inCombat(PlayerData data) {
      for (EntityPlayer other : mc.theWorld.playerEntities) {
         if (other != data.player && other.getDistanceSqToEntity(data.player) < 25.0) {
            return true;
         }
      }

      return false;
   }
}
