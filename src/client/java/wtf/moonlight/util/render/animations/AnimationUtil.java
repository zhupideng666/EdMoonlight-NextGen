package wtf.moonlight.util.render.animations;

import wtf.moonlight.util.render.RenderUtil;

public class AnimationUtil {
   public static double animate(double target, double current, double speed) {
      boolean larger = target > current;
      if (speed < 0.0) {
         speed = 0.0;
      } else if (speed > 1.0) {
         speed = 1.0;
      }

      double dif = Math.max(target, current) - Math.min(target, current);
      double factor = dif * speed;
      if (factor < 0.1) {
         factor = 0.1;
      }

      return larger ? current + factor : current - factor;
   }

   public static float calculateCompensation(float target, float current, long delta, int speed) {
      float diff = current - target;
      if (delta < 1L) {
         delta = 1L;
      }

      if (diff > speed) {
         double xD = (float)(speed * delta) / 16.0F < 0.25 ? 0.5 : (float)(speed * delta) / 16.0F;
         if ((current = current - (float)xD) < target) {
            current = target;
         }
      } else if (diff < -speed) {
         double xD = (float)(speed * delta) / 16.0F < 0.25 ? 0.5 : (float)(speed * delta) / 16.0F;
         if ((current = current + (float)xD) > target) {
            current = target;
         }
      } else {
         current = target;
      }

      return current;
   }

   public static float smooth(float current, float target, float speed) {
      long deltaTime = (long)RenderUtil.delta;
      speed = Math.abs(target - current) * speed;
      if (deltaTime < 1L) {
         deltaTime = 1L;
      }

      float difference = current - target;
      float smoothing = Math.max(speed * ((float)deltaTime / 16.0F), 0.15F);
      if (difference > speed) {
         current = Math.max(current - smoothing, target);
      } else if (difference < -speed) {
         current = Math.min(current + smoothing, target);
      } else {
         current = target;
      }

      return current;
   }

   public static float moveUD(float current, float end, float smoothSpeed, float minSpeed) {
      boolean larger = end > current;
      if (smoothSpeed < 0.0F) {
         smoothSpeed = 0.0F;
      } else if (smoothSpeed > 1.0F) {
         smoothSpeed = 1.0F;
      }

      if (minSpeed < 0.0F) {
         minSpeed = 0.0F;
      } else if (minSpeed > 1.0F) {
         minSpeed = 1.0F;
      }

      float movement = (end - current) * smoothSpeed;
      if (movement > 0.0F) {
         movement = Math.max(minSpeed, movement);
         movement = Math.min(end - current, movement);
      } else if (movement < 0.0F) {
         movement = Math.min(-minSpeed, movement);
         movement = Math.max(end - current, movement);
      }

      if (larger) {
         if (end <= current + movement) {
            return end;
         }
      } else if (end >= current + movement) {
         return end;
      }

      return current + movement;
   }
}
