package ingameime;

public class CandidateListCallbackImpl {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected CandidateListCallbackImpl(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(CandidateListCallbackImpl obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(CandidateListCallbackImpl obj) {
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
            IngameIMEJNI.delete_CandidateListCallbackImpl(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   protected void swigDirectorDisconnect() {
      this.swigCMemOwn = false;
      this.delete();
   }

   public void swigReleaseOwnership() {
      this.swigCMemOwn = false;
      IngameIMEJNI.CandidateListCallbackImpl_change_ownership(this, this.swigCPtr, false);
   }

   public void swigTakeOwnership() {
      this.swigCMemOwn = true;
      IngameIMEJNI.CandidateListCallbackImpl_change_ownership(this, this.swigCPtr, true);
   }

   protected void call(CandidateListState arg0, CandidateListContext arg1) {
      IngameIMEJNI.CandidateListCallbackImpl_call(this.swigCPtr, this, arg0.swigValue(), CandidateListContext.getCPtr(arg1), arg1);
   }

   public CandidateListCallbackImpl() {
      this(IngameIMEJNI.new_CandidateListCallbackImpl(), true);
      IngameIMEJNI.CandidateListCallbackImpl_director_connect(this, this.swigCPtr, true, true);
   }
}
