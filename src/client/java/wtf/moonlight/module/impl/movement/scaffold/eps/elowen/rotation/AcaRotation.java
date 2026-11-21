package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation;

import net.minecraft.util.Mth;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/** ACA rotation (elowen {@code o/Y/Z/l/J/T}), with the eps convergence fixes (step toward target, snap within 0.5). */
public class AcaRotation implements RotationHandler {
   private static final float MAX_STEP = 12.0F;
   private static final float STEP_FACTOR = 0.35F;

   @Override
   public Rot2f apply(ElowenScaffold engine, Rot2f current, Rot2f target, float maxStep) {
      float stepYaw = Mth.wrapDegrees(target.getYaw() - current.getYaw()) * STEP_FACTOR;
      float stepPitch = (target.getPitch() - current.getPitch()) * STEP_FACTOR;
      double distance = Math.sqrt(stepYaw * stepYaw + stepPitch * stepPitch);
      if (distance > MAX_STEP) {
         distance = MAX_STEP / distance;
         stepYaw = (float)((double)stepYaw * distance);
         stepPitch = (float)((double)stepPitch * distance);
      }
      float yaw = current.getYaw() + stepYaw;
      float pitch = current.getPitch() + stepPitch;
      float yawDistance = Math.abs(Mth.wrapDegrees(yaw - target.getYaw())) - 0.5F;
      int yawSign = yawDistance == 0.0F ? 0 : (yawDistance < 0.0F ? -1 : 1);
      if (yawSign < 0) {
         yaw = target.getYaw();
      }
      float pitchDistance = Math.abs(pitch - target.getPitch()) - 0.5F;
      yawSign = pitchDistance == 0.0F ? 0 : (pitchDistance < 0.0F ? -1 : 1);
      if (yawSign < 0) {
         pitch = target.getPitch();
      }
      return new Rot2f(yaw, pitch);
   }
}
