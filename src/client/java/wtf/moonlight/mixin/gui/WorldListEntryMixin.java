package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

@Mixin(WorldSelectionList.WorldListEntry.class)
public abstract class WorldListEntryMixin {
   /** menuJoin: the camera stays at the world list while the world loads. */
   @Inject(method = "joinWorld", at = @At("HEAD"))
   private void ed$menuJoin(CallbackInfo ci) {
      Hooks.handler().menuJoin(true);
   }
}
