package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reason of a disconnect, for the orbit join view (1.8 GuiDisconnected out of world). */
@Mixin(DisconnectedScreen.class)
public interface DisconnectedScreenAccessor {
   @Accessor("details")
   DisconnectionDetails ed$details();
}
