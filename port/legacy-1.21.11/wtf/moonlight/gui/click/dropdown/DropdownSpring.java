// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown;



/**
 * 展开/收起用的轻阻尼弹簧（0..1）。按真实时间推进，同一帧内多次读取不会重复推进；
 * 中途反向时保留速度，比按时间倒放的缓动更自然。ζ≈0.9 几乎不过冲，只是收尾更柔和。
 */
public final class DropdownSpring {
   private final float omega;
   private final float zeta;
   private float value;
   private float velocity;
   private float target;
   private long lastNanos;

   public DropdownSpring(float omega, float zeta, boolean initial) {
      this.omega = omega;
      this.zeta = zeta;
      this.value = initial ? 1.0F : 0.0F;
      this.target = this.value;
   }

   public void setTarget(boolean open) {
      this.target = open ? 1.0F : 0.0F;
   }

   public float get() {
      long now = System.nanoTime();
      float dt = this.lastNanos == 0L ? 0.0F : Math.min(0.05F, (now - this.lastNanos) / 1.0E9F);
      this.lastNanos = now;
      if (dt > 0.0F && (Math.abs(this.value - this.target) > 1.0E-4F || Math.abs(this.velocity) > 1.0E-4F)) {
         // 半隐式欧拉，按 4ms 子步推进，低帧率下也稳定
         int steps = Math.max(1, (int)Math.ceil(dt / 0.004F));
         float h = dt / steps;
         for (int i = 0; i < steps; i++) {
            float accel = -2.0F * this.zeta * this.omega * this.velocity - this.omega * this.omega * (this.value - this.target);
            this.velocity += accel * h;
            this.value += this.velocity * h;
         }

         if (Math.abs(this.value - this.target) < 1.0E-3F && Math.abs(this.velocity) < 1.0E-2F) {
            this.value = this.target;
            this.velocity = 0.0F;
         }
      }

      return Math.max(0.0F, Math.min(1.02F, this.value));
   }

   /** 直接跳到 value（速度清零），用于在新位置重新开始动画。 */
   public void reset(float value) {
      this.value = value;
      this.velocity = 0.0F;
      this.lastNanos = 0L;
   }

   public float getTarget() {
      return this.target;
   }
}
