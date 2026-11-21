package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/** Normal place mode (elowen {@code o/y/z/l/d_0}). */
public class NormalMode implements PlaceModeHandler {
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
      boolean onGround = engine.eagle();
      if (onGround) {
         engine.requestSneak(mc.player.onGround() && engine.noCollisionBelow(0.3F));
      }
      onGround = mc.player.onGround();
      if (onGround
         && engine.isMoving()
         && engine.jumpKeyPhysicallyDown()
         && engine.jumpSprint()
         && !engine.sneakRequested()) {
         engine.currentRotation.setYaw(ElowenScaffold.stepTo(engine.currentRotation.getYaw(), engine.cameraYaw(), engine.backRotationSpeed()));
         return;
      }
      Rot2f targetRotation = engine.getTargetRotation();
      engine.currentRotation = engine.rotationHandler().apply(engine, engine.currentRotation, targetRotation, engine.rotationSpeed());
      engine.placeOrGuard(target);
   }

   @Override
   public void onUseItem(ElowenScaffold engine, BlockPos target, RightClickEvent event) {
      engine.onUseItemPlace(target);
   }
}
