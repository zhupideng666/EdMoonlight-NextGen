package wtf.moonlight.events.player;

import com.cubk.impl.Event;

/**
 * 主线程处理 S27 爆炸包、已把爆炸击退加到 thePlayer.motion 之后触发。
 * 与 VelocityEvent 分开，避免改变 Critical / Cancel 模式等现有监听者的行为。
 */
public class ExplosionVelocityEvent implements Event {
   private final double motionX;
   private final double motionY;
   private final double motionZ;

   public ExplosionVelocityEvent(double motionX, double motionY, double motionZ) {
      this.motionX = motionX;
      this.motionY = motionY;
      this.motionZ = motionZ;
   }

   public double getMotionX() {
      return this.motionX;
   }

   public double getMotionY() {
      return this.motionY;
   }

   public double getMotionZ() {
      return this.motionZ;
   }
}
