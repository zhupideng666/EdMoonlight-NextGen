package wtf.moonlight.util.player;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.misc.InstanceAccess;

/** Combat rays use the block's actual selection shape, including slabs, stairs and fences. */
public final class CombatRaycast implements InstanceAccess {
   private static final double[] HORIZONTAL = {0.5, 0.15, 0.85};
   private static final double[] HEIGHTS = {0.5, 0.75, 0.25, 0.9, 0.1, 0.625, 0.375, 0.975, 0.025};

   private CombatRaycast() {
   }

   public static Vec3 clampToBox(AABB box, Vec3 point) {
      double inset = Math.min(0.025, Math.min(box.getXsize(), Math.min(box.getYsize(), box.getZsize())) * 0.1);
      return new Vec3(Mth.clamp(point.x, box.minX + inset, box.maxX - inset),
         Mth.clamp(point.y, box.minY + inset, box.maxY - inset),
         Mth.clamp(point.z, box.minZ + inset, box.maxZ - inset));
   }

  /** The entity entry, rather than the sample inside its body, must be within reach. */
   public static boolean canReachPoint(Entity target, Vec3 point, double range, boolean throughWalls) {
      return target != null && canReachPoint(target.getBoundingBox(), point, range, throughWalls);
   }

   public static boolean canReachPoint(AABB box, Vec3 point, double range, boolean throughWalls) {
      if (mc.player == null || mc.level == null || box == null || point == null || !(range > 0.0)) {
         return false;
      }
      Vec3 eyes = mc.player.getEyePosition(1.0F);
      Vec3 entry = box.contains(eyes) ? eyes : box.clip(eyes, point).orElse(null);
      return entry != null && eyes.distanceToSqr(entry) <= range * range + 1.0E-7
         && (throughWalls || clearTo(eyes, entry));
   }

   public static Vec3 findVisiblePoint(Entity target, Vec3 preferred, double range) {
      return findVisiblePoint(target, preferred, range, range);
   }

  /** Search both reach bands in one pass; retain a farther visible point only if no in-reach sample exists. */
   public static Vec3 findVisiblePoint(Entity target, Vec3 preferred, double attackRange, double searchRange) {
      return target == null ? null : findVisiblePoint(target.getBoundingBox(), preferred, attackRange, searchRange);
   }

   public static Vec3 findVisiblePoint(AABB box, Vec3 preferred, double attackRange, double searchRange) {
      if (mc.player == null || mc.level == null || box == null) {
         return null;
      }
      Vec3 fallback = null;
      Vec3 nearest = RotationUtil.getNearestPointBB(mc.player.getEyePosition(1.0F), box);
      boolean canBeInAttackRange = mc.player.getEyePosition(1.0F).distanceToSqr(nearest) <= attackRange * attackRange + 1.0E-7;
      Vec3 point = clampToBox(box, preferred == null ? box.getCenter() : preferred);
      if (canReachPoint(box, point, searchRange, false)) {
         if (!canBeInAttackRange || entryInRange(box, point, attackRange)) return point;
         fallback = point;
      }
      point = clampToBox(box, nearest);
      if (canReachPoint(box, point, searchRange, false)) {
         if (!canBeInAttackRange || entryInRange(box, point, attackRange)) return point;
         if (fallback == null) fallback = point;
      }
  // Bounded fallback only when the preferred/nearest rays are blocked. Centre rays are tried first.
      for (double x : HORIZONTAL) {
         for (double z : HORIZONTAL) {
            for (double y : HEIGHTS) {
               point = new Vec3(Mth.lerp(x, box.minX, box.maxX), Mth.lerp(y, box.minY, box.maxY),
                  Mth.lerp(z, box.minZ, box.maxZ));
               if (canReachPoint(box, point, searchRange, false)) {
                  if (!canBeInAttackRange || entryInRange(box, point, attackRange)) return point;
                  if (fallback == null) fallback = point;
               }
            }
         }
      }
      return fallback;
   }

   private static boolean entryInRange(AABB box, Vec3 point, double range) {
      Vec3 eyes = mc.player.getEyePosition(1.0F);
      Vec3 entry = box.contains(eyes) ? eyes : box.clip(eyes, point).orElse(null);
      return entry != null && eyes.distanceToSqr(entry) <= range * range + 1.0E-7;
   }

  /** Recheck the actual server-facing ray immediately before an attack, even if Ray Cast is disabled. */
   public static boolean hitsTarget(Entity target, float[] rotations, double range, boolean throughWalls) {
      return mc.player != null && hitsTarget(target, mc.player.getEyePosition(1.0F), rotations, range, throughWalls);
   }

   public static boolean hitsTarget(Entity target, Vec3 eyes, float[] rotations, double range, boolean throughWalls) {
      return target != null && hitsTarget(target.getBoundingBox(), eyes, rotations, range, throughWalls);
   }

   public static boolean hitsTarget(AABB box, float[] rotations, double range, boolean throughWalls) {
      return mc.player != null && hitsTarget(box, mc.player.getEyePosition(1.0F), rotations, range, throughWalls);
   }

   public static boolean hitsTarget(AABB box, Vec3 eyes, float[] rotations, double range, boolean throughWalls) {
      if (mc.player == null || mc.level == null || box == null || eyes == null || rotations == null || rotations.length < 2
         || !Float.isFinite(rotations[0]) || !Float.isFinite(rotations[1]) || !(range > 0.0)) {
         return false;
      }
      Vec3 end = eyes.add(mc.player.calculateViewVector(rotations[1], rotations[0]).scale(range));
      Vec3 entry = box.contains(eyes) ? eyes : box.clip(eyes, end).orElse(null);
      return entry != null && (throughWalls || clearTo(eyes, entry));
   }

   public static boolean clearTo(Vec3 eyes, Vec3 entry) {
      HitResult block = mc.level.clip(new ClipContext(eyes, entry, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
      return block.getType() == HitResult.Type.MISS
         || eyes.distanceToSqr(block.getLocation()) + 1.0E-7 >= eyes.distanceToSqr(entry);
   }
}
