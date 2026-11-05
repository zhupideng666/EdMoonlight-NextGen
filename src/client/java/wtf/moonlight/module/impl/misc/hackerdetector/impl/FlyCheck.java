package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 服务端报告离地 2 秒以上，且高度几乎不变（悬停）或持续上升，并且脚下确实没有方块。
 * 排除：创造/旁观、液体/梯子/蛛网、骑乘、鞘翅、外力、药水（漂浮/缓降）。
 * 注意：服务器给了 /fly 的玩家也会被判，大厅里请关掉此项。
 */
public class FlyCheck extends Check {
   private static final int WINDOW = 40;

   @Override
   public String getName() {
      return "Fly";
   }

   @Override
   public void onTick(PlayerData data) {
      int t = tick();
      if (data.size() <= WINDOW || data.disturbed(t, 40) || t - data.lastLiquidTick < 40 || t - data.lastClimbTick < 40) {
         return;
      }

      double minY = Double.MAX_VALUE;
      double maxY = -Double.MAX_VALUE;
      for (int i = 0; i <= WINDOW; i++) {
         PlayerData.Sample s = data.get(i);
         if (s.ground || s.potion || s.web || s.gliding) {
            return;
         }

         minY = Math.min(minY, s.y);
         maxY = Math.max(maxY, s.y);
      }

      PlayerData.Sample now = data.get(0);
      PlayerData.Sample old = data.get(WINDOW);
      double rise = now.y - old.y;
      // 1.9+ 鞘翅标记可能被 Via 去掉：高速水平移动且在缓慢下降的当作滑翔
      if (PlayerUtil.modern() && data.speedXZ(WINDOW) > 0.5 && rise < 0.0) {
         return;
      }

      if (PlayerUtil.hasSupport(mc.theWorld, data.player, now, 0.6, 0.3)) {
         return;
      }

      String reason = null;
      if (maxY - minY < 0.5) {
         reason = String.format("Hovering %.2f for %d ticks", maxY - minY, WINDOW);
      } else if (rise > 3.0) {
         reason = String.format("Rising %.1f blocks in air", rise);
      }

      if (reason != null) {
         if (data.addBuffer(this.key("fly"), 1.0) >= 20.0) {
            data.setBuffer(this.key("fly"), 10.0);
            this.flag(data, reason);
         }
      } else {
         data.decay(this.key("fly"), 1.0);
      }
   }
}
