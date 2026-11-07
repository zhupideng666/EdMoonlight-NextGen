package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Load tracker of the world loading screen (server preparation progress), for the orbit join view. */
@Mixin(LevelLoadingScreen.class)
public interface LevelLoadingScreenAccessor {
   @Accessor("loadTracker")
   LevelLoadTracker ed$tracker();

   @Accessor("reason")
   LevelLoadingScreen.Reason ed$reason();
}
