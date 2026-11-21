package wtf.moonlight.module.impl.movement.wallclimb;

import com.cubk.EventTarget;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.WallClimb;
import wtf.moonlight.module.rise.Mode;

/**
 * LiquidBounce SpiderVulcan288（Vulcan 2.8.8）：贴墙（非梯子）时等 2 tick，Y 速度 9.6599696 一下冲上去，
 * 再等 2 tick 把速度设成 (0, 0.0001, 0) 停住；离开墙时 Y 速度清零。
 */
public class VulcanWallClimb extends Mode<WallClimb> {
   private boolean requiresStop;
   private int sequence = -1;

   public VulcanWallClimb(String name, WallClimb parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.requiresStop = false;
      this.sequence = -1;
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      if (this.sequence >= 0) {
         this.sequence++;
         Vec3 m = mc.player.getDeltaMovement();
         if (this.sequence == 2) {
            mc.player.setDeltaMovement(m.x, 9.6599696, m.z);
         } else if (this.sequence == 4) {
            mc.player.setDeltaMovement(0.0, 0.0001, 0.0);
            this.sequence = -1;
         }

         return;
      }

      if (mc.player.horizontalCollision) {
         if (!mc.player.onClimbable()) {
            this.requiresStop = true;
            this.sequence = 0;
         }
      } else if (this.requiresStop) {
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, 0.0, m.z);
         this.requiresStop = false;
      }
   }
}
