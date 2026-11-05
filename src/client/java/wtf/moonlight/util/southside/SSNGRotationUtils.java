package wtf.moonlight.util.southside;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.RotationUtil;

/**
 * OpenSSNG dev.southside.utils.rotation.RotationUtils 中 Scaffold 用到的方法的 1.8.9 等价实现。
 * 注意：OpenSSNG 未提供这些方法（smooth / yawDiffDirectly / normalizeYawDiff / getClosestToBlockFace）的源码，
 * 以下实现均为按语义推断的等价物，已在交付报告“未决假设”中逐条列出。
 */
public final class SSNGRotationUtils implements InstanceAccess {
   /** ASSUMPTION: OpenSSNG RotationUtils.smooth(diff, step) 源码未提供。 */
   public static float smooth(float diff, float step) {
      return diff > 0.0F ? Math.min(diff, step) : Math.max(diff, -step);
   }

   /** ASSUMPTION: OpenSSNG RotationUtils.yawDiffDirectly(a, b) 源码未提供。 */
   public static double yawDiffDirectly(float a, float b) {
      return Mth.wrapDegrees(a - b);
   }

   /** ASSUMPTION: OpenSSNG RotationUtils.normalizeYawDiff(a, b) 源码未提供。 */
   public static float normalizeYawDiff(float a, float b) {
      return Math.abs(Mth.wrapDegrees(a - b));
   }

   /** ASSUMPTION: OpenSSNG RotationUtils.getClosestToBlockFace(pos, facing, fromYaw, fromPitch) 源码未提供。 */
   public static float[] getClosestToBlockFace(BlockPos pos, Direction facing, float fromYaw, float fromPitch) {
      if (mc.player == null) return null;
      AABB box = new AABB(pos);
      float[] best = null;
      double bestDiff = Double.MAX_VALUE;
      for (int i = 0; i <= 9; i++) {
         for (int j = 0; j <= 9; j++) {
            double u = 0.05 + 0.1 * i;
            double v = 0.05 + 0.1 * j;
            Vec3 point = switch (facing) {
               case UP -> new Vec3(box.minX + u, box.maxY, box.minZ + v);
               case DOWN -> new Vec3(box.minX + u, box.minY, box.minZ + v);
               case NORTH -> new Vec3(box.minX + u, box.minY + v, box.minZ);
               case SOUTH -> new Vec3(box.minX + u, box.minY + v, box.maxZ);
               case WEST -> new Vec3(box.minX, box.minY + v, box.minZ + u);
               case EAST -> new Vec3(box.maxX, box.minY + v, box.minZ + u);
            };
            float[] rot = RotationUtil.getRotations(point);
            double diff = Math.abs(Mth.wrapDegrees(rot[0] - fromYaw)) + Math.abs(rot[1] - fromPitch);
            if (diff < bestDiff) {
               bestDiff = diff;
               best = rot;
            }
         }
      }
      if (best == null) {
         Vec3 center = Vec3.atCenterOf(pos).add(facing.getStepX() * 0.5, facing.getStepY() * 0.5, facing.getStepZ() * 0.5);
         best = RotationUtil.getRotations(center);
      }
      return best;
   }
}
