package wtf.moonlight.module.impl.combat.projectile;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Checks the solved projectile's whole path against loaded block collision shapes. */
public final class ProjectilePathValidator {
   private static final double POINT_EPSILON = 1.0E-7;

   private ProjectilePathValidator() {
   }

  /**
  * The eye position and parameters must be the same ones used to solve the shot. Unknown terrain,
  * a blocked launch point, or any block hit before the solved arrival time makes the shot invalid.
  * Entity collisions are deliberately excluded: this check only answers whether terrain is clear.
  */
   public static boolean isClear(Level level, Player shooter, double[] eye,
                                 ProjectilePredictor.Prediction shot, ProjectilePredictor.Params params) {
      return trace(level, shooter, eye, shot, params, null);
   }

  /** The rotation actually used must arrive inside the uncorrected future body, including any aim error. */
   public static boolean isClearAndHits(Level level, Player shooter, double[] eye,
                                       ProjectilePredictor.Prediction shot, ProjectilePredictor.Params params, AABB targetBody) {
      return targetBody != null && trace(level, shooter, eye, shot, params, targetBody);
   }

   private static boolean trace(Level level, Player shooter, double[] eye,
                                ProjectilePredictor.Prediction shot, ProjectilePredictor.Params params, AABB targetBody) {
      if (level == null || shooter == null || eye == null || eye.length < 3 || shot == null || params == null
         || !finite(eye[0], eye[1], eye[2]) || !Float.isFinite(shot.yaw) || !Float.isFinite(shot.pitch)
         || shot.pitch < -90.0F || shot.pitch > 90.0F || !Double.isFinite(shot.flightTicks)
         || shot.flightTicks <= 0.0 || shot.flightTicks > PlayerMovementSimulation.MAX_TICKS
         || !Double.isFinite(params.maxFlightTicks) || shot.flightTicks > params.maxFlightTicks + POINT_EPSILON
         || !finite(params.spawnSide, params.spawnDown, params.spawnForward)
         || !finite(params.inheritedX, params.inheritedY, params.inheritedZ)
         || !Double.isFinite(params.speed) || params.speed <= 0.0
         || !Double.isFinite(params.gravity) || params.gravity < 0.0
         || !Double.isFinite(params.drag) || params.drag <= 0.0 || params.drag > 1.0) {
         return false;
      }

      double yaw = Math.toRadians(shot.yaw);
      double pitch = Math.toRadians(shot.pitch);
      double sinYaw = Math.sin(yaw);
      double cosYaw = Math.cos(yaw);
      Vec3 launchEye = new Vec3(eye[0], eye[1], eye[2]);
      Vec3 position = launchEye.add(-cosYaw * params.spawnSide - sinYaw * params.spawnForward,
         -params.spawnDown, -sinYaw * params.spawnSide + cosYaw * params.spawnForward);
      Vec3 currentEye = shooter.getEyePosition();
  // Validate the small owner-relative offset too: an unobstructed center ray does not imply
  // that a side-offset or forward-offset projectile was actually spawned outside the wall.
      if (!finite(currentEye.x, currentEye.y, currentEye.z)
         || !clearSegment(level, currentEye, launchEye) || !clearSegment(level, launchEye, position)
         || !clearPoint(level, position)) {
         return false;
      }

      double vx;
      double vy;
      double vz;
      if (params.fishingHook && !params.legacyFishingHook) {
         double slope = Math.max(-5.0, Math.min(5.0, -Math.tan(pitch)));
         double horizontal = 0.6 / Math.sqrt(1.0 + slope * slope) + 0.5;
         vx = -sinYaw * horizontal;
         vy = slope * horizontal;
         vz = cosYaw * horizontal;
      } else {
         double speed = params.fishingHook ? 1.5 : params.speed;
         double horizontal = Math.cos(pitch) * speed;
         vx = -sinYaw * horizontal + (params.fishingHook ? 0.0 : params.inheritedX);
         vy = -Math.sin(pitch) * speed + (params.fishingHook ? 0.0 : params.inheritedY);
         vz = cosYaw * horizontal + (params.fishingHook ? 0.0 : params.inheritedZ);
      }

      for (int tick = 0; tick < shot.flightTicks; tick++) {
         double fraction = Math.min(1.0, shot.flightTicks - tick);
         if (params.fishingHook) {
            if (!params.legacyFishingHook) {
  // FishingHook checks its unaccelerated move vector for hits before applying
  // this tick's gravity. Its later physical move also needs to remain clear.
               if (!clearSegment(level, position, position.add(vx * fraction, vy * fraction, vz * fraction))) return false;
               vy -= 0.03;
            }
         } else if (params.modernThrowable) {
            vy -= params.gravity;
            vx *= params.drag;
            vy *= params.drag;
            vz *= params.drag;
         }

         Vec3 next = position.add(vx * fraction, vy * fraction, vz * fraction);
         if (!clearSegment(level, position, next)) return false;
         position = next;

         if (params.fishingHook) {
            if (params.legacyFishingHook) vy -= 0.04;
            vx *= 0.92;
            vy *= 0.92;
            vz *= 0.92;
         } else if (!params.modernThrowable) {
            vx *= params.drag;
            vy = vy * params.drag - params.gravity;
            vz *= params.drag;
         }
      }
      return targetBody == null || targetBody.inflate(POINT_EPSILON).contains(position);
   }

   private static boolean clearSegment(Level level, Vec3 from, Vec3 to) {
      if (!finite(to.x, to.y, to.z) || !loaded(level, new AABB(from, to).inflate(POINT_EPSILON))) return false;
      return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
         CollisionContext.empty())).getType() == HitResult.Type.MISS;
   }

   private static boolean clearPoint(Level level, Vec3 point) {
      AABB probe = new AABB(point.x - POINT_EPSILON, point.y - POINT_EPSILON, point.z - POINT_EPSILON,
         point.x + POINT_EPSILON, point.y + POINT_EPSILON, point.z + POINT_EPSILON);
      if (!loaded(level, probe)) return false;
      for (VoxelShape shape : level.getBlockCollisions(null, probe)) {
         if (!shape.isEmpty()) return false;
      }
      return true;
   }

   private static boolean loaded(Level level, AABB area) {
      var border = level.getWorldBorder();
      if (area.minX < border.getMinX() || area.maxX > border.getMaxX()
         || area.minZ < border.getMinZ() || area.maxZ > border.getMaxZ()) {
         return false;
      }
      int minX = ((int)Math.floor(area.minX)) >> 4;
      int maxX = ((int)Math.floor(area.maxX)) >> 4;
      int minZ = ((int)Math.floor(area.minZ)) >> 4;
      int maxZ = ((int)Math.floor(area.maxZ)) >> 4;
      if (maxX - minX > 8 || maxZ - minZ > 8) return false;
      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            if (!level.hasChunk(x, z)) return false;
         }
      }
      return true;
   }

   private static boolean finite(double x, double y, double z) {
      return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
   }
}
