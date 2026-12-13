package wtf.moonlight.mixin.client;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ScrollWheelHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.component.StuckComponent;

/** Player input notifications and Legacy hotbar scrolling during silent item switches. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "onButton", at = @At("HEAD"))
    private void ed$stuckInput(long handle, MouseButtonInfo button, int action, CallbackInfo ci) {
        if (handle == this.minecraft.getWindow().handle()) {
            StuckComponent.onInput();
        }
    }

    @Inject(method = "onMove", at = @At("HEAD"))
    private void ed$stuckMouseMove(long handle, double x, double y, CallbackInfo ci) {
        if (handle == this.minecraft.getWindow().handle() && this.minecraft.isWindowActive()
            && (x != this.minecraft.mouseHandler.xpos() || y != this.minecraft.mouseHandler.ypos())) {
            StuckComponent.onInput();
        }
    }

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
