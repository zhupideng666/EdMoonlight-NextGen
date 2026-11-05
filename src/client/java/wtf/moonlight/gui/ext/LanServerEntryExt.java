package wtf.moonlight.gui.ext;

import net.minecraft.client.server.LanServer;

/** ServerSelectionList.NetworkServerEntry.serverData. */
public interface LanServerEntryExt {
   LanServer ed$lanServer();

   static LanServerEntryExt of(net.minecraft.client.gui.screens.multiplayer.ServerSelectionList.NetworkServerEntry entry) {
      return (LanServerEntryExt)entry;
   }
}
