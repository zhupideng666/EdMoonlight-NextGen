package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 疾跑只能向前。远端玩家的 moveForward/moveStrafing 客户端根本不更新（旧版一直读到 0，
 * 等于"只要疾跑就算横着走"），改为比较服务端位移方向和朝向。
 */
public class OmniSprintCheck extends Check {
   private static final int WINDOW = 10;

   @Override
   public String getName() {
      return "Omni Sprint";
   }

   @Override
   public void onTick(PlayerData data) {
      int t = tick();
      if (data.size() <= WINDOW || data.disturbed(t, 20) || t - data.lastLiquidTick < 20 || t - data.lastIceTick < 40) {
         return;
      }

      for (int i = 0; i <= WINDOW; i++) {
         PlayerData.Sample s = data.get(i);
         if (!s.ground || !s.sprinting || s.swimming || s.climb) {
            return;
         }
      }

      double speed = data.speedXZ(WINDOW);
      if (speed < 0.22) {
         data.decay(this.key("omni"), 0.25);
         return;
      }

      PlayerData.Sample now = data.get(0);
      PlayerData.Sample old = data.get(WINDOW);
      float moveYaw = PlayerUtil.yawTo(old.x, old.z, now.x, now.z);
      float diff = Math.max(PlayerUtil.angleDiff(moveYaw, now.yaw), PlayerUtil.angleDiff(moveYaw, data.get(WINDOW / 2).yaw));
      if (diff > 100.0F) {
         if (data.addBuffer(this.key("omni"), 1.0) >= 10.0) {
            data.setBuffer(this.key("omni"), 5.0);
            this.flag(data, String.format("Sprinting %.0f° away from facing (%.2f b/t)", diff, speed));
         }
      } else {
         data.decay(this.key("omni"), 0.5);
      }
   }
}
