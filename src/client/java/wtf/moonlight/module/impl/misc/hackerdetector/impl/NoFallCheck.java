package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import wtf.moonlight.module.impl.misc.HackerDetector;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 1. 地面伪造：S14 里的 onGround 是客户端自己报的，服务端原样广播。下落中报"在地面"但脚下没有任何碰撞箱。
 * 2. 落地不掉血：从 6 格以上摔下（1.9+ 8 格）落在硬地上却没有受伤状态。
 *    只有本服见过别人正常摔伤才判；自己摔下来没掉血说明本服关了摔落伤害，直接停用。
 *    远端玩家的 fallDistance 客户端从不更新，旧版这项永远不会触发。
 */
public class NoFallCheck extends Check {
   @Override
   public String getName() {
      return "No Fall";
   }

   @Override
   public void onTick(PlayerData data) {
      this.groundSpoof(data);
      this.noDamage(data);
   }

   private void groundSpoof(PlayerData data) {
      PlayerData.Sample s = data.latest();
      PlayerData.Sample prev = null;
      for (int i = 1; i < Math.min(data.size(), 4); i++) {
         if (data.get(i).moved) {
            prev = data.get(i);
            break;
         }
      }

      int t = tick();
      if (s == null || prev == null || !s.ground || !s.moved || s.riding || s.liquid || s.climb || s.web
         || t - data.lastTeleportTick < 10 || t - data.lastRidingTick < 10 || t - data.lastClimbTick < 5) {
         data.decay(this.key("spoof"), 0.01);
         return;
      }

      if (prev.y - s.y < 0.1) {
         return;
      }

      double depth = PlayerUtil.modern() ? 0.8 : 0.5;
      if (!PlayerUtil.hasSupport(mc.level, data.player, s, depth, 0.1)) {
         if (data.addBuffer(this.key("spoof"), 1.0) >= 4.0) {
            data.setBuffer(this.key("spoof"), 2.0);
            this.flag(data, String.format("Spoofed ground while falling (dy %.2f)", s.y - prev.y));
         }
      }
   }

   private void noDamage(PlayerData data) {
      int t = tick();
      int land = data.lastLandTick;
      if (t - land != 12) {
         return;
      }

      double minDrop = PlayerUtil.modern() ? 8.0 : 6.0;
      if (data.landDrop < minDrop || data.landSoft || data.lastHurtTick >= land - 3 || data.disturbed(land, 20)) {
         return;
      }

      for (int i = 0; i <= 14 && i < data.size(); i++) {
         PlayerData.Sample s = data.get(i);
         if (s.potion || s.liquid || s.web || s.climb || s.soft) {
            return;
         }
      }

      HackerDetector d = detector();
      if (data.player == mc.player) {
         if (!mc.player.getAbilities().mayfly) {
            d.fallDamageDisabled = true;
         }

         return;
      }

      if (!d.fallDamageObserved || d.fallDamageDisabled) {
         return;
      }

      this.flag(data, String.format("No damage after %.1f block fall", data.landDrop));
   }
}
