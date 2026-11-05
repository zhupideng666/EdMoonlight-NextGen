package ingameime;

public class CandidateListCallback {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected CandidateListCallback(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(CandidateListCallback obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(CandidateListCallback obj) {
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
            IngameIMEJNI.delete_CandidateListCallback(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public void call(CandidateListState arg0, CandidateListContext arg1) {
      IngameIMEJNI.CandidateListCallback_call(this.swigCPtr, this, arg0.swigValue(), CandidateListContext.getCPtr(arg1), arg1);
   }

   public CandidateListCallback(CandidateListCallbackImpl in) {
      this(IngameIMEJNI.new_CandidateListCallback(CandidateListCallbackImpl.getCPtr(in), in), true);
   }
}
