package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 使用物品时移动输入 ×0.2，地面上最快约 0.06 格/tick（1.14.2+ 保留疾跑标记也一样，见 MC-152728）。
 * 只看服务端位置的实际速度，不看疾跑标记 —— 旧版"使用物品时疾跑"会误判所有 1.14.2+ 客户端。
 * 潜行同理：1.8 潜行最快约 0.09，1.19+ 有迅捷潜行附魔，阈值放宽。
 */
public class NoSlowCheck extends Check {
   private static final int WINDOW = 10;

   @Override
   public String getName() {
      return "No Slow";
   }

   @Override
   public void onTick(PlayerData data) {
      if (data.size() <= WINDOW || !this.clean(data)) {
         return;
      }

      boolean using = true;
      boolean sneaking = true;
      boolean potion = false;
      for (int i = 0; i <= WINDOW; i++) {
         PlayerData.Sample s = data.get(i);
         using &= s.using;
         sneaking &= s.sneaking;
         potion |= s.potion;
         if (!s.ground || s.riding || s.liquid || s.web || s.soulSand) {
            return;
         }
      }

      double speed = data.speedXZ(WINDOW);
      if (using) {
         double limit = potion ? 0.17 : 0.12;
         this.check(data, "use", speed, limit, "Not slowed while using item");
      } else if (sneaking) {
         double limit = PlayerUtil.v114() ? 0.21 : potion ? 0.16 : 0.12;
         this.check(data, "sneak", speed, limit, "Not slowed while sneaking");
      }
   }

   private void check(PlayerData data, String type, double speed, double limit, String verbose) {
      if (speed > limit) {
         if (data.addBuffer(this.key(type), 1.0) >= 8.0) {
            data.setBuffer(this.key(type), 4.0);
            this.flag(data, String.format("%s (%.3f > %.3f)", verbose, speed, limit));
         }
      } else {
         data.decay(this.key(type), 0.5);
      }
   }

   private boolean clean(PlayerData data) {
      int t = tick();
      return t - data.lastHurtTick > 30
         && t - data.lastVelocityTick > 30
         && t - data.lastTeleportTick > 20
         && t - data.lastIceTick > 40
         && t - data.lastRidingTick > 20
         && t - data.lastLiquidTick > 10
         && t - data.lastClimbTick > 10
         && t - data.lastGlideTick > 40;
   }
}
