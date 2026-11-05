package wtf.moonlight.util.render.animations.advanced.impl;

import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;

public class ElasticAnimation extends Animation {
   float easeAmount;
   float smooth;
   boolean reallyElastic;

   public ElasticAnimation(int ms, double endPoint, float elasticity, float smooth, boolean moreElasticity) {
      super(ms, endPoint);
      this.easeAmount = elasticity;
      this.smooth = smooth;
      this.reallyElastic = moreElasticity;
   }

   public ElasticAnimation(int ms, double endPoint, float elasticity, float smooth, boolean moreElasticity, Direction direction) {
      super(ms, endPoint, direction);
      this.easeAmount = elasticity;
      this.smooth = smooth;
      this.reallyElastic = moreElasticity;
   }

   @Override
   protected double getEquation(double x) {
      x = Math.pow(x, this.smooth);
      double elasticity = this.easeAmount * 0.1F;
      return Math.pow(2.0, -10.0 * (this.reallyElastic ? Math.sqrt(x) : x)) * Math.sin((x - elasticity / 4.0) * ((Math.PI * 2) / elasticity)) + 1.0;
   }
}
