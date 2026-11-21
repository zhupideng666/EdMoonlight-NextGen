package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.Rot2f;

/** Keep Y place mode (elowen {@code o/Y/Z/l/d}). */
public class KeepYMode implements PlaceModeHandler {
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
      engine.onUseItemPlace(target);
   }
}
