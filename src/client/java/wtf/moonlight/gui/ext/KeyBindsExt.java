package wtf.moonlight.gui.ext;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.network.chat.Component;

/** KeyBindsScreen / KeyBindsList entry internals for KeyBindsPage. */
public interface KeyBindsExt {
   KeyBindsList ed$list();

   Button ed$resetAll();

   static KeyBindsExt of(net.minecraft.client.gui.screens.options.controls.KeyBindsScreen screen) {
      return (KeyBindsExt)screen;
   }

  /** KeyBindsList.CategoryEntry. */
   interface Category {
      Component ed$label();

      static Category of(KeyBindsList.CategoryEntry entry) {
         return (Category)entry;
      }
   }

  /** KeyBindsList.KeyEntry. */
   interface Key {
      KeyMapping ed$key();

      Component ed$name();

      Button ed$change();

      Button ed$reset();

      boolean ed$collision();

      static Key of(KeyBindsList.KeyEntry entry) {
         return (Key)entry;
      }
   }
}
