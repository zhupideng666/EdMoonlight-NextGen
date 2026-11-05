package ingameime;

public final class CompositionState {
   public static final CompositionState Begin = new CompositionState("Begin");
   public static final CompositionState Update = new CompositionState("Update");
   public static final CompositionState End = new CompositionState("End");
   private static CompositionState[] swigValues = new CompositionState[]{Begin, Update, End};
   private static int swigNext = 0;
   private final int swigValue;
   private final String swigName;

   public final int swigValue() {
      return this.swigValue;
   }

   @Override
   public String toString() {
      return this.swigName;
   }

   public static CompositionState swigToEnum(int swigValue) {
      if (swigValue < swigValues.length && swigValue >= 0 && swigValues[swigValue].swigValue == swigValue) {
         return swigValues[swigValue];
      } else {
         for (int i = 0; i < swigValues.length; i++) {
            if (swigValues[i].swigValue == swigValue) {
               return swigValues[i];
            }
         }

         throw new IllegalArgumentException("No enum " + CompositionState.class + " with value " + swigValue);
      }
   }

   private CompositionState(String swigName) {
      this.swigName = swigName;
      this.swigValue = swigNext++;
   }

   private CompositionState(String swigName, int swigValue) {
      this.swigName = swigName;
      this.swigValue = swigValue;
      swigNext = swigValue + 1;
   }

   private CompositionState(String swigName, CompositionState swigEnum) {
      this.swigName = swigName;
      this.swigValue = swigEnum.swigValue;
      swigNext = this.swigValue + 1;
   }
}
