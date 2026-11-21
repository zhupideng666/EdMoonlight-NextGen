package wtf.moonlight.module.impl.movement.scaffold.eps.polar.util;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;

/**
 * [NextGen] Reflective replacements for the mixin accessors / access-widener entries the Epsilon port relied on
 * (EntityFluidInteractionAccessor, EntityFluidInteractionTrackerAccessor, Entity.fluidInteraction). NextGen's class
 * tweaker does not open these and this package may not add mixins.
 */
public final class PolarAccess {
   private static Field entityFluidInteraction;
   private static Field trackerByFluid;
   private static Field trackerHeight;
   private static Field trackerEyesInside;
   private static Field trackerAccumulatedCurrent;
   private static Field trackerCurrentCount;

   private PolarAccess() {
   }

   private static java.lang.reflect.Method jumpPower;
   private static Field attackStrengthTicker;
   private static java.lang.reflect.Method placementState;

   /** LivingEntity.getJumpPower() (protected; LB opens it with an access widener). */
   public static float jumpPower(net.minecraft.world.entity.LivingEntity entity) {
      try {
         if (jumpPower == null) {
            jumpPower = net.minecraft.world.entity.LivingEntity.class.getDeclaredMethod("getJumpPower");
            jumpPower.setAccessible(true);
         }
         return (float) jumpPower.invoke(entity);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException("LivingEntity.getJumpPower", e);
      }
   }

   /** LivingEntity.attackStrengthTicker (protected). */
   public static int attackStrengthTicker(net.minecraft.world.entity.LivingEntity entity) {
      try {
         if (attackStrengthTicker == null) {
            attackStrengthTicker = field(net.minecraft.world.entity.LivingEntity.class, "attackStrengthTicker");
         }
         return attackStrengthTicker.getInt(entity);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException("LivingEntity.attackStrengthTicker", e);
      }
   }

   /** BlockItem.getPlacementState(BlockPlaceContext) (protected). */
   public static net.minecraft.world.level.block.state.BlockState placementState(
      net.minecraft.world.item.BlockItem item, net.minecraft.world.item.context.BlockPlaceContext context) {
      try {
         if (placementState == null) {
            placementState = net.minecraft.world.item.BlockItem.class.getDeclaredMethod(
               "getPlacementState", net.minecraft.world.item.context.BlockPlaceContext.class);
            placementState.setAccessible(true);
         }
         return (net.minecraft.world.level.block.state.BlockState) placementState.invoke(item, context);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException("BlockItem.getPlacementState", e);
      }
   }

   private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field;
   }

   /** Entity.fluidInteraction (private final). */
   public static EntityFluidInteraction fluidInteraction(Entity entity) {
      try {
         if (entityFluidInteraction == null) {
            entityFluidInteraction = field(Entity.class, "fluidInteraction");
         }
         return (EntityFluidInteraction) entityFluidInteraction.get(entity);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException("Entity.fluidInteraction", e);
      }
   }

   /**
    * LB {@code EntityFluidInteraction.deepCopy()}: new interaction over the same fluids, then each tracker's
    * height / eyesInside / accumulatedCurrent / currentCount copied over.
    */
   @SuppressWarnings({"rawtypes", "unchecked"})
   public static EntityFluidInteraction deepCopy(EntityFluidInteraction source) {
      try {
         if (trackerByFluid == null) {
            trackerByFluid = field(EntityFluidInteraction.class, "trackerByFluid");
         }
         Map sourceTrackers = (Map) trackerByFluid.get(source);
         EntityFluidInteraction copy = new EntityFluidInteraction((Set) sourceTrackers.keySet());
         Map targetTrackers = (Map) trackerByFluid.get(copy);

         for (Object entryObject : sourceTrackers.entrySet()) {
            Map.Entry entry = (Map.Entry) entryObject;
            Object targetTracker = targetTrackers.get(entry.getKey());
            if (targetTracker == null) {
               continue;
            }

            Object sourceTracker = entry.getValue();
            if (trackerHeight == null) {
               Class<?> trackerClass = sourceTracker.getClass();
               trackerHeight = field(trackerClass, "height");
               trackerEyesInside = field(trackerClass, "eyesInside");
               trackerAccumulatedCurrent = field(trackerClass, "accumulatedCurrent");
               trackerCurrentCount = field(trackerClass, "currentCount");
            }

            trackerHeight.setDouble(targetTracker, trackerHeight.getDouble(sourceTracker));
            trackerEyesInside.setBoolean(targetTracker, trackerEyesInside.getBoolean(sourceTracker));
            trackerAccumulatedCurrent.set(targetTracker, trackerAccumulatedCurrent.get(sourceTracker));
            trackerCurrentCount.setInt(targetTracker, trackerCurrentCount.getInt(sourceTracker));
         }

         return copy;
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException("EntityFluidInteraction.deepCopy", e);
      }
   }
}
