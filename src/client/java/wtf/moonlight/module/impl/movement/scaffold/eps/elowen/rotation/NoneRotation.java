package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation;

import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/** None rotation (elowen {@code o/Y/Z/l/J/J}): keep the server rotation. */
public class NoneRotation implements RotationHandler {
   @Override
   public Rot2f apply(ElowenScaffold engine, Rot2f current, Rot2f target, float maxStep) {
      return new Rot2f(engine.serverYaw(), engine.serverPitch());
   }
}
