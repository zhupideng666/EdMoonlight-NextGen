package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place;

import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;

/** Snap place mode (elowen {@code o/Y/Z/l/g}): rotation is written directly, not through the rotation handler. */
public class SnapMode implements PlaceModeHandler {
   @Override
   public void onEnable() {
   }

   @Override
   public void onDisable() {
   }

   @Override
   public void onTick(ElowenScaffold engine, BlockPos target) {
      Minecraft mc = engine.minecraft();
      if (mc.player == null) {
         return;
      }
      if (engine.eagle()) {
         engine.requestSneak(mc.player.onGround() && engine.noCollisionBelow(0.3F));
      }
      if (mc.options.keyUse.isDown() && target != null) {
         boolean lookingAtBlock = false;
         HitResult hitResult = engine.raycastRotation(engine.currentRotation);
         if (hitResult != null && hitResult.getType() == HitResult.Type.BLOCK) {
            BlockHitResult blockHitResult = (BlockHitResult)hitResult;
            lookingAtBlock = blockHitResult.getBlockPos().equals(target) && blockHitResult.getDirection() != Direction.UP;
         }
         if (lookingAtBlock) {
            engine.currentRotation.setYaw(engine.serverYaw() - 180.0F);
         } else {
            engine.currentRotation.setYaw(engine.serverYaw() + random(0.0F, 0.5F) - 0.25F);
         }
      } else {
         engine.currentRotation.set(engine.serverYaw(), engine.serverPitch());
      }
      engine.placeOrGuard(target);
   }

   /** eps {@code MathUtils.getRandom(float, float)}. */
   private static float random(float min, float max) {
      return min >= max ? min : ThreadLocalRandom.current().nextFloat(min, Math.nextUp(max));
   }

   @Override
   public void onUseItem(ElowenScaffold engine, BlockPos target, RightClickEvent event) {
      engine.onUseItemPlace(target);
   }
}
