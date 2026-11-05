package wtf.moonlight.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow public @Nullable ClientLevel level;

    /** RightClickEvent: cancel = no use/place this click. */
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ed$rightClick(CallbackInfo ci) {
        if (Hooks.call(new RightClickEvent()).isCancelled()) {
            ci.cancel();
        }
    }

    /** WorldEvent (old, new) on world change. */
    @Inject(method = "setLevel", at = @At("HEAD"))
    private void ed$worldChange(ClientLevel level, CallbackInfo ci) {
        Hooks.call(new WorldEvent(this.level, level));
    }

    /** WorldEvent (old, null) when the world is left (disconnect, or cleared for a configuration phase). */
    @Inject(method = {"disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", "clearClientLevel"},
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void ed$worldLeave(CallbackInfo ci) {
        if (this.level != null) {
            Hooks.call(new WorldEvent(this.level, null));
        }
    }
}
