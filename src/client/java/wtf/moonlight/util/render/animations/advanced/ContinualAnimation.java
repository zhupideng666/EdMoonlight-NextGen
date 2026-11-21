package wtf.moonlight.util.render.animations.advanced;

import wtf.moonlight.util.render.animations.advanced.impl.SmoothStepAnimation;

public class ContinualAnimation {
   private float output;
   private float endpoint;
   private Animation animation = new SmoothStepAnimation(0, 0.0, Direction.BACKWARDS);

   public void animate(float destination, int ms) {
      if (!Float.isFinite(destination)) {
         destination = 0.0F;
      }

      // Keep the current point, and only restart when the destination changes.
      // Comparing output to (endpoint - destination) used to be true on every
      // frame, so the reverse animation was reset forever and the bar stayed
      // at its first-frame width.
      float current = this.getOutput();
      if (Float.compare(this.endpoint, destination) != 0) {
         this.output = current;
         this.endpoint = destination;
         this.animation = new SmoothStepAnimation(Math.max(1, ms), this.endpoint - this.output, Direction.BACKWARDS);
      }
   }

   public boolean isDone() {
      return this.output == this.endpoint || this.animation.isDone();
   }

   public float getOutput() {
      this.output = (float)(this.endpoint - this.animation.getOutput());
      return this.output;
   }

   public Animation getAnimation() {
      return this.animation;
   }
}
