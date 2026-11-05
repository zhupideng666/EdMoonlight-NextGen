package ingameime;

public class InputContext {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected InputContext(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(InputContext obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(InputContext obj) {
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
            IngameIMEJNI.delete_InputContext(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public static String getVersion() {
      return IngameIMEJNI.InputContext_Version_get();
   }

   public InputMode getInputMode() {
      return InputMode.swigToEnum(IngameIMEJNI.InputContext_getInputMode(this.swigCPtr, this));
   }

   public void setPreEditRect(PreEditRect rect) {
      IngameIMEJNI.InputContext_setPreEditRect(this.swigCPtr, this, PreEditRect.getCPtr(rect), rect);
   }

   public PreEditRect getPreEditRect() {
      return new PreEditRect(IngameIMEJNI.InputContext_getPreEditRect(this.swigCPtr, this), true);
   }

   public void setActivated(boolean activated) {
      IngameIMEJNI.InputContext_setActivated(this.swigCPtr, this, activated);
   }

   public boolean getActivated() {
      return IngameIMEJNI.InputContext_getActivated(this.swigCPtr, this);
   }

   public PreEditCallback setCallback(PreEditCallback callback) {
      return new PreEditCallback(IngameIMEJNI.InputContext_setCallback__SWIG_0(this.swigCPtr, this, PreEditCallback.getCPtr(callback), callback), true);
   }

   public CommitCallback setCallback(CommitCallback callback) {
      return new CommitCallback(IngameIMEJNI.InputContext_setCallback__SWIG_1(this.swigCPtr, this, CommitCallback.getCPtr(callback), callback), true);
   }

   public CandidateListCallback setCallback(CandidateListCallback callback) {
      return new CandidateListCallback(
         IngameIMEJNI.InputContext_setCallback__SWIG_2(this.swigCPtr, this, CandidateListCallback.getCPtr(callback), callback), true
      );
   }

   public InputModeCallback setCallback(InputModeCallback callback) {
      return new InputModeCallback(IngameIMEJNI.InputContext_setCallback__SWIG_3(this.swigCPtr, this, InputModeCallback.getCPtr(callback), callback), true);
   }
}
