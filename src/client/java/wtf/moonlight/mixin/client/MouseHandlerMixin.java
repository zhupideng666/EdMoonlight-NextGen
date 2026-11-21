package wtf.moonlight.mixin.client;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.ScrollWheelHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import wtf.moonlight.component.SpoofSlotComponent;

/** Keeps hotbar scrolling consistent with Legacy while a silent item switch is active. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Redirect(method = "grabMouse", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private void ed$grabKeepScreen(net.minecraft.client.gui.Gui gui, net.minecraft.client.gui.screens.Screen screen) {
        if (!wtf.moonlight.util.player.MouseGrab.keepScreen) {
            gui.setScreen(screen);
        }
    }

    @Redirect(method = "onScroll", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/ScrollWheelHandler;getNextScrollWheelSelection(DII)I"))
    private int ed$spoofedScroll(double wheel, int selectedSlot, int selectionSize) {
        if (SpoofSlotComponent.handleUserScroll((int) Math.signum(wheel))) {
            return selectedSlot;
        }
        return ScrollWheelHandler.getNextScrollWheelSelection(wheel, selectedSlot, selectionSize);
    }
}
