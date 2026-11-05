package ingameime;

public class InputModeCallback {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected InputModeCallback(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(InputModeCallback obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(InputModeCallback obj) {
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
            IngameIMEJNI.delete_InputModeCallback(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public void call(InputMode arg0) {
      IngameIMEJNI.InputModeCallback_call(this.swigCPtr, this, arg0.swigValue());
   }

   public InputModeCallback(InputModeCallbackImpl in) {
      this(IngameIMEJNI.new_InputModeCallback(InputModeCallbackImpl.getCPtr(in), in), true);
   }
}
