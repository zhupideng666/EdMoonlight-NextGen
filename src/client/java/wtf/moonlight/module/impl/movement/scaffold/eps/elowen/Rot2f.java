package wtf.moonlight.module.impl.movement.scaffold.eps.elowen;

/** Mutable yaw/pitch pair (eps {@code com.github.epsilon.utils.rotation.Rot2f}, elowen {@code h_0}). */
public final class Rot2f {
   private float yaw;
   private float pitch;

   public Rot2f(float yaw, float pitch) {
      this.yaw = yaw;
      this.pitch = pitch;
   }

   public float getYaw() {
      return this.yaw;
   }

   public float getPitch() {
      return this.pitch;
   }

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }

   public void setPitch(float pitch) {
      this.pitch = pitch;
   }

   public void set(float yaw, float pitch) {
      this.yaw = yaw;
      this.pitch = pitch;
   }
}
