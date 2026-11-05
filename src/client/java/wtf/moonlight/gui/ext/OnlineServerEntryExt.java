package wtf.moonlight.gui.ext;

import net.minecraft.resources.Identifier;

/** ServerSelectionList.OnlineServerEntry: vanilla's ping start and icon upload, run by the orbit page every frame. */
public interface OnlineServerEntryExt {
   void ed$prepare();

   Identifier ed$icon();

   static OnlineServerEntryExt of(net.minecraft.client.gui.screens.multiplayer.ServerSelectionList.OnlineServerEntry entry) {
      return (OnlineServerEntryExt)entry;
   }
}
