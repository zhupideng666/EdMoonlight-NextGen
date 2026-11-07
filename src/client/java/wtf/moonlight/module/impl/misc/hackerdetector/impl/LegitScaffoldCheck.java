package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;

/**
 * Eagle：每到方块边缘自动蹲一下放方块再站起。
 * 以服务端广播为准：2 秒内脚下放了 ≥8 块，几乎每块前 2 tick 内都有一次新的下蹲，
 * 每次下蹲都极短（≤2 tick）且平均速度明显高于正常蹲搭。
 * 旧版"潜行 tick 计数 > 5 + 本地 motion"会把普通蹲搭判成挂，且远端玩家 motion 不更新。
 */
public class LegitScaffoldCheck extends Check {
   @Override
   public String getName() {
      return "Legit Scaffold";
   }

   @Override
   public void onPlace(PlayerData data, BlockPos pos, int tick) {
      PlayerData.Sample s = data.latest();
      if (s == null || pos.getY() != Mth.floor(s.y + 0.01) - 1 || s.riding || s.liquid) {
         return;
      }

      ArrayDeque<Integer> places = data.state(this.key("places"));
      ArrayDeque<Integer> synced = data.state(this.key("synced"));
      if (places == null) {
         places = new ArrayDeque<>();
         synced = new ArrayDeque<>();
         data.state(this.key("places"), places);
         data.state(this.key("synced"), synced);
      }

      places.addLast(tick);
      Integer edge = data.sneakEdges.peekLast();
      if (edge != null && tick - edge <= 2 && tick - edge >= -1) {
         synced.addLast(tick);
      }

      while (!places.isEmpty() && places.peekFirst() < tick - 40) {
         places.pollFirst();
      }

      while (!synced.isEmpty() && synced.peekFirst() < tick - 40) {
         synced.pollFirst();
      }

      if (places.size() < 8 || synced.size() < places.size() * 0.8) {
         return;
      }

      // 每次下蹲的持续时间
      int sneakTicks = 0;
      int edges = 0;
      for (int i = 0; i < Math.min(40, data.size()); i++) {
         PlayerData.Sample h = data.get(i);
         if (h.sneaking) {
            sneakTicks++;
         }

         if (i + 1 < data.size() && h.sneaking && !data.get(i + 1).sneaking) {
            edges++;
         }

         if (!h.ground && i < 10) {
            return;
         }
      }

      double hold = edges == 0 ? 99.0 : (double)sneakTicks / edges;
      double speed = data.speedXZ(Math.min(39, data.size() - 1));
      if (edges >= 6 && hold <= 2.0 && speed >= 0.12) {
         places.clear();
         synced.clear();
         this.flag(data, String.format("Eagle bridging (%d sneaks, %.1f ticks each, %.2f b/t)", edges, hold, speed));
      }
   }
}
