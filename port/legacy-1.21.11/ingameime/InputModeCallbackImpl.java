package ingameime;

public class InputModeCallbackImpl {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected InputModeCallbackImpl(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(InputModeCallbackImpl obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(InputModeCallbackImpl obj) {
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
            IngameIMEJNI.delete_InputModeCallbackImpl(this.swigCPtr);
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
      IngameIMEJNI.InputModeCallbackImpl_change_ownership(this, this.swigCPtr, false);
   }

   public void swigTakeOwnership() {
      this.swigCMemOwn = true;
      IngameIMEJNI.InputModeCallbackImpl_change_ownership(this, this.swigCPtr, true);
   }

   protected void call(InputMode arg0) {
      IngameIMEJNI.InputModeCallbackImpl_call(this.swigCPtr, this, arg0.swigValue());
   }

   public InputModeCallbackImpl() {
      this(IngameIMEJNI.new_InputModeCallbackImpl(), true);
      IngameIMEJNI.InputModeCallbackImpl_director_connect(this, this.swigCPtr, true, true);
   }
}
