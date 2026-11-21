package wtf.moonlight.module.impl.movement.speed;

import com.cubk.EventTarget;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.player.MovementUtil;

/**
 * LiquidBounce SpeedVulcanGround286（Vulcan 2.8.6）：不跳，贴地 strafe 0.42（侧移 0.41，速度 II+ 0.59），
 * Y 速度 0.005，发出的位置 Y 再 +0.005。按住跳跃键时不生效（正常跳）。
 */
public class VulcanGround286Speed extends Mode<Speed> {
   public VulcanGround286Speed(String name, Speed parent) {
      super(name, parent);
   }

   private static boolean collidesBottom() {
      for (VoxelShape shape : mc.level.getBlockCollisions(mc.player, mc.player.getBoundingBox().move(0.0, -0.005, 0.0))) {
         if (!shape.isEmpty()) {
            return true;
         }
      }

      return false;
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      if (MovementUtil.isMoving() && !mc.options.keyJump.isDown() && collidesBottom()) {
         MobEffectInstance effect = mc.player.getEffect(MobEffects.SPEED);
         boolean sideways = mc.options.keyLeft.isDown() != mc.options.keyRight.isDown();
         double speed = effect != null && effect.getAmplifier() > 0 ? 0.59 : (sideways ? 0.41 : 0.42);
         MovementUtil.strafe(speed);
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, 0.005, m.z);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre() && !mc.options.keyJump.isDown() && collidesBottom()) {
         event.setY(event.getY() + 0.005);
      }
   }
}
