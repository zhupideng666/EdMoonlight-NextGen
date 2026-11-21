package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation;

import net.minecraft.util.Mth;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/**
 * Heypixel rotation (elowen {@code o/Y/Z/l/J/V}). On ground: yaw steps toward the target, pitch toward 90, freeze 2 ticks
 * once aligned. In air: 80 deg limit on air tick 1, otherwise 50, the target itself from air tick 3; limit minus 0.001..0.005.
 */
public class HeypixelRotation implements RotationHandler {
   private static final int MAX_AIR_TICKS = 3;
   private static final float GROUND_MAX_DELTA = 80.0F;
   private static final float AIR_MAX_DELTA = 50.0F;
   private static final int STILL_TICK_HOLD = 2;
   private int groundTicks = 0;
   private int airTicks = 0;
   private int stillTicks = 0;
   private boolean wasAligned = false;

   @Override
   public Rot2f apply(ElowenScaffold engine, Rot2f current, Rot2f target, float maxStep) {
      if (engine.minecraft().player == null) {
         return target;
      }
      boolean onGround = engine.minecraft().player.onGround();
      if (onGround) {
         ++this.groundTicks;
         this.airTicks = 0;
      } else {
         ++this.airTicks;
         this.groundTicks = 0;
      }
      int tick = this.stillTicks--;
      if (tick > 0) {
         return current;
      }
      tick = onGround ? 1 : 0;
      if (tick != 0) {
         float yaw = ElowenScaffold.stepTo(current.getYaw(), target.getYaw(), maxStep);
         float pitch = ElowenScaffold.stepTo(current.getPitch(), 90.0F, maxStep);
         float yawDelta = Math.abs(Mth.wrapDegrees(yaw - target.getYaw())) - 1.0F;
         int yawSign = yawDelta == 0.0F ? 0 : (yawDelta < 0.0F ? -1 : 1);
         boolean aligned;
         if (yawSign >= 0) {
            aligned = false;
         } else {
            float pitchDelta = Math.abs(pitch - 90.0F) - 1.0F;
            int pitchSign = pitchDelta == 0.0F ? 0 : (pitchDelta < 0.0F ? -1 : 1);
            aligned = pitchSign < 0;
         }
         if (aligned && !this.wasAligned) {
            this.stillTicks = STILL_TICK_HOLD;
         }
         this.wasAligned = aligned;
         return new Rot2f(Mth.wrapDegrees(yaw), pitch);
      }
      this.wasAligned = false;
      int currentAirTicks = this.airTicks;
      if (currentAirTicks >= MAX_AIR_TICKS) {
         return target;
      }
      float maxDelta = currentAirTicks == 1 ? GROUND_MAX_DELTA : AIR_MAX_DELTA;
      float remaining = maxDelta - (float)(0.001 + Math.random() * (0.005 - 0.001));
      return new Rot2f(Mth.wrapDegrees(ElowenScaffold.stepTo(current.getYaw(), target.getYaw(), remaining)), target.getPitch());
   }
}
