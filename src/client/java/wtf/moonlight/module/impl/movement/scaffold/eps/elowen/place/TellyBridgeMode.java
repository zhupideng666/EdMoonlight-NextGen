package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/** Telly Bridge place mode (elowen {@code o/Y/Z/l/a}). */
public class TellyBridgeMode implements PlaceModeHandler {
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
      if (mc.player.onGround() && engine.isMoving()) {
         float baseYaw = engine.cameraYaw();
         Rot2f stepTarget = new Rot2f(baseYaw, engine.currentRotation.getPitch());
         engine.currentRotation = engine.rotationHandler().apply(engine, engine.currentRotation, stepTarget, engine.backRotationSpeed());
         float alignedDelta = Math.abs(Mth.wrapDegrees(engine.currentRotation.getYaw() - baseYaw)) - 1.0F;
         float alignedSign = alignedDelta == 0.0F ? 0 : (alignedDelta < 0.0F ? -1 : 1);
         alignedSign = alignedSign < 0 ? 1.0F : 0.0F;
         boolean noCollision = engine.noCollisionBelow(0.1F);
         engine.requestJump((alignedSign != 0.0F || noCollision) && (engine.isMoving() || engine.jumpKeyPhysicallyDown()));
         return;
      }
      boolean moving = engine.isMoving();
      if (!moving) {
         moving = engine.jumpKeyPhysicallyDown();
      }
      engine.requestJump(moving);
      Rot2f targetRotation = engine.getTargetRotation();
      engine.currentRotation = engine.rotationHandler().apply(engine, engine.currentRotation, targetRotation, engine.rotationSpeed());
      engine.placeOrGuard(target);
   }

   @Override
   public void onUseItem(ElowenScaffold engine, BlockPos target, RightClickEvent event) {
      if (!engine.jumpKeyPhysicallyDown() && engine.airTicksSinceGround() < 1) {
         return;
      }
      engine.onUseItemPlace(target);
   }
}
