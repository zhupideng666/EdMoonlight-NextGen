package wtf.moonlight.util.southside.scaffold;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.misc.InstanceAccess;

/** Southside dev.diona.southside.util.player.FallingPlayer，1:1 移植到 1.8.9。 */
public class FallingPlayer implements InstanceAccess {
   private double x;
   private double y;
   private double z;
   private double motionX;
   private double motionY;
   private double motionZ;
   private float yaw;
   private float strafe;
   private float forward;
   private float jumpMovementFactor;

   public FallingPlayer(double x, double y, double z, double motionX, double motionY, double motionZ, float yaw, float strafe, float forward, float jumpMovementFactor) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.motionX = motionX;
      this.motionY = motionY;
      this.motionZ = motionZ;
      this.yaw = yaw;
      this.strafe = strafe;
      this.forward = forward;
      this.jumpMovementFactor = jumpMovementFactor;
   }

   public FallingPlayer(Player player) {
      this(player.getX(), player.getY(), player.getZ(), player.getDeltaMovement().x, player.getDeltaMovement().y, player.getDeltaMovement().z,
         player.getYRot(), player.xxa, player.zza, player.isSprinting() ? 0.026F : 0.02F);
   }

   private void calculateForTick() {
      float sr = this.strafe * 0.98F;
      float fw = this.forward * 0.98F;
      float v = sr * sr + fw * fw;
      if (v >= 1.0E-4F) {
         v = Mth.sqrt(v);
         if (v < 1.0F) v = 1.0F;
         float fixedJumpFactor = this.jumpMovementFactor;
         if (mc.player.isSprinting()) fixedJumpFactor *= 1.3F;
         v = fixedJumpFactor / v;
         sr *= v;
         fw *= v;
         float f1 = Mth.sin(this.yaw * (float)Math.PI / 180.0F);
         float f2 = Mth.cos(this.yaw * (float)Math.PI / 180.0F);
         this.motionX += sr * f2 - fw * f1;
         this.motionZ += fw * f2 + sr * f1;
      }
      this.motionY -= mc.player.getGravity();
      this.motionY *= 0.98F;
      this.x += this.motionX;
      this.y += this.motionY;
      this.z += this.motionZ;
      this.motionX *= 0.91;
      this.motionZ *= 0.91;
   }

   public void calculate(int ticks) {
      for (int i = 0; i < ticks; i++) this.calculateForTick();
   }

   public BlockPos findCollision(int ticks) {
      for (int i = 0; i < ticks; i++) {
         Vec3 start = new Vec3(this.x, this.y, this.z);
         this.calculateForTick();
         Vec3 end = new Vec3(this.x, this.y, this.z);
         float w = mc.player.getBbWidth() / 2.0F;
         BlockPos hit;
         if ((hit = this.rayTrace(start, end)) != null) return hit;
         if ((hit = this.rayTrace(start.add(w, 0.0, w), end)) != null) return hit;
         if ((hit = this.rayTrace(start.add(-w, 0.0, w), end)) != null) return hit;
         if ((hit = this.rayTrace(start.add(w, 0.0, -w), end)) != null) return hit;
         if ((hit = this.rayTrace(start.add(-w, 0.0, -w), end)) != null) return hit;
         if ((hit = this.rayTrace(start.add(w, 0.0, w / 2.0F), end)) != null) return hit;
         if ((hit = this.rayTrace(start.add(-w, 0.0, w / 2.0F), end)) != null) return hit;
         if ((hit = this.rayTrace(start.add(w / 2.0F, 0.0, w), end)) != null) return hit;
         if ((hit = this.rayTrace(start.add(w / 2.0F, 0.0, -w), end)) != null) return hit;
      }
      return null;
   }

   private BlockPos rayTrace(Vec3 start, Vec3 end) {
      BlockHitResult result = mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
      return result.getType() == HitResult.Type.BLOCK && result.getDirection() == Direction.UP ? result.getBlockPos() : null;
   }

   public double getX() { return this.x; }
   public double getY() { return this.y; }
   public double getZ() { return this.z; }
   public double getMotionX() { return this.motionX; }
   public double getMotionY() { return this.motionY; }
   public double getMotionZ() { return this.motionZ; }
   public float getYaw() { return this.yaw; }
   public float getStrafe() { return this.strafe; }
   public float getForward() { return this.forward; }
   public float getJumpMovementFactor() { return this.jumpMovementFactor; }
}
