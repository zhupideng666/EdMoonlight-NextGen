package ingameime;

public final class InputMode {
   public static final InputMode AlphaNumeric = new InputMode("AlphaNumeric");
   public static final InputMode Native = new InputMode("Native");
   private static InputMode[] swigValues = new InputMode[]{AlphaNumeric, Native};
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

   public static InputMode swigToEnum(int swigValue) {
      if (swigValue < swigValues.length && swigValue >= 0 && swigValues[swigValue].swigValue == swigValue) {
         return swigValues[swigValue];
      } else {
         for (int i = 0; i < swigValues.length; i++) {
            if (swigValues[i].swigValue == swigValue) {
               return swigValues[i];
            }
         }

         throw new IllegalArgumentException("No enum " + InputMode.class + " with value " + swigValue);
      }
   }

   private InputMode(String swigName) {
      this.swigName = swigName;
      this.swigValue = swigNext++;
   }

   private InputMode(String swigName, int swigValue) {
      this.swigName = swigName;
      this.swigValue = swigValue;
      swigNext = swigValue + 1;
   }

   private InputMode(String swigName, InputMode swigEnum) {
      this.swigName = swigName;
      this.swigValue = swigEnum.swigValue;
      swigNext = this.swigValue + 1;
   }
}
