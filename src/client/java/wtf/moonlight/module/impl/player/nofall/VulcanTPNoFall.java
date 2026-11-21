package wtf.moonlight.module.impl.player.nofall;

import com.cubk.EventTarget;
import net.minecraft.world.phys.shapes.VoxelShape;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.module.impl.player.NoFall;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * LiquidBounce NoFallVulcanTP（Vulcan 2.8.8）：摔落距离 2.5~50 格且下方（到 Void Level 为止）有方块时，
 * 移动包报“在地面”，Y 速度设成 -99.887575 下一 tick 直接落到地面，并按一下潜行。下方是虚空时不触发。
 */
public class VulcanTPNoFall extends Mode<NoFall> {
   private final SliderValue voidLevel = this.number("Void Level", 0.0, -256.0, 0.0, 1.0);
   private boolean sneakNext;

   public VulcanTPNoFall(String name, NoFall parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.sneakNext = false;
   }

   private boolean collidesBelow(double until) {
      if (mc.player.getY() < until || mc.player.getBoundingBox().minY < until) {
         return false;
      }

      for (VoxelShape shape : mc.level.getBlockCollisions(mc.player, mc.player.getBoundingBox().setMinY(until))) {
         if (!shape.isEmpty()) {
            return true;
         }
      }

      return false;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      double fall = mc.player.fallDistance;
      if (event.isPre() && fall >= 2.5 && fall <= 50.0 && this.collidesBelow(this.voidLevel.getValue())) {
         event.setOnGround(true);
         mc.player.setDeltaMovement(0.0, -99.887575, 0.0);
         this.sneakNext = true;
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.sneakNext) {
         event.setSneaking(true);
         this.sneakNext = false;
      }
   }
}
