package ingameime;

public final class API {
   public static final API TextServiceFramework = new API("TextServiceFramework");
   public static final API Imm32 = new API("Imm32");
   private static API[] swigValues = new API[]{TextServiceFramework, Imm32};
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

   public static API swigToEnum(int swigValue) {
      if (swigValue < swigValues.length && swigValue >= 0 && swigValues[swigValue].swigValue == swigValue) {
         return swigValues[swigValue];
      } else {
         for (int i = 0; i < swigValues.length; i++) {
            if (swigValues[i].swigValue == swigValue) {
               return swigValues[i];
            }
         }

         throw new IllegalArgumentException("No enum " + API.class + " with value " + swigValue);
      }
   }

   private API(String swigName) {
      this.swigName = swigName;
      this.swigValue = swigNext++;
   }

   private API(String swigName, int swigValue) {
      this.swigName = swigName;
      this.swigValue = swigValue;
      swigNext = swigValue + 1;
   }

   private API(String swigName, API swigEnum) {
      this.swigName = swigName;
      this.swigValue = swigEnum.swigValue;
      swigNext = this.swigValue + 1;
   }
}
