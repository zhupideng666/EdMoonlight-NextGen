package ingameime;

public class PreEditContext {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected PreEditContext(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(PreEditContext obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(PreEditContext obj) {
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
            IngameIMEJNI.delete_PreEditContext(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public int getSelStart() {
      return IngameIMEJNI.PreEditContext_selStart_get(this.swigCPtr, this);
   }

   public int getSelEnd() {
      return IngameIMEJNI.PreEditContext_selEnd_get(this.swigCPtr, this);
   }

   public String getContent() {
      return IngameIMEJNI.PreEditContext_content_get(this.swigCPtr, this);
   }
}
