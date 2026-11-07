package wtf.moonlight.events.player;

import com.cubk.impl.CancellableEvent;

public final class MotionEvent extends CancellableEvent {
   public double x;
   public double y;
   public double z;
   public float yaw;
   public float pitch;
   public boolean onGround;
   public MotionEvent.State state;
   /** 不为 null 时覆盖这次发给服务器的疾跑 / 潜行状态（Lua 脚本 onPreMotion 改了 isSprinting / isSneaking）。 */
   public Boolean sprinting;
   public Boolean sneaking;

   public MotionEvent(MotionEvent.State state) {
      this.state = state;
   }

   public boolean isPre() {
      return this.state.equals(MotionEvent.State.PRE);
   }

   public boolean isPost() {
      return this.state.equals(MotionEvent.State.POST);
   }

   public double getX() {
      return this.x;
   }

   public double getY() {
      return this.y;
   }

   public double getZ() {
      return this.z;
   }

   public float getYaw() {
      return this.yaw;
   }

   public float getPitch() {
      return this.pitch;
   }

   public boolean isOnGround() {
      return this.onGround;
   }

   public MotionEvent.State getState() {
      return this.state;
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

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }

   public void setPitch(float pitch) {
      this.pitch = pitch;
   }

   public void setOnGround(boolean onGround) {
      this.onGround = onGround;
   }

   public void setState(MotionEvent.State state) {
      this.state = state;
   }

   public MotionEvent(double x, double y, double z, float yaw, float pitch, boolean onGround, MotionEvent.State state) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.yaw = yaw;
      this.pitch = pitch;
      this.onGround = onGround;
      this.state = state;
   }

   public static enum State {
      PRE,
      POST;
   }
}
