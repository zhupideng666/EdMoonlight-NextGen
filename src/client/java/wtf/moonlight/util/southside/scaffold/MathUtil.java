package wtf.moonlight.util.southside.scaffold;

import java.security.SecureRandom;

/** Southside MathUtil.getRandomInRange(double, double)。 */
public class MathUtil {
   public static double getRandomInRange(double min, double max) {
      SecureRandom random = new SecureRandom();
      return min == max ? min : random.nextDouble() * (max - min) + min;
   }
}
