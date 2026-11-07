package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/**
 * 1.8 GuiScreen edits out of world: the orbit pages draw the whole screen, the menu sky replaces the panorama / dirt,
 * and the screen's own text is drawn in Inter while it renders.
 */
@Mixin(Screen.class)
public abstract class ScreenMixin {
   /** screenRender: true = the client drew the screen (orbit page); only the deferred elements (tooltips) stay vanilla. */
   @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"), cancellable = true)
   private void ed$screenRender(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
      // 1.8 GuiContainer.drawScreen: ChestStealer Silent draws nothing (no chest, no dim/blur), the world stays visible
      if ((Object)this instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && Hooks.handler().hideContainerScreen((Screen)(Object)this)) {
         ci.cancel();
         return;
      }

      if (Hooks.handler().screenRender((Screen)(Object)this, graphics, mouseX, mouseY, a)) {
         graphics.extractDeferredElements(mouseX, mouseY, a);
         ci.cancel();
      } else {
         Hooks.handler().screenText((Screen)(Object)this, true);
      }
   }

   /** End of the screen's own text, before the deferred tooltips. */
   @Inject(method = "extractRenderStateWithTooltipAndSubtitles",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements(IIF)V"))
   private void ed$screenTextEnd(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
      Hooks.handler().screenText((Screen)(Object)this, false);
   }

   /** screenBackground: the menu sky out of world. */
   @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
   private void ed$screenBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
      if (Hooks.handler().screenBackground((Screen)(Object)this, graphics)) {
         ci.cancel();
      }
   }
}
