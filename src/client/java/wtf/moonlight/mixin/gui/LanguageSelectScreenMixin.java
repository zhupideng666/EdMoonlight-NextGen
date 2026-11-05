package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.LanguageScreenExt;

/** The language list class is private: the field is shadowed by its public supertype, entries are selected raw. */
@Mixin(LanguageSelectScreen.class)
public abstract class LanguageSelectScreenMixin implements LanguageScreenExt {
   @Shadow(aliases = "languageSelectionList")
   private @Nullable ObjectSelectionList<?> languageSelectionList;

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
   @SuppressWarnings("unchecked")
   public void ed$select(Object entry) {
      if (this.languageSelectionList != null) {
         ((AbstractSelectionList<Object>)(AbstractSelectionList<?>)this.languageSelectionList).setSelected(entry);
      }
   }
}
