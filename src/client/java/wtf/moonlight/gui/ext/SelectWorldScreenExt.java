package wtf.moonlight.gui.ext;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import org.jspecify.annotations.Nullable;

/** SelectWorldScreen internals for the orbit page (SingleplayerPage paints the list itself). */
public interface SelectWorldScreenExt {
   @Nullable WorldSelectionList ed$list();

   @Nullable Button ed$selectButton();

   static SelectWorldScreenExt of(net.minecraft.client.gui.screens.worldselection.SelectWorldScreen screen) {
      return (SelectWorldScreenExt)screen;
   }
}
