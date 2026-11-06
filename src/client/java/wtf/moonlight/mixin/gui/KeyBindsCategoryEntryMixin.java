package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.FocusableTextWidget;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.KeyBindsExt;

@Mixin(KeyBindsList.CategoryEntry.class)
public abstract class KeyBindsCategoryEntryMixin implements KeyBindsExt.Category {
   @Shadow
   @Final
   private FocusableTextWidget categoryName;

   @Override
   public Component ed$label() {
      return this.categoryName.getMessage();
   }
}
