package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/** guiText: vanilla screens' own text in Inter out of world (1.8 Gui.drawString edit). Every text overload ends here. */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
   @Inject(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), cancellable = true)
   private void ed$guiText(Font font, FormattedCharSequence str, int x, int y, int color, boolean dropShadow, CallbackInfo ci) {
      if (Hooks.handler().guiText((GuiGraphicsExtractor)(Object)this, font, str, x, y, color)) {
         ci.cancel();
      }
   }
}
