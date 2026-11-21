package wtf.moonlight.util.player;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import wtf.moonlight.util.misc.InstanceAccess;

public class BlockUtil implements InstanceAccess {
   private static Object cachedBlockEntityLevel;
   private static int cachedBlockEntityTick = Integer.MIN_VALUE;
   private static int cachedBlockEntityCenterX = Integer.MIN_VALUE;
   private static int cachedBlockEntityCenterZ = Integer.MIN_VALUE;
   private static int cachedBlockEntityRadius = -1;
   private static List<BlockEntity> cachedBlockEntities = List.of();

   public static boolean isReplaceable(BlockPos blockPos) {
      BlockState state = getState(blockPos);
      return state != null && state.canBeReplaced();
   }

   public static float[] getFaceRotation(Direction face, BlockPos blockPos) {
      Vec3i faceVec = face.getUnitVec3i();
      Vec3 blockFaceVec = new Vec3(faceVec.getX() * 0.5, faceVec.getY() * 0.5, faceVec.getZ() * 0.5);
      return RotationUtil.getRotations(blockFaceVec.add(Vec3.atLowerCornerOf(blockPos)).add(0.5, 0.5, 0.5));
   }

   public static Block getBlock(BlockPos blockPos) {
      return mc.level != null && blockPos != null ? mc.level.getBlockState(blockPos).getBlock() : null;
   }

   public static boolean isAirOrLiquid(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      return state.isAir() || !state.getFluidState().isEmpty();
   }

   public static BlockState getState(BlockPos blockPos) {
      return mc.level != null && blockPos != null ? mc.level.getBlockState(blockPos) : null;
   }

   public static BlockState getMaterial(BlockPos blockPos) {
      return getState(blockPos);
   }

   public static List<BlockEntity> blockEntities() {
      if (mc.level == null || mc.player == null) {
         cachedBlockEntityLevel = null;
         cachedBlockEntityTick = Integer.MIN_VALUE;
         cachedBlockEntityCenterX = Integer.MIN_VALUE;
         cachedBlockEntityCenterZ = Integer.MIN_VALUE;
         cachedBlockEntityRadius = -1;
         cachedBlockEntities = List.of();
         return cachedBlockEntities;
      }

      int tick = mc.player.tickCount;
      int centerX = mc.player.getBlockX() >> 4;
      int centerZ = mc.player.getBlockZ() >> 4;
      int radius = mc.options.getEffectiveRenderDistance();
      if (cachedBlockEntityLevel == mc.level
         && cachedBlockEntityTick == tick
         && cachedBlockEntityCenterX == centerX
         && cachedBlockEntityCenterZ == centerZ
         && cachedBlockEntityRadius == radius) {
         return cachedBlockEntities;
      }

      List<BlockEntity> result = new java.util.ArrayList<>();
      for (int x = centerX - radius; x <= centerX + radius; x++) {
         for (int z = centerZ - radius; z <= centerZ + radius; z++) {
            var chunk = mc.level.getChunkSource().getChunk(x, z, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
            if (chunk != null) result.addAll(chunk.getBlockEntities().values());
         }
      }

      cachedBlockEntityLevel = mc.level;
      cachedBlockEntityTick = tick;
      cachedBlockEntityCenterX = centerX;
      cachedBlockEntityCenterZ = centerZ;
      cachedBlockEntityRadius = radius;
      cachedBlockEntities = List.copyOf(result);
      return cachedBlockEntities;
   }

   public static double getClutchPriority(BlockPos blockPos) {
      return getCenterDistance(blockPos) + Math.abs(Mth.wrapDegrees(getCenterRotation(blockPos)[0] - mc.player.getYRot())) / 130.0;
   }

   public static double getCenterDistance(BlockPos blockPos) {
      return Math.sqrt(mc.player.distanceToSqr(new Vec3(blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5)));
   }

   public static float[] getCenterRotation(BlockPos blockPos) {
      return RotationUtil.getRotations(blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5);
   }

   public static Direction getHorizontalFacingEnum(BlockPos blockPos, double x, double z) {
      double dx = x - (blockPos.getX() + 0.5);
      double dz = z - (blockPos.getZ() + 0.5);
      if (dx > 0.0) {
         if (dz > dx) return Direction.SOUTH;
         return -dz > dx ? Direction.NORTH : Direction.EAST;
      } else if (dz > -dx) {
         return Direction.SOUTH;
      } else {
         return dz < dx ? Direction.NORTH : Direction.WEST;
      }
   }
}
