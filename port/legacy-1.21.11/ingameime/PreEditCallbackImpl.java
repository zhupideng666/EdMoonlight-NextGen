package ingameime;

public class PreEditCallbackImpl {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected PreEditCallbackImpl(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(PreEditCallbackImpl obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(PreEditCallbackImpl obj) {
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
            IngameIMEJNI.delete_PreEditCallbackImpl(this.swigCPtr);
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
      IngameIMEJNI.PreEditCallbackImpl_change_ownership(this, this.swigCPtr, false);
   }

   public void swigTakeOwnership() {
      this.swigCMemOwn = true;
      IngameIMEJNI.PreEditCallbackImpl_change_ownership(this, this.swigCPtr, true);
   }

   protected void call(CompositionState arg0, PreEditContext arg1) {
      IngameIMEJNI.PreEditCallbackImpl_call(this.swigCPtr, this, arg0.swigValue(), PreEditContext.getCPtr(arg1), arg1);
   }

   public PreEditCallbackImpl() {
      this(IngameIMEJNI.new_PreEditCallbackImpl(), true);
      IngameIMEJNI.PreEditCallbackImpl_director_connect(this, this.swigCPtr, true, true);
   }
}
