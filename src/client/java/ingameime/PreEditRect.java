package ingameime;

public class PreEditRect {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected PreEditRect(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(PreEditRect obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(PreEditRect obj) {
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
            IngameIMEJNI.delete_PreEditRect(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public void setX(int value) {
      IngameIMEJNI.PreEditRect_x_set(this.swigCPtr, this, value);
   }

   public int getX() {
      return IngameIMEJNI.PreEditRect_x_get(this.swigCPtr, this);
   }

   public void setY(int value) {
      IngameIMEJNI.PreEditRect_y_set(this.swigCPtr, this, value);
   }

   public int getY() {
      return IngameIMEJNI.PreEditRect_y_get(this.swigCPtr, this);
   }

   public void setWidth(int value) {
      IngameIMEJNI.PreEditRect_width_set(this.swigCPtr, this, value);
   }

   public int getWidth() {
      return IngameIMEJNI.PreEditRect_width_get(this.swigCPtr, this);
   }

   public void setHeight(int value) {
      IngameIMEJNI.PreEditRect_height_set(this.swigCPtr, this, value);
   }

   public int getHeight() {
      return IngameIMEJNI.PreEditRect_height_get(this.swigCPtr, this);
   }

   public PreEditRect() {
      this(IngameIMEJNI.new_PreEditRect(), true);
   }
}
