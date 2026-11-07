package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 1. pitch 超出 ±90：服务端任何版本都会夹住，只有直接发包的挂才会出现。
 * 2. 静默转头：挥手/放方块前后视角大幅甩过去又立刻甩回来（Aura/Scaffold 的转头）。
 *    原版"转速 > 50° 且在挥手"会误判正常甩枪，已去掉。
 */
public class AngleCheck extends Check {
   @Override
   public String getName() {
      return "Angle";
   }

   @Override
   public void onTick(PlayerData data) {
      Float badPitch = data.state("badPitch");
      if (badPitch != null) {
         data.state("badPitch", null);
         this.flag(data, "Invalid pitch " + String.format("%.1f", badPitch));
      }

      if (data.size() < 4) {
         return;
      }

      PlayerData.Sample now = data.get(0);
      PlayerData.Sample last = null;
      for (int i = 1; i < 4; i++) {
         PlayerData.Sample s = data.get(i);
         if (s != null && s.yaw != now.yaw) {
            last = s;
            break;
         }
      }

      if (last == null || now.yaw == data.get(1).yaw) {
         return;
      }

      float delta = PlayerUtil.wrap(now.yaw - last.yaw);
      Float snap = data.state(this.key("snap"));
      Integer snapTick = data.state(this.key("snapTick"));
      int t = tick();
      if (snap != null && snapTick != null && t - snapTick <= 5 && Math.abs(delta) >= 75.0F && Math.signum(delta) != Math.signum(snap)) {
         boolean acted = Math.abs(data.lastSwingTick - snapTick) <= 3 || Math.abs(data.lastPlaceTick - snapTick) <= 3;
         data.state(this.key("snap"), null);
         if (acted) {
            if (data.addBuffer(this.key("snapback"), 1.0) >= 3.0) {
               data.setBuffer(this.key("snapback"), 1.0);
               this.flag(data, String.format("Snap rotation %.0f° -> %.0f°", snap, delta));
            }

            return;
         }
      }

      if (Math.abs(delta) >= 90.0F) {
         data.state(this.key("snap"), delta);
         data.state(this.key("snapTick"), t);
      } else if (Math.abs(delta) > 2.0F) {
         data.decay(this.key("snapback"), 0.02);
      }
   }
}
