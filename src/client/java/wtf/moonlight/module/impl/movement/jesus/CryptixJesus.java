package wtf.moonlight.module.impl.movement.jesus;

import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LiquidBlock;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.movement.Jesus;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.player.CryptixMove;

/**
 * Cryptix 2.7 Jesus（不按跳跃时生效）：
 * <ul>
 *   <li>BlocksMC：脚在液体里时 Y -0.015 + 0.135 速度，每 2 tick 一次 Y 0.0463 + 0.155；完全在水里时 Y 0.15 往上浮。</li>
 *   <li>Vulcan：脚下是液体就 Y 0.42 弹起，连续 10 次后往下瞬移 1.5 格；落地清零。</li>
 * </ul>
 */
public class CryptixJesus extends Mode<Jesus> {
   private final ListValue type = this.list("Cryptix Mode", new String[]{"BlocksMC", "Vulcan"}, "BlocksMC");
   private int waterTick;

   public CryptixJesus(String name, Jesus parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.waterTick = 0;
   }

   private static boolean liquid(double dy) {
      BlockPos pos = BlockPos.containing(mc.player.getX(), mc.player.getY() + dy, mc.player.getZ());
      return mc.level.getBlockState(pos).getBlock() instanceof LiquidBlock;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null || mc.options.keyJump.isDown()) {
         return;
      }

      if (this.type.is("Vulcan")) {
         if (liquid(-1.0)) {
            CryptixMove.setMotionY(0.42F);
            this.waterTick++;
         }

         if (this.waterTick >= 10) {
            mc.player.setPos(mc.player.getX(), mc.player.getY() - 1.5, mc.player.getZ());
            this.waterTick = 0;
         }

         if (mc.player.onGround()) {
            this.waterTick = 0;
         }
      } else {
         if (liquid(0.0)) {
            CryptixMove.setMotionY(-0.015F);
            CryptixMove.strafe(0.135);
            this.waterTick++;
         }

         if (this.waterTick >= 2) {
            CryptixMove.setMotionY(0.046318803010859555);
            CryptixMove.strafe(0.155);
            this.waterTick = 0;
         }

         if (mc.player.isInWater()) {
            CryptixMove.setMotionY(0.15F);
         }
      }
   }
}
