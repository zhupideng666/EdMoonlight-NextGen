package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation;

import net.minecraft.util.Mth;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/** Curve rotation (elowen {@code o/Y/Z/l/J/M}): step starts at maxStep, decays x0.85 per tick, floor 5. */
public class CurveRotation implements RotationHandler {
   private static final float STEP_DECAY_FACTOR = 0.85F;
   private static final float MIN_STEP = 5.0F;
   private float currentStep = 0.0F;
   private boolean arrived = true;

   @Override
   public Rot2f apply(ElowenScaffold engine, Rot2f current, Rot2f target, float maxStep) {
      if (this.arrived) {
         this.currentStep = maxStep;
         this.arrived = false;
      }
      if (this.currentStep <= 0.0F) {
         this.currentStep = maxStep;
      }
      float dx = Mth.wrapDegrees(target.getYaw() - current.getYaw());
      float dy = target.getPitch() - current.getPitch();
      float moveX = Math.abs(dx);
      float limit = 0.5F;
      if (moveX < limit && Math.abs(dy) < limit) {
         this.arrived = true;
         return new Rot2f(target.getYaw(), target.getPitch());
      }
      moveX = -this.currentStep;
      limit = Math.min(this.currentStep, dx);
      float stepX = Math.max(moveX, limit);
      float stepY = Math.max(-this.currentStep, Math.min(this.currentStep, dy));
      this.currentStep = Math.max(MIN_STEP, this.currentStep * STEP_DECAY_FACTOR);
      return new Rot2f(current.getYaw() + stepX, current.getPitch() + stepY);
   }
}
