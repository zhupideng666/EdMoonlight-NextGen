package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.server.LanServer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.LanServerEntryExt;

@Mixin(ServerSelectionList.NetworkServerEntry.class)
public abstract class NetworkServerEntryMixin implements LanServerEntryExt {
   @Shadow
   @Final
   protected LanServer serverData;

   @Override
   public LanServer ed$lanServer() {
      return this.serverData;
   }
}
