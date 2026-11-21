package wtf.moonlight.gui.widget.impl;

import net.minecraft.world.entity.LivingEntity;

/** Finite, bounded values shared by target cards and their animations. */
final class TargetHealth {
   private TargetHealth() {
   }

   static float health(LivingEntity entity) {
      return nonNegative(entity.getHealth());
   }

   static float max(LivingEntity entity) {
      float max = entity.getMaxHealth();
      return Float.isFinite(max) && max > 0.0F ? max : 1.0F;
   }

   static float absorption(LivingEntity entity) {
      return nonNegative(entity.getAbsorptionAmount());
   }

   static float ratio(LivingEntity entity) {
      return ratio(health(entity), max(entity));
   }

   static float ratio(float health, float max) {
      if (!Float.isFinite(health) || !Float.isFinite(max) || max <= 0.0F) {
         return 0.0F;
      }
      return Math.max(0.0F, Math.min(1.0F, health / max));
   }

   private static float nonNegative(float value) {
      return Float.isFinite(value) ? Math.max(0.0F, value) : 0.0F;
   }
}
