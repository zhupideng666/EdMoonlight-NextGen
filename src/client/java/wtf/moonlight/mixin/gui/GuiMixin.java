package wtf.moonlight.mixin.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/** 1.8 Minecraft.displayGuiScreen edits (26.2 moved screen handling to Gui.setScreen). */
@Mixin(Gui.class)
public abstract class GuiMixin {
   @Shadow @Final private Minecraft minecraft;

   /**
    * replaceScreen: the client's MainMenu instead of the TitleScreen, also for setScreen(null) without a level (vanilla
    * would create a TitleScreen). Replaced at the head, so the screen vanilla stores, adds and initialises is the same object.
    */
   @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
   private Screen ed$replaceScreen(Screen screen) {
      if (screen == null && this.minecraft.level == null && !((GuiAccessor) this).ed$teardown()) {
         screen = new TitleScreen();
      }
      return screen == null ? null : Hooks.handler().replaceScreen(screen);
   }

   /** screenChanged: after the screen was shown (IngameIME postDisplayScreen). */
   @Inject(method = "setScreen", at = @At("TAIL"))
   private void ed$screenChanged(Screen screen, CallbackInfo ci) {
      Hooks.handler().screenChanged();
   }
}
