package wtf.moonlight.util.southside;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * 移植自 OpenSSNG dev.southside.utils.raytrace.ClientRayTraceUtil（1.21 Yarn -> 1.8.9 MCP）。
 * 仅移植 Scaffold 用到的部分：updateEyePos / getFacedBlock / didHitBlockFace / isIgnoredBlock。
 * 核心为 DDA 步进 raytrace（原版作者注释：高版本自带 raytrace 返回有问题，故手写）。
 */
public final class ClientRayTraceUtil implements InstanceAccess {
   private static final double EPSILON = 1.0E-7D;
   public static Vec3 eyePos = null;

   public static void updateEyePos() {
      if (mc.player != null) eyePos = new Vec3(mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(), mc.player.getZ());
   }

   public static boolean didHitBlockFace(float yaw, float pitch, BlockPos targetPos, Direction expectedFace, boolean strict) {
      if (mc.player == null || expectedFace == null) return false;
      BlockHitResult result = getFacedBlock(yaw, pitch);
      return result != null && targetPos.equals(result.getBlockPos()) && (expectedFace == result.getDirection() || !strict);
   }

   private static Vec3 getVectorForRotation(float pitch, float yaw) {
      float f = Mth.cos(-yaw * 0.017453292F - (float)Math.PI);
      float f1 = Mth.sin(-yaw * 0.017453292F - (float)Math.PI);
      float f2 = -Mth.cos(-pitch * 0.017453292F);
      float f3 = Mth.sin(-pitch * 0.017453292F);
      return new Vec3(f1 * f2, f3, f * f2);
   }

   private static Vec3 centerPos(BlockPos pos) {
      return Vec3.atCenterOf(pos);
   }

   public static BlockHitResult getFacedBlock(float yaw, float pitch) {
      if (mc.player == null || mc.level == null || eyePos == null || yaw == 0.0F && pitch == 0.0F) return null;
      double reachDistance = mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE);
      Vec3 startPos = eyePos;
      Vec3 direction = getVectorForRotation(pitch, yaw);
      Vec3 endPos = startPos.add(direction.scale(reachDistance));
      if (direction.x == 0.0) direction = new Vec3(EPSILON, direction.y, direction.z);
      if (direction.y == 0.0) direction = new Vec3(direction.x, EPSILON, direction.z);
      if (direction.z == 0.0) direction = new Vec3(direction.x, direction.y, EPSILON);
      BlockPos.MutableBlockPos currentPos = BlockPos.containing(startPos).mutable();
      int stepX = (int)Math.signum(direction.x);
      int stepY = (int)Math.signum(direction.y);
      int stepZ = (int)Math.signum(direction.z);
      double nextBoundaryX = stepX > 0 ? currentPos.getX() + 1 : currentPos.getX();
      double nextBoundaryY = stepY > 0 ? currentPos.getY() + 1 : currentPos.getY();
      double nextBoundaryZ = stepZ > 0 ? currentPos.getZ() + 1 : currentPos.getZ();
      double tMaxX = (nextBoundaryX - startPos.x) / direction.x;
      double tMaxY = (nextBoundaryY - startPos.y) / direction.y;
      double tMaxZ = (nextBoundaryZ - startPos.z) / direction.z;
      double tDeltaX = stepX / direction.x;
      double tDeltaY = stepY / direction.y;
      double tDeltaZ = stepZ / direction.z;
      while (startPos.distanceTo(centerPos(currentPos)) <= reachDistance) {
         BlockState state = mc.level.getBlockState(currentPos);
         if (!state.isAir() && !isIgnoredBlock(state)) {
            AABB box;
            if (state.is(Blocks.WATER)) {
               // ASSUMPTION: 1.21 原版对静止水按 fullCube 处理；此处等价补一个整格箱
               box = new AABB(currentPos);
            } else {
               // ASSUMPTION: 1.21 遍历 VoxelShape 全部子箱；此处用 shape.bounds 的单一碰撞箱等价近似
               var shape = state.getCollisionShape(mc.level, currentPos);
               box = shape.isEmpty() ? null : shape.bounds().move(currentPos);
            }
            if (box != null) {
               var intercept = box.clip(startPos, endPos);
               if (intercept.isPresent()) {
                  Vec3 hitVec = intercept.get();
                  return new BlockHitResult(hitVec, getHitFaceFromBox(hitVec, box), currentPos, false);
               }
            }
         }
         if (tMaxX < tMaxY) {
            if (tMaxX < tMaxZ) {
               currentPos.move(stepX, 0, 0);
               tMaxX += tDeltaX;
            } else {
               currentPos.move(0, 0, stepZ);
               tMaxZ += tDeltaZ;
            }
         } else if (tMaxY < tMaxZ) {
            currentPos.move(0, stepY, 0);
            tMaxY += tDeltaY;
         } else {
            currentPos.move(0, 0, stepZ);
            tMaxZ += tDeltaZ;
         }
      }
      return null;
   }

   public static boolean isIgnoredBlock(BlockState state) {
      Block block = state.getBlock();
      // 1.21: PlantBlock / SnowBlock / AirBlock / ShortPlantBlock / FluidBlock
      return block instanceof BushBlock || block instanceof SnowLayerBlock || state.isAir() || !state.getFluidState().isEmpty();
   }

   private static Direction getHitFaceFromBox(Vec3 hit, AABB box) {
      if (Math.abs(hit.x - box.minX) <= EPSILON) return Direction.WEST;
      if (Math.abs(hit.x - box.maxX) <= EPSILON) return Direction.EAST;
      if (Math.abs(hit.y - box.minY) <= EPSILON) return Direction.DOWN;
      if (Math.abs(hit.y - box.maxY) <= EPSILON) return Direction.UP;
      if (Math.abs(hit.z - box.minZ) <= EPSILON) return Direction.NORTH;
      if (Math.abs(hit.z - box.maxZ) <= EPSILON) return Direction.SOUTH;
      double m = Math.abs(hit.x - box.minX);
      Direction direction = Direction.WEST;
      double dxMax = Math.abs(hit.x - box.maxX);
      if (dxMax < m) { m = dxMax; direction = Direction.EAST; }
      double dyMin = Math.abs(hit.y - box.minY);
      if (dyMin < m) { m = dyMin; direction = Direction.DOWN; }
      double dyMax = Math.abs(hit.y - box.maxY);
      if (dyMax < m) { m = dyMax; direction = Direction.UP; }
      double dzMin = Math.abs(hit.z - box.minZ);
      if (dzMin < m) { m = dzMin; direction = Direction.NORTH; }
      if (Math.abs(hit.z - box.maxZ) < m) direction = Direction.SOUTH;
      return direction;
   }
}
