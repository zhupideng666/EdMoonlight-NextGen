package wtf.moonlight.module.impl.misc.hackerdetector.impl;

import java.util.ArrayList;
import java.util.Iterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;

/**
 * 放置由广播的方块变化反推（空气 → 实心，唯一一个站在正上方附近的玩家）。评估延后 3 tick，等挥手/视角包到齐。
 * 1. Tower：同一列连续往上放，间隔 ≤ 6 tick（原版跳跃塔约 10~12 tick 一格）。
 * 2. 朝前搭路：脚下悬空，唯一能点的面在身后，服务端视角却一直朝前（没有转头/静默转头）。
 * 3. 不挥手放置：只在 1.8 服判（1.9+ 副手放置/Via 翻译挥手不可靠）。
 * 旧版"yaw 恰好等于上一帧 +180"几乎不会成立。
 */
public class ScaffoldCheck extends Check {
   @Override
   public String getName() {
      return "Scaffold";
   }

   @Override
   public void onPlace(PlayerData data, BlockPos pos, int tick) {
      ArrayList<Object[]> pending = data.state(this.key("pending"));
      if (pending == null) {
         pending = new ArrayList<>();
         data.state(this.key("pending"), pending);
      }

      pending.add(new Object[]{pos, tick});
   }

   @Override
   public void onTick(PlayerData data) {
      ArrayList<Object[]> pending = data.state(this.key("pending"));
      if (pending == null || pending.isEmpty()) {
         return;
      }

      Iterator<Object[]> it = pending.iterator();

      while (it.hasNext()) {
         Object[] entry = it.next();
         int placeTick = (Integer)entry[1];
         if (tick() >= placeTick + 3) {
            it.remove();
            this.evaluate(data, (BlockPos)entry[0], placeTick);
         }
      }
   }

   private void evaluate(PlayerData data, BlockPos pos, int placeTick) {
      PlayerData.Sample s = data.at(placeTick);
      if (s == null || s.liquid || s.climb || s.riding || data.disturbed(placeTick, 10)) {
         return;
      }

      this.tower(data, pos, placeTick, s);
      int feetY = Mth.floor(s.y + 0.01) - 1;
      if (pos.getY() == feetY) {
         this.forward(data, pos, placeTick, s);
         if (!PlayerUtil.modern()) {
            if (Math.abs(data.lastSwingTick - placeTick) > 3) {
               if (data.addBuffer(this.key("swing"), 1.0) >= 5.0) {
                  data.setBuffer(this.key("swing"), 2.0);
                  this.flag(data, "Placed blocks without swinging");
               }
            } else {
               data.decay(this.key("swing"), 1.0);
            }
         }
      }
   }

   private void tower(PlayerData data, BlockPos pos, int placeTick, PlayerData.Sample s) {
      BlockPos last = data.state(this.key("lastPos"));
      Integer lastTick = data.state(this.key("lastTick"));
      data.state(this.key("lastPos"), pos);
      data.state(this.key("lastTick"), placeTick);
      if (last == null || pos.getX() != last.getX() || pos.getZ() != last.getZ() || pos.getY() != last.getY() + 1) {
         data.setBuffer(this.key("tower"), 0.0);
         return;
      }

      int interval = placeTick - lastTick;
      if (interval <= 6 && !s.potion) {
         if (data.addBuffer(this.key("tower"), 1.0) >= 4.0) {
            data.setBuffer(this.key("tower"), 2.0);
            this.flag(data, "Tower too fast (" + interval + " ticks/block)");
         }
      } else if (interval > 8) {
         data.decay(this.key("tower"), 1.0);
      }
   }

   private void forward(PlayerData data, BlockPos pos, int placeTick, PlayerData.Sample s) {
      PlayerData.Sample old = data.at(placeTick - 6);
      if (old == null || s.sneaking) {
         return;
      }

      double mx = s.x - old.x;
      double mz = s.z - old.z;
      double len = Math.hypot(mx, mz);
      if (len / Math.max(1, s.tick - old.tick) < 0.1) {
         return;
      }

      mx /= len;
      mz /= len;
      // 只能从身后的方块点：前方/左右有可点的方块就不判
      for (Direction face : Direction.Plane.HORIZONTAL) {
         BlockPos n = pos.relative(face);
         BlockState state = mc.level.getBlockState(n);
         if (!state.isAir() && !state.canBeReplaced() && face.getStepX() * mx + face.getStepZ() * mz > -0.5) {
            return;
         }
      }

      if (!mc.level.getBlockState(pos.below()).isAir()) {
         return;
      }

      float moveYaw = PlayerUtil.yawTo(0.0, 0.0, mx, mz);
      float best = 0.0F;
      for (int i = 0; i < data.size(); i++) {
         PlayerData.Sample r = data.get(i);
         if (r.tick > placeTick + 2) {
            continue;
         }

         if (r.tick < placeTick - 4) {
            break;
         }

         // 低头接近 90° 时 yaw 无意义
         if (r.pitch > 82.0F) {
            return;
         }

         best = Math.max(best, PlayerUtil.angleDiff(r.yaw, moveYaw));
      }

      if (best < 70.0F) {
         if (data.addBuffer(this.key("forward"), 1.0) >= 3.0) {
            data.setBuffer(this.key("forward"), 1.0);
            this.flag(data, String.format("Bridging while facing forward (%.0f°)", best));
         }
      } else {
         data.decay(this.key("forward"), 0.5);
      }
   }
}
