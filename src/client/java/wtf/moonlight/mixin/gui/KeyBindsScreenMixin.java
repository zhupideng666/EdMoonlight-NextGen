package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.KeyBindsExt;

@Mixin(KeyBindsScreen.class)
public abstract class KeyBindsScreenMixin implements KeyBindsExt {
   @Shadow
   private KeyBindsList keyBindsList;
   @Shadow
   private Button resetButton;

   @Override
   public KeyBindsList ed$list() {
      return this.keyBindsList;
   }

   @Override
   public Button ed$resetAll() {
      return this.resetButton;
   }
}
