package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Header / stage / percentage of a ProgressScreen, for the out-of-world loading view (1.8 LoadingScreenRenderer). */
@Mixin(ProgressScreen.class)
public interface ProgressScreenAccessor {
   @Accessor("header")
   Component ed$header();

   @Accessor("stage")
   Component ed$stage();

   @Accessor("progress")
   int ed$progress();
}
