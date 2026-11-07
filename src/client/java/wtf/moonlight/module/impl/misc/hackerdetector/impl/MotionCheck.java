package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 速度：按服务端位置算 10 tick 平均速度。远端玩家 motionX/Z 只在收到 S12 时被写一次、之后从不衰减，
 * 旧版用它判断会在被打一次之后一直误判。
 * 地面疾跑约 0.28，疾跑跳平均约 0.33；速度药水按 III 级放宽。1.9+ 空中有鞘翅/激流/风弹，只判 1.8 服。
 */
public class MotionCheck extends Check {
   private static final int WINDOW = 10;

   @Override
   public String getName() {
      return "Invalid motion";
   }

   @Override
   public void onTick(PlayerData data) {
      int t = tick();
      if (data.size() <= WINDOW || data.disturbed(t, 30) || t - data.lastIceTick < 40 || t - data.lastLiquidTick < 20 || t - data.lastClimbTick < 10) {
         return;
      }

      boolean allGround = true;
      boolean anyGround = false;
      boolean potion = false;
      for (int i = 0; i <= WINDOW; i++) {
         PlayerData.Sample s = data.get(i);
         allGround &= s.ground;
         anyGround |= s.ground;
         potion |= s.potion;
         if (s.web || s.soulSand) {
            return;
         }
      }

      double speed = data.speedXZ(WINDOW);
      double limit;
      if (allGround) {
         limit = potion ? 0.55 : 0.36;
      } else {
         if (PlayerUtil.modern() || anyGround && speed < 0.5) {
            return;
         }

         limit = potion ? 0.7 : 0.48;
      }

      if (speed > limit) {
         if (data.addBuffer(this.key("speed"), speed > limit * 1.5 ? 3.0 : 1.0) >= 6.0) {
            data.setBuffer(this.key("speed"), 3.0);
            this.flag(data, String.format("Too fast %.3f > %.3f b/t (%s)", speed, limit, allGround ? "ground" : "air"));
         }
      } else {
         data.decay(this.key("speed"), 0.25);
      }
   }
}
