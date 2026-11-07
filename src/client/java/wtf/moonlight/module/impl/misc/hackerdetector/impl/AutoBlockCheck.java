package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;

/**
 * 原版任何版本使用物品（格挡/盾/吃）期间都不能攻击，必须先松开。
 * 正常防砍每一刀之间都会出现"没在用"的间隙；元数据每 tick 才同步一次，偶尔会被吞，
 * 所以要求连续 6 刀、跨 1.5 秒都完全没出现间隙才判。
 * 原版"挥手动画还在播 + 格挡 >5 tick"会把正常防砍判成挂，已去掉。
 */
public class AutoBlockCheck extends Check {
   @Override
   public String getName() {
      return "Auto Block";
   }

   @Override
   public void onSwing(PlayerData data) {
      PlayerData.Sample s = data.latest();
      int t = tick();
      if (s == null || data.size() < 4 || t - data.lastBreakTick < 10 || t - data.lastPlaceTick < 5 || s.riding || s.liquid) {
         return;
      }

      for (int i = 0; i < 4; i++) {
         if (!data.get(i).using) {
            return;
         }
      }

      // 挥手后 2 tick 仍在用才算（防止松开的元数据晚到）
      data.state(this.key("pending"), t + 2);
   }

   @Override
   public void onTick(PlayerData data) {
      PlayerData.Sample s = data.latest();
      if (s == null) {
         return;
      }

      Integer streak = data.state(this.key("streak"));
      if (!s.using) {
         data.state(this.key("streak"), null);
         data.state(this.key("pending"), null);
         return;
      }

      Integer pending = data.state(this.key("pending"));
      if (pending == null || tick() < pending) {
         return;
      }

      data.state(this.key("pending"), null);
      if (streak == null) {
         data.state(this.key("start"), tick());
         streak = 0;
      }

      streak++;
      data.state(this.key("streak"), streak);
      int start = data.state(this.key("start"));
      if (streak >= 6 && tick() - start >= 30) {
         data.state(this.key("streak"), null);
         ItemStack held = data.player.getMainHandItem();
         this.flag(data, (!held.isEmpty() && held.is(ItemTags.SWORDS) ? "Attacking while blocking" : "Attacking while using item") + " x" + streak);
      }
   }
}
