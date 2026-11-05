package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/** 1.8 Minecraft.displayGuiScreen edits (26.2 moved screen handling to Gui.setScreen). */
@Mixin(Gui.class)
public abstract class GuiMixin {
   /** replaceScreen: the client's MainMenu instead of the TitleScreen (also the one vanilla creates for null). */
   @ModifyVariable(method = "setScreen",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/Gui;screen:Lnet/minecraft/client/gui/screens/Screen;", opcode = org.objectweb.asm.Opcodes.PUTFIELD),
      argsOnly = true)
   private Screen ed$replaceScreen(Screen screen) {
      return Hooks.handler().replaceScreen(screen);
   }

   /** screenChanged: after the screen was shown (IngameIME postDisplayScreen). */
   @Inject(method = "setScreen", at = @At("TAIL"))
   private void ed$screenChanged(Screen screen, CallbackInfo ci) {
      Hooks.handler().screenChanged();
   }
}
