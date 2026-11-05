package wtf.moonlight.util.render.animations.advanced.impl;

import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;

public class EaseOutSine extends Animation {
   public EaseOutSine(int ms, double endPoint) {
      super(ms, endPoint);
   }

   public EaseOutSine(int ms, double endPoint, Direction direction) {
      super(ms, endPoint, direction);
   }

   @Override
   protected boolean correctOutput() {
      return true;
   }

   @Override
   protected double getEquation(double x) {
      return Math.sin(x * (Math.PI / 2));
   }
}
