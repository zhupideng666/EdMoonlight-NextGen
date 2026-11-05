package ingameime;

public class CommitCallbackImpl {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected CommitCallbackImpl(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(CommitCallbackImpl obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(CommitCallbackImpl obj) {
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
            IngameIMEJNI.delete_CommitCallbackImpl(this.swigCPtr);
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
      IngameIMEJNI.CommitCallbackImpl_change_ownership(this, this.swigCPtr, false);
   }

   public void swigTakeOwnership() {
      this.swigCMemOwn = true;
      IngameIMEJNI.CommitCallbackImpl_change_ownership(this, this.swigCPtr, true);
   }

   protected void call(String arg0) {
      IngameIMEJNI.CommitCallbackImpl_call(this.swigCPtr, this, arg0);
   }

   public CommitCallbackImpl() {
      this(IngameIMEJNI.new_CommitCallbackImpl(), true);
      IngameIMEJNI.CommitCallbackImpl_director_connect(this, this.swigCPtr, true, true);
   }
}
