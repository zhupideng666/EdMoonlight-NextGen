package wtf.moonlight.gui.ext;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;

/** JoinMultiplayerScreen internals for the orbit page (MultiplayerPage paints the list itself). */
public interface MultiplayerScreenExt {
   ServerSelectionList ed$list();

   Button ed$selectButton();

   static MultiplayerScreenExt of(net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen screen) {
      return (MultiplayerScreenExt)screen;
   }
}
