package wtf.moonlight.gui.ext;

import net.minecraft.client.gui.components.AbstractSelectionList;
import org.jspecify.annotations.Nullable;

/** LanguageSelectScreen internals for LanguagePage (the list class is private). */
public interface LanguageScreenExt {
   @Nullable AbstractSelectionList<?> ed$list();

   void ed$done();

  /** Selects a list entry (an element of {@link #ed$list()}). */
   void ed$select(Object entry);

  /** Language code of a list entry. */
   static String code(Object entry) {
      return ((net.minecraft.client.gui.screens.options.LanguageSelectScreen.LanguageSelectionList.Entry)entry).code;
   }

   static LanguageScreenExt of(net.minecraft.client.gui.screens.options.LanguageSelectScreen screen) {
      return (LanguageScreenExt)screen;
   }
}
