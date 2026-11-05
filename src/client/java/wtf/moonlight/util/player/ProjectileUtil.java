package wtf.moonlight.util.player;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.misc.InstanceAccess;

public class ProjectileUtil implements InstanceAccess {
   public static ProjectileUtil.ProjectileHit predict(double posX, double posY, double posZ, double motionX, double motionY, double motionZ,
      double motionSlowdown, double size, double gravity, boolean draw) {
      HitResult landingPosition = null;
      boolean hasLanded = false;
      boolean hitEntity = false;
      while (!hasLanded && posY > mc.level.getMinY() - 4.0) {
         Vec3 posBefore = new Vec3(posX, posY, posZ);
         Vec3 posAfter = new Vec3(posX + motionX, posY + motionY, posZ + motionZ);
         BlockHitResult blockHit = mc.level.clip(new ClipContext(posBefore, posAfter, ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, mc.player));
         if (blockHit.getType() == HitResult.Type.BLOCK) {
            hasLanded = true;
            landingPosition = blockHit;
            posAfter = blockHit.getLocation();
         }
         AABB arrowBox = new AABB(posX - size, posY - size, posZ - size, posX + size, posY + size, posZ + size);
         for (Entity entity : mc.level.getEntitiesOfClass(Entity.class, arrowBox.expandTowards(motionX, motionY, motionZ).inflate(1.0))) {
            if (entity.isPickable() && entity != mc.player) {
               var possible = entity.getBoundingBox().inflate(size).clip(posBefore, posAfter);
               if (possible.isPresent()) {
                  hitEntity = true;
                  hasLanded = true;
                  landingPosition = new EntityHitResult(entity, possible.get());
               }
            }
         }
         posX += motionX;
         posY += motionY;
         posZ += motionZ;
         if (mc.level.getFluidState(BlockPos.containing(posX, posY, posZ)).is(net.minecraft.tags.FluidTags.WATER)) {
            motionX *= 0.6;
            motionY *= 0.6;
            motionZ *= 0.6;
         } else {
            motionX *= motionSlowdown;
            motionY *= motionSlowdown;
            motionZ *= motionSlowdown;
         }
         motionY -= gravity;
      }
      return new ProjectileUtil.ProjectileHit(posX, posY, posZ, hitEntity, hasLanded, landingPosition);
   }

   public static class EnderPearlPredictor {
      public double predictX;
      public double predictY;
      public double predictZ;
      public double minMotionY;
      public double maxMotionY;
      /** 出手时的眼高（主线程采样）；NaN 表示每次实时读取玩家眼高。 */
      private final float eyeHeight;

      public EnderPearlPredictor(double predictX, double predictY, double predictZ, double minMotionY, double maxMotionY) {
         this(predictX, predictY, predictZ, minMotionY, maxMotionY, Float.NaN);
      }

      public EnderPearlPredictor(double predictX, double predictY, double predictZ, double minMotionY, double maxMotionY, float eyeHeight) {
         this.predictX = predictX;
         this.predictY = predictY;
         this.predictZ = predictZ;
         this.minMotionY = minMotionY;
         this.maxMotionY = maxMotionY;
         this.eyeHeight = eyeHeight;
      }

      public double assessRotation(Vector2f rotation) {
         double mul = 1.0;
         int cnt = 0;
         for (double rate = 0.0; rate <= 1.0; rate += 0.3333) {
            for (int yaw = -1; yaw <= 1; yaw++) {
               for (int pitch = -1; pitch <= 1; pitch++) {
                  mul *= this.assessSingleRotation(new Vector2f(rotation.x + yaw * 0.5F, rotation.y + pitch * 0.5F), MathUtil.interpolate(this.minMotionY, this.maxMotionY, rate));
                  cnt++;
               }
            }
            if (this.minMotionY == this.maxMotionY) break;
         }
         return Math.pow(mul, 1.0 / cnt);
      }

      private double assessSingleRotation(Vector2f rotation, double motionYOffset) {
         rotation.y = Mth.clamp(rotation.y, -90.0F, 90.0F);
         double posX = this.predictX - Mth.cos(rotation.x / 180.0F * (float)Math.PI) * 0.16F;
         double posY = this.predictY + (Float.isNaN(this.eyeHeight) ? InstanceAccess.mc.player.getEyeHeight() : this.eyeHeight) - 0.1F;
         // 与 EntityThrowable 构造一致：出手点 Z 偏移用 yaw（原代码误用 pitch）
         double posZ = this.predictZ - Mth.sin(rotation.x / 180.0F * (float)Math.PI) * 0.16F;
         double motionX = -Mth.sin(rotation.x / 180.0F * (float)Math.PI) * Mth.cos(rotation.y / 180.0F * (float)Math.PI) * 0.4;
         double motionY = -Mth.sin(rotation.y / 180.0F * (float)Math.PI) * 0.4;
         double motionZ = Mth.cos(rotation.x / 180.0F * (float)Math.PI) * Mth.cos(rotation.y / 180.0F * (float)Math.PI) * 0.4;
         float distance = (float)Math.sqrt(motionX * motionX + motionY * motionY + motionZ * motionZ);
         motionX = motionX / distance * 1.5;
         motionY = motionY / distance * 1.5 + motionYOffset;
         motionZ = motionZ / distance * 1.5;
         ProjectileUtil.ProjectileHit projectileHit;
         try {
            projectileHit = ProjectileUtil.predict(posX, posY, posZ, motionX, motionY, motionZ, 0.99F, 0.25, 0.03F, false);
         } catch (RuntimeException e) {
            // 在后台线程读世界时可能撞上主线程修改实体/区块列表（CME 等）：该方向按无效处理，不让整次搜索失败
            return 0.05;
         }
         if (!projectileHit.hasLanded || !(projectileHit.landingPosition instanceof BlockHitResult blockHit)) return 0.05;
         Direction facing = blockHit.getDirection();
         BlockPos landPos = blockHit.getBlockPos().relative(facing);
         return (facing != Direction.UP && facing != Direction.DOWN ? this.assessSideBlockPos(landPos, facing) : this.assessPlainBlockPos(landPos))
            * this.distanceFunction(new Vec3(this.predictX, this.predictY, this.predictZ).distanceTo(new Vec3(projectileHit.posX, projectileHit.posY, projectileHit.posZ)));
      }

      private double assessPlainBlockPos(BlockPos pos) {
         double mul = Math.pow(this.assessSingleBlockPos(pos), 2.0) * this.assessSingleBlockPos(pos.east()) * this.assessSingleBlockPos(pos.west())
            * this.assessSingleBlockPos(pos.south()) * this.assessSingleBlockPos(pos.north());
         return Math.pow(mul, 0.16666666666666666);
      }

      private double assessSideBlockPos(BlockPos pos, Direction facing) {
         double mul = Math.pow(this.assessSingleBlockPos(pos), 2.0) * this.assessSingleBlockPos(pos.east()) * this.assessSingleBlockPos(pos.relative(facing));
         return Math.pow(mul, 0.3333333333333333);
      }

      private double assessSingleBlockPos(BlockPos pos) {
         for (int y = 0; y >= -5; y--) {
            BlockState state = InstanceAccess.mc.level.getBlockState(pos.above(y));
            if (state.isSolidRender()) return y == 0 ? 0.4 : 1.0;
         }
         return 0.05;
      }

      private double distanceFunction(double d) {
         d /= 1000.0;
         return (d + 3.0) / (d + 2.0) / 1.5;
      }
   }

   public record ProjectileHit(double posX, double posY, double posZ, boolean hitEntity, boolean hasLanded, HitResult landingPosition) {
      @Override
      public boolean equals(Object obj) {
         if (this == obj) return true;
         if (obj == null || this.getClass() != obj.getClass()) return false;
         ProjectileUtil.ProjectileHit that = (ProjectileUtil.ProjectileHit)obj;
         return Double.compare(that.posX, this.posX) == 0 && Double.compare(that.posY, this.posY) == 0 && Double.compare(that.posZ, this.posZ) == 0
            && this.hitEntity == that.hitEntity && this.hasLanded == that.hasLanded && Objects.equals(this.landingPosition, that.landingPosition);
      }

      @Override
      public String toString() {
         return "ProjectileHit{posX=" + this.posX + ", posY=" + this.posY + ", posZ=" + this.posZ + ", hitEntity=" + this.hitEntity
            + ", hasLanded=" + this.hasLanded + ", landingPosition=" + this.landingPosition + "}";
      }
   }
}
