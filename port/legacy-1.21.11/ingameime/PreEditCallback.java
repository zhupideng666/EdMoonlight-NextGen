package ingameime;

public class PreEditCallback {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected PreEditCallback(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(PreEditCallback obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(PreEditCallback obj) {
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
            IngameIMEJNI.delete_PreEditCallback(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public void call(CompositionState arg0, PreEditContext arg1) {
      IngameIMEJNI.PreEditCallback_call(this.swigCPtr, this, arg0.swigValue(), PreEditContext.getCPtr(arg1), arg1);
   }

   public PreEditCallback(PreEditCallbackImpl in) {
      this(IngameIMEJNI.new_PreEditCallback(PreEditCallbackImpl.getCPtr(in), in), true);
   }
}
