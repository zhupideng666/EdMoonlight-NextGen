package wtf.moonlight.util.player;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.misc.InstanceAccess;

public class RaytraceUtil implements InstanceAccess {
   public static HitResult rayCast(Vector2f rotation, double range, float expand, Entity entity) {
      float partialTicks = MathUtil.partialTicks();
      if (entity == null || mc.level == null) return null;
      Vec3 eyes = entity.getEyePosition(partialTicks);
      Vec3 look = entity.calculateViewVector(rotation.y, rotation.x);
      HitResult objectMouseOver = mc.level.clip(new ClipContext(eyes, eyes.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
      double d1 = objectMouseOver.getType() == HitResult.Type.MISS ? range : objectMouseOver.getLocation().distanceTo(eyes);
      Vec3 end = eyes.add(look.scale(range));
      Entity pointedEntity = null;
      Vec3 hitVec = null;
      List<Entity> list = mc.level.getEntities(entity, entity.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0),
         candidate -> !candidate.isSpectator() && candidate.isPickable());
      double d2 = d1;
      for (Entity candidate : list) {
         AABB box = candidate.getBoundingBox().inflate(candidate.getPickRadius() + expand);
         var intercept = box.clip(eyes, end);
         if (box.contains(eyes)) {
            if (d2 >= 0.0) {
               pointedEntity = candidate;
               hitVec = intercept.orElse(eyes);
               d2 = 0.0;
            }
         } else if (intercept.isPresent()) {
            double distance = eyes.distanceTo(intercept.get());
            if (distance < d2 || d2 == 0.0) {
               pointedEntity = candidate;
               hitVec = intercept.get();
               d2 = distance;
            }
         }
      }
      return pointedEntity != null && (d2 < d1 || objectMouseOver.getType() == HitResult.Type.MISS)
         ? new EntityHitResult(pointedEntity, hitVec) : objectMouseOver;
   }
}
