package wtf.moonlight.module.impl.movement.speed;

import com.cubk.EventTarget;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.AfterJumpEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.player.MovementUtil;

/**
 * LiquidBounce SpeedVulcan288（Vulcan 2.8.8）：自动跳，起跳后 5 tick 按固定表 strafe（有速度 II+ 时用另一张表），
 * 第 2 tick 把 Y 速度压到 -0.37（速度 II+ 为 -0.5）；下落时移动包报“在地面”。
 * 速度 II+ 下落中水平速度每 tick ×1.055。
 */
public class Vulcan288Speed extends Mode<Speed> {
   private static final double[] NORMAL = {0.5, 0.31, 0.29, 0.27, 0.28};
   private static final double[] BOOSTED = {0.771, 0.605, 0.57, 0.595, 0.595};
   private int ticksSinceJump = -1;

   public Vulcan288Speed(String name, Speed parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.ticksSinceJump = -1;
   }

   private static boolean hasSpeed() {
      MobEffectInstance effect = mc.player.getEffect(MobEffects.SPEED);
      return effect != null && effect.getAmplifier() != 0;
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (mc.player.onGround() && MovementUtil.isMoving()) {
         event.setJumping(true);
      }
   }

   @EventTarget
   public void onAfterJump(AfterJumpEvent event) {
      this.ticksSinceJump = 0;
      MovementUtil.strafe((hasSpeed() ? BOOSTED : NORMAL)[0]);
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      boolean boosted = hasSpeed();
      if (this.ticksSinceJump >= 0) {
         int t = ++this.ticksSinceJump;
         if (t <= 4) {
            MovementUtil.strafe((boosted ? BOOSTED : NORMAL)[t]);
            if (t == 2) {
               Vec3 m = mc.player.getDeltaMovement();
               mc.player.setDeltaMovement(m.x, boosted ? -0.5 : -0.37, m.z);
            }
         }

         if (t >= 4) {
            this.ticksSinceJump = -1;
         }
      }

      if (!mc.player.onGround() && mc.player.fallDistance > 0 && boosted) {
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x * 1.055, m.y, m.z * 1.055);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre() && mc.player.getDeltaMovement().y < 0) {
         event.setOnGround(true);
      }
   }
}
