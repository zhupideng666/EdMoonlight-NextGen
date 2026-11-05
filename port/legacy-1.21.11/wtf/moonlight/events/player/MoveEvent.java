package wtf.moonlight.events.player;

import com.cubk.impl.CancellableEvent;

public class MoveEvent extends CancellableEvent {
   public double x;
   public double y;
   public double z;

   public double getX() {
      return this.x;
   }

   public double getY() {
      return this.y;
   }

   public double getZ() {
      return this.z;
   }

   public void setX(double x) {
      this.x = x;
   }

   public void setY(double y) {
      this.y = y;
   }

   public void setZ(double z) {
      this.z = z;
   }

   public MoveEvent(double x, double y, double z) {
      this.x = x;
      this.y = y;
      this.z = z;
   }
}
