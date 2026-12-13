package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Legacy Client Flight —— NCP：每 tick motionY = -NCP Motion（按潜行 -0.5 下降），按当前速度 strafe，
 * 所有移动包报在地面。潜行键只用来下降，不真的潜行。
 */
public class LegacyNCPFlight extends Mode<Fly> {
   private final SliderValue ncpMotion = this.number("NCP Motion", 0.04, 0.0, 1.0, 0.01);

   public LegacyNCPFlight(String name, Fly parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      if (mc.player != null) {
         this.apply();
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.apply();
   }

   private void apply() {
      Vec3 m = mc.player.getDeltaMovement();
      double y = mc.options.keyShift.isDown() ? -0.5 : -this.ncpMotion.getValue();
      mc.player.setDeltaMovement(m.x, y, m.z);
      MovementUtil.strafe();
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      event.setSneaking(false);
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre()) {
         event.setOnGround(true);
      }
   }
}
