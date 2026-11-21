package wtf.moonlight.module.impl.movement.scaffold.eps.elowen.place;

import net.minecraft.core.BlockPos;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.module.impl.movement.scaffold.eps.elowen.ElowenScaffold;

/** eps ElowenScaffold place mode interface (elowen {@code o/Y/Z/l/Y}). */
public interface PlaceModeHandler {
   void onEnable();

   void onDisable();

   /** Per-tick step (elowen {@code onTick(MinecraftTickEvent, BlockPos towerPos)}). */
   void onTick(ElowenScaffold engine, BlockPos target);

   /** Right click taken over by the engine (elowen {@code onUseItem}); the event is already cancelled. */
   void onUseItem(ElowenScaffold engine, BlockPos target, RightClickEvent event);
}
