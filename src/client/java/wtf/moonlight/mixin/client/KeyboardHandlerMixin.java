package wtf.moonlight.mixin.client;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.component.StuckComponent;
import wtf.moonlight.events.misc.KeyPressEvent;
import wtf.moonlight.events.misc.KeyReleaseEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

  /** KeyPressEvent / KeyReleaseEvent in game (no screen open): module key binds. */
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void ed$key(long handle, int action, KeyEvent event, CallbackInfo ci) {
        if (handle != this.minecraft.getWindow().handle()) {
            return;
        }
        StuckComponent.onInput();
        if (this.minecraft.gui.screen() != null) {
            return;
        }
        if (action == 1) {
            Hooks.call(new KeyPressEvent(event.key()));
        } else if (action == 0) {
            Hooks.call(new KeyReleaseEvent(event.key()));
        }
    }
}
