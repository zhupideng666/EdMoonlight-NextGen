package ingameime;

public class CommitCallback {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected CommitCallback(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(CommitCallback obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(CommitCallback obj) {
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
            IngameIMEJNI.delete_CommitCallback(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public void call(String arg0) {
      IngameIMEJNI.CommitCallback_call(this.swigCPtr, this, arg0);
   }

   public CommitCallback(CommitCallbackImpl in) {
      this(IngameIMEJNI.new_CommitCallback(CommitCallbackImpl.getCPtr(in), in), true);
   }
}
