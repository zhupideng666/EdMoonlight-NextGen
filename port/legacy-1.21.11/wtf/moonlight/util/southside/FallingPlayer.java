package wtf.moonlight.util.southside;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.RotationUtil;

public class FallingPlayer implements InstanceAccess {
   private double x = mc.player.getX();
   private double y = mc.player.getY();
   private double z = mc.player.getZ();
   private Vec3 motion = mc.player.getDeltaMovement();
   private Vec3 eyePos;
   private float yaw = RotationUtil.currentRotation != null ? RotationUtil.currentRotation[0] : mc.player.getYRot();
   private float strafe = mc.player.input.getMoveVector().x;
   private float forward = mc.player.input.getMoveVector().y;
   private float jumpMovementFactor;
   private float movementSpeed = (float)mc.player.getAttributeValue(Attributes.MOVEMENT_SPEED);
   private boolean onGround;

   public FallingPlayer() {
      this.onGround = mc.player.onGround();
      this.jumpMovementFactor = mc.player.isSprinting() ? 0.026F : 0.02F;
      this.eyePos = new Vec3(this.x, this.y + mc.player.getEyeHeight(), this.z);
   }

   private void calculateForTick() {
      float var1 = 0.91F;
      float var3 = 0.98F;
      this.updateVelocity(this.jumpMovementFactor, this.strafe, this.forward);
      this.x += this.motion.x;
      this.y += this.motion.y;
      this.z += this.motion.z;
      this.updateGroundState();
      this.motion = new Vec3(this.motion.x, this.motion.y - mc.player.getGravity(), this.motion.z);
      this.eyePos = new Vec3(this.x, this.y + mc.player.getEyeHeight(), this.z);
      this.motion = new Vec3(this.motion.x * var1, this.motion.y * var3, this.motion.z * var1);
   }

   private void updateGroundState() {
      Vec3 start = new Vec3(this.x, this.y, this.z);
      BlockHitResult hit = this.rayTraceHit(start, start.add(0.0, -0.2, 0.0));
      this.onGround = hit != null && hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP;
   }

   private void updateVelocity(float var1, double var2, double var4) {
      double var6 = var2 * var2 + var4 * var4;
      if (!(var6 < 1.0E-7)) {
         double var8 = Math.sqrt(var6);
         double var10 = var8 > 1.0 ? var1 / var8 : var1;
         double var12 = var2 * var10;
         double var14 = var4 * var10;
         float var16 = Mth.sin(this.yaw * (float)Math.PI / 180.0F);
         float var17 = Mth.cos(this.yaw * (float)Math.PI / 180.0F);
         this.motion = this.motion.add(var12 * var17 - var14 * var16, 0.0, var14 * var17 + var12 * var16);
      }
   }

   public void calculate(int var1) {
      for (int var2 = 0; var2 < var1; var2++) this.calculateForTick();
   }

   private BlockHitResult rayTraceHit(Vec3 var1, Vec3 var2) {
      return var1.distanceTo(var2) < 1.0E-7 ? null : mc.level.clip(new ClipContext(var1, var2, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
   }

   public double getY() { return this.y; }
   public Vec3 getEyePos() { return this.eyePos; }
}
