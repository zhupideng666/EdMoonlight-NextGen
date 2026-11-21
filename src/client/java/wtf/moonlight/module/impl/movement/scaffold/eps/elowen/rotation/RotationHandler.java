package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.rotation;

import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/** eps ElowenScaffold rotation handler interface (elowen {@code o/Y/Z/l/J/X}). */
public interface RotationHandler {
   /**
    * @param engine  engine
    * @param current current script rotation
    * @param target  target rotation
    * @param maxStep per-tick max step (Rotation Speed / Back Rotation Speed)
    * @return new script rotation for this tick
    */
   Rot2f apply(ElowenScaffold engine, Rot2f current, Rot2f target, float maxStep);
}
