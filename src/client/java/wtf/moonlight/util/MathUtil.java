package wtf.moonlight.util;

import java.math.BigDecimal;
import java.math.MathContext;
import java.security.SecureRandom;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.misc.InstanceAccess;

public class MathUtil {
   public static final float PI = (float) Math.PI;
   public static final float TO_DEGREES = 180.0F / (float)Math.PI;

   public static double roundToHalf(double d) {
      return Math.round(d * 2.0) / 2.0;
   }

   public static double incValue(double val, double inc) {
      double one = 1.0 / inc;
      return Math.round(val * one) / one;
   }

   public static double roundToDecimalPlace(double value, double inc) {
      double halfOfInc = inc / 2.0;
      double floored = StrictMath.floor(value / inc) * inc;
      return value >= floored + halfOfInc
         ? new BigDecimal(StrictMath.ceil(value / inc) * inc, MathContext.DECIMAL64).stripTrailingZeros().doubleValue()
         : new BigDecimal(floored, MathContext.DECIMAL64).stripTrailingZeros().doubleValue();
   }

   public static double interpolate(double old, double now, float partialTicks) {
      return old + (now - old) * partialTicks;
   }

   public static double interpolate(double oldValue, double newValue, double interpolationValue) {
      return oldValue + (newValue - oldValue) * interpolationValue;
   }

   public static float interpolate(float old, float now, float partialTicks) {
      return old + (now - old) * partialTicks;
   }

   public static Vec3 interpolate(Vec3 end, Vec3 start, float multiple) {
      return new Vec3(
         (float)interpolate(end.x, start.x, multiple),
         (float)interpolate(end.y, start.y, multiple),
         (float)interpolate(end.z, start.z, multiple)
      );
   }

   public static float partialTicks() {
      return InstanceAccess.mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
   }

   public static double interpolate(double old, double now) {
      return interpolate(old, now, partialTicks());
   }

   public static float clamp01(float value) {
      return Math.max(0.0F, Math.min(1.0F, value));
   }

   public static float clampValue(float value, float floor, float cap) {
      return value < floor ? floor : Math.min(value, cap);
   }

   public static int getRandom(int min, int max) {
      if (min == max) {
         return min;
      } else {
         if (min > max) {
            int d = min;
            min = max;
            max = d;
         }

         return ThreadLocalRandom.current().nextInt(min, max);
      }
   }

   public static double getRandom(double min, double max) {
      if (min == max) {
         return min;
      } else {
         if (min > max) {
            double d = min;
            min = max;
            max = d;
         }

         return ThreadLocalRandom.current().nextDouble(min, max);
      }
   }

   public static float nextSecureFloat(double origin, double bound) {
      if (origin == bound) {
         return (float)origin;
      } else {
         SecureRandom secureRandom = new SecureRandom();
         float difference = (float)(bound - origin);
         return (float)(origin + secureRandom.nextFloat() * difference);
      }
   }

   public static float calculateGaussianValue(float x, float sigma) {
      double PI = Math.PI;
      double output = 1.0 / Math.sqrt(2.0 * PI * (sigma * sigma));
      return (float)(output * Math.exp(-(x * x) / (2.0 * (sigma * sigma))));
   }

   public static double lerp(double pct, double start, double end) {
      return start + pct * (end - start);
   }

   public static float lerp(float min, float max, float delta) {
      return min + (max - min) * delta;
   }

   public static int nextInt(int min, int max) {
      return min != max && !(max - min <= 0.0) ? (int)(min + (max - min) * Math.random()) : min;
   }

   public static double nextDouble(double min, double max) {
      return min != max && !(max - min <= 0.0) ? min + (max - min) * Math.random() : min;
   }

   public static double interporate(double p_219803_0_, double p_219803_2_, double p_219803_4_) {
      return p_219803_2_ + p_219803_0_ * (p_219803_4_ - p_219803_2_);
   }

   public static float normalize(float value, float min, float max) {
      return (value - min) / (max - min);
   }

   public static float nextFloat(float startInclusive, float endInclusive) {
      return startInclusive != endInclusive && !(endInclusive - startInclusive <= 0.0F)
         ? (float)(startInclusive + (endInclusive - startInclusive) * Math.random())
         : startInclusive;
   }

   public static int randomizeInt(float min, float max) {
      return (int)randomizeDouble(min, max);
   }

   public static float randomizeFloat(float min, float max) {
      return (float)randomizeDouble(min, max);
   }

   public static double randomizeDouble(double min, double max) {
      return Math.random() * (max - min) + min;
   }

   public static boolean inBetween(double min, double max, double value) {
      return value >= min && value <= max;
   }

   public static double wrappedDifference(double number1, double number2) {
      return Math.min(
         Math.abs(number1 - number2), Math.min(Math.abs(number1 - 360.0) - Math.abs(number2 - 0.0), Math.abs(number2 - 360.0) - Math.abs(number1 - 0.0))
      );
   }

   public static float getAdvancedRandom(float min, float max) {
      SecureRandom random = new SecureRandom();
      long finalSeed = System.nanoTime();

      for (int i = 0; i < 3; i++) {
         long seed = (long)(Math.random() * 1.0E9);
         seed ^= seed << 13;
         seed ^= seed >>> 17;
         seed ^= seed << 15;
         finalSeed += seed;
      }

      random.setSeed(finalSeed);
      return random.nextFloat() * (max - min) + min;
   }

   public static Vec3 closestPointOnFace(AABB aabb, Direction face, double x, double y, double z) {
      double closestX;
      double closestY;
      double closestZ;
      switch (face) {
         case DOWN:
         case UP:
            closestX = Math.max(aabb.minX, Math.min(x, aabb.maxX));
            closestY = face == Direction.DOWN ? aabb.minY : aabb.maxY;
            closestZ = Math.max(aabb.minZ, Math.min(z, aabb.maxZ));
            break;
         case NORTH:
         case SOUTH:
            closestX = Math.max(aabb.minX, Math.min(x, aabb.maxX));
            closestY = Math.max(aabb.minY, Math.min(y, aabb.maxY));
            closestZ = face == Direction.NORTH ? aabb.minZ : aabb.maxZ;
            break;
         case WEST:
         case EAST:
            closestX = face == Direction.WEST ? aabb.minX : aabb.maxX;
            closestY = Math.max(aabb.minY, Math.min(y, aabb.maxY));
            closestZ = Math.max(aabb.minZ, Math.min(z, aabb.maxZ));
            break;
         default:
            throw new IllegalArgumentException("Invalid face: " + face);
      }

      return new Vec3(closestX, closestY, closestZ);
   }

   public static Vec3 closestPointOnFace(AABB aabb, Direction face, Vec3 vec) {
      return closestPointOnFace(aabb, face, vec.x, vec.y, vec.z);
   }

   public static double randomSin() {
      return Math.sin(nextDouble(0.0, Math.PI * 2));
   }
}
