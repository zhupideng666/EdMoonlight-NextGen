package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.LanguageScreenExt;

/** LanguagePage: list, selection and Done of the language screen (list class widened in port/aw/gui.txt). */
@Mixin(LanguageSelectScreen.class)
public abstract class LanguageSelectScreenMixin implements LanguageScreenExt {
   @Shadow
   private LanguageSelectScreen.@Nullable LanguageSelectionList languageSelectionList;

   @Shadow
   private void onDone() {
      throw new AssertionError();
   }

   @Override
   public @Nullable AbstractSelectionList<?> ed$list() {
      return this.languageSelectionList;
   }

   @Override
   public void ed$done() {
      this.onDone();
   }

   @Override
   public void ed$select(Object entry) {
      if (this.languageSelectionList != null) {
         this.languageSelectionList.setSelected((LanguageSelectScreen.LanguageSelectionList.Entry)entry);
      }
   }
}
