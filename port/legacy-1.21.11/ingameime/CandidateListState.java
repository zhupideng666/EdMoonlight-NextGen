package ingameime;

public final class CandidateListState {
   public static final CandidateListState Begin = new CandidateListState("Begin");
   public static final CandidateListState Update = new CandidateListState("Update");
   public static final CandidateListState End = new CandidateListState("End");
   private static CandidateListState[] swigValues = new CandidateListState[]{Begin, Update, End};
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

   public static CandidateListState swigToEnum(int swigValue) {
      if (swigValue < swigValues.length && swigValue >= 0 && swigValues[swigValue].swigValue == swigValue) {
         return swigValues[swigValue];
      } else {
         for (int i = 0; i < swigValues.length; i++) {
            if (swigValues[i].swigValue == swigValue) {
               return swigValues[i];
            }
         }

         throw new IllegalArgumentException("No enum " + CandidateListState.class + " with value " + swigValue);
      }
   }

   private CandidateListState(String swigName) {
      this.swigName = swigName;
      this.swigValue = swigNext++;
   }

   private CandidateListState(String swigName, int swigValue) {
      this.swigName = swigName;
      this.swigValue = swigValue;
      swigNext = swigValue + 1;
   }

   private CandidateListState(String swigName, CandidateListState swigEnum) {
      this.swigName = swigName;
      this.swigValue = swigEnum.swigValue;
      swigNext = this.swigValue + 1;
   }
}
