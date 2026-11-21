package wtf.moonlight.mixin.network;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.events.packet.ContainerPacketEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerMixin {
    /** The Pong must be sent before a rejected container transaction can resume. */
    @Inject(method = "handlePing", at = @At("TAIL"))
    private void ed$containerPing(ClientboundPingPacket packet, CallbackInfo ci) {
        Hooks.call(new ContainerPacketEvent(packet));
    }
}
