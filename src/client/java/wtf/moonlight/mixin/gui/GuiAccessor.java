package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Gui.class)
public interface GuiAccessor {
   /** Vanilla throws for setScreen(null) during disconnection; the head replacement must keep that behaviour. */
   @Accessor("clientLevelTeardownInProgress")
   boolean ed$teardown();
}
