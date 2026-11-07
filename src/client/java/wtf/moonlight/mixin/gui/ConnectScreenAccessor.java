package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Status line of the connecting screen ("Connecting to the server...", "Logging in..."), for the orbit join view. */
@Mixin(ConnectScreen.class)
public interface ConnectScreenAccessor {
   @Accessor("status")
   Component ed$status();
}
