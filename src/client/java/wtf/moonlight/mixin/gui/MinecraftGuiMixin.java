package wtf.moonlight.mixin.gui;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.hook.Hooks;

/** Client lifecycle and per-frame hooks on Minecraft (1.8 Minecraft.startGame / runGameLoop / shutdownMinecraftApplet). */
@Mixin(Minecraft.class)
public abstract class MinecraftGuiMixin {
   /** onGameLoaded: first resource load done, right before the initial screens are shown (1.8: end of startGame). */
   @Inject(method = "onGameLoadFinished", at = @At(value = "INVOKE", target = "Ljava/lang/Runnable;run()V"))
   private void ed$gameLoaded(CallbackInfo ci) {
      Hooks.handler().onGameLoaded();
   }

   /** onGameStop: the game is closing normally (configs are saved). */
   @Inject(method = "exitWorldAndClose", at = @At("HEAD"))
   private void ed$gameStop(CallbackInfo ci) {
      Hooks.handler().onGameStop();
   }

   /** afterFrame: world + GUI of this frame were rendered, before the blit to the window. */
   @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V", shift = At.Shift.AFTER))
   private void ed$afterFrame(boolean advanceGameTime, CallbackInfo ci) {
      Hooks.handler().afterFrame();
   }

   /**
    * 1.8 Client.init set the window title once (Display.setTitle) and 1.8 never changed it again; 26.2 rebuilds the
    * title on every screen change, so the client's title is returned here once it is set.
    */
   @Inject(method = "createTitle", at = @At("HEAD"), cancellable = true)
   private void ed$title(CallbackInfoReturnable<String> cir) {
      String title = wtf.moonlight.Client.INSTANCE.getWindowTitle();
      if (title != null) {
         cir.setReturnValue(title);
      }
   }
}
