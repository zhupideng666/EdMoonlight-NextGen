package ingameime;

public class CandidateListContext {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected CandidateListContext(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(CandidateListContext obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(CandidateListContext obj) {
      long ptr = 0L;
      if (obj != null) {
         if (!obj.swigCMemOwn) {
            throw new RuntimeException("Cannot release ownership as memory is not owned");
         }

         ptr = obj.swigCPtr;
         obj.swigCMemOwn = false;
         obj.delete();
      }

      return ptr;
   }

   @Override
   protected void finalize() {
      this.delete();
   }

   public synchronized void delete() {
      if (this.swigCPtr != 0L) {
         if (this.swigCMemOwn) {
            this.swigCMemOwn = false;
            IngameIMEJNI.delete_CandidateListContext(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public int getSelection() {
      return IngameIMEJNI.CandidateListContext_selection_get(this.swigCPtr, this);
   }

   public string_list getCandidates() {
      long cPtr = IngameIMEJNI.CandidateListContext_candidates_get(this.swigCPtr, this);
      return cPtr == 0L ? null : new string_list(cPtr, false);
   }
}
