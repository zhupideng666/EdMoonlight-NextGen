package wtf.moonlight.util.render.animations.advanced.impl;

import net.minecraft.util.Mth;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;

public class EaseOutExpo extends Animation {
   public EaseOutExpo(int ms, double endPoint) {
      super(ms, endPoint);
   }

   public EaseOutExpo(int ms, double endPoint, Direction direction) {
      super(ms, endPoint, direction);
   }

   @Override
   protected double getEquation(double x) {
      return Mth.equal((float)x, 1.0F) ? 1.0 : 1.0 - Math.pow(2.0, -10.0 * x);
   }
}
