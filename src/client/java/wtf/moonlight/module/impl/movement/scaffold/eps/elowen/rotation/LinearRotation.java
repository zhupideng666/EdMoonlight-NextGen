package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation;

import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/** Linear rotation (elowen {@code o/Y/Z/l/J/s}). */
public class LinearRotation implements RotationHandler {
   @Override
   public Rot2f apply(ElowenScaffold engine, Rot2f current, Rot2f target, float maxStep) {
      float yaw = ElowenScaffold.stepTo(current.getYaw(), target.getYaw(), maxStep);
      float pitch = ElowenScaffold.stepTo(current.getPitch(), target.getPitch(), maxStep);
      return new Rot2f(yaw, pitch);
   }
}
