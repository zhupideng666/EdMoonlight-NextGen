package wtf.moonlight.util.southside.scaffold;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Southside dev.diona.southside.util.player.Rotation（Scaffold 用到的部分），1.12 Vec3d → 1.8.9 Vec3。 */
public class Rotation {
   public float yaw;
   public float pitch;

   public Rotation(float yaw, float pitch) {
      this.yaw = yaw;
      this.pitch = pitch;
   }

   public Rotation(Vec3 from, Vec3 to) {
      Vec3 diff = to.subtract(from);
      this.yaw = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90.0F);
      this.pitch = Mth.wrapDegrees((float)(-Math.toDegrees(Math.atan2(diff.y, Math.sqrt(diff.x * diff.x + diff.z * diff.z)))));
   }

   public float[] toArray() {
      return new float[]{this.yaw, this.pitch};
   }
}
