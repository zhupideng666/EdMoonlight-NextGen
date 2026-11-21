package wtf.moonlight.module.impl.fun;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.Client;

/**
 * Extra model transform for Fun > Balloon / Bonk, computed when the render state is extracted (main thread) and
 * applied in LivingEntityRenderer.submit right before the model is drawn. Only the local picture changes:
 * hitbox, name tag and server state stay as they are.
 *
 * @param lift      blocks the body floats up
 * @param squashXZ  Bonk: horizontal scale about the feet
 * @param squashY   Bonk: vertical scale about the feet
 * @param inflateXZ Balloon: horizontal scale about the body centre
 * @param inflateY  Balloon: vertical scale about the body centre
 * @param roll      degrees the body sways sideways
 * @param tint      ARGB multiplied into the model colour, -1 for none
 * @param hidden    the balloon has popped: skip the model entirely
 */
public record FunPose(float lift, float squashXZ, float squashY, float inflateXZ, float inflateY, float roll, int tint, boolean hidden) {
   public static final RenderStateDataKey<FunPose> KEY = RenderStateDataKey.create(() -> "edmoonlight:fun_pose");

   /** Combined pose of the enabled Fun modules for {@code entity}, or null when nothing changes. */
   public static @Nullable FunPose of(LivingEntity entity, float partialTicks) {
      if (Client.INSTANCE == null || Client.INSTANCE.getModuleManager() == null) {
         return null;
      }

      Balloon balloon = Client.INSTANCE.getModuleManager().getModule(Balloon.class);
      Bonk bonk = Client.INSTANCE.getModuleManager().getModule(Bonk.class);
      boolean useBalloon = balloon != null && balloon.isEnabled() && balloon.applies(entity);
      boolean useBonk = bonk != null && bonk.isEnabled() && bonk.isSquashing(entity);
      if (!useBalloon && !useBonk) {
         return null;
      }

      float lift = 0.0F;
      float inflateXZ = 1.0F;
      float inflateY = 1.0F;
      float roll = 0.0F;
      int tint = -1;
      boolean hidden = false;
      if (useBalloon) {
         Balloon.Shape s = balloon.shape(entity, partialTicks);
         if (s != null) {
            lift = s.lift();
            inflateXZ = s.scaleXZ();
            inflateY = s.scaleY();
            roll = s.roll();
            tint = s.tint();
            hidden = s.hidden();
         }
      }

      float squashXZ = 1.0F;
      float squashY = 1.0F;
      if (useBonk) {
         float sy = bonk.squash(entity);
         squashY = sy;
         squashXZ = (float)(1.0 / Math.sqrt(sy));
      }

      return new FunPose(lift, squashXZ, squashY, inflateXZ, inflateY, roll, tint, hidden);
   }
}
