package wtf.moonlight.mixin.gui;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/** fullscreenToggle around Window.toggleFullScreen (IngameIME re-creates its context for the new window mode). */
@Mixin(Window.class)
public abstract class WindowMixin {
   @Inject(method = "toggleFullScreen", at = @At("HEAD"))
   private void ed$beforeToggle(CallbackInfo ci) {
      Hooks.handler().fullscreenToggle(true);
   }

   @Inject(method = "toggleFullScreen", at = @At("TAIL"))
   private void ed$afterToggle(CallbackInfo ci) {
      Hooks.handler().fullscreenToggle(false);
   }
}
