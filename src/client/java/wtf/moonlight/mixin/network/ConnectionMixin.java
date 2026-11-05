package wtf.moonlight.mixin.network;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.core.ext.ConnectionExt;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(Connection.class)
public abstract class ConnectionMixin implements ConnectionExt {
    @Shadow @Final private PacketFlow receiving;
    @Shadow private volatile @Nullable PacketListener packetListener;

    @Shadow public abstract void send(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush);

    /** PacketEvent INCOMING: cancel = the packet is dropped before its handler runs. */
    @Inject(method = "channelRead0", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/Connection;genericsFtw(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;)V"), cancellable = true)
    private void ed$incoming(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci) {
        if (Hooks.call(new PacketEvent(packet, this.packetListener, this.receiving, PacketEvent.State.INCOMING)).isCancelled()) {
            ci.cancel();
        }
    }

    /** PacketEvent OUTGOING (client side only): cancel = never sent. sendPacketNoEvent skips it. */
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"), cancellable = true)
    private void ed$outgoing(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (this.receiving == PacketFlow.CLIENTBOUND && !ConnectionExt.NO_EVENT.get()
            && Hooks.call(new PacketEvent(packet, this.packetListener, this.receiving, PacketEvent.State.OUTGOING)).isCancelled()) {
            ci.cancel();
        }
    }

    /** 1.8 NetworkManager.dispatchPacket: the packet as it goes on the wire (after any queueing). */
    @Inject(method = "sendPacket", at = @At("HEAD"))
    private void ed$wire(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (this.receiving == PacketFlow.CLIENTBOUND) {
            Hooks.handler().wirePacket(packet);
        }
    }

    @Override
    public void sendPacketNoEvent(Packet<?> packet) {
        ConnectionExt.NO_EVENT.set(true);
        try {
            this.send(packet, null, true);
        } finally {
            ConnectionExt.NO_EVENT.set(false);
        }
    }
}
