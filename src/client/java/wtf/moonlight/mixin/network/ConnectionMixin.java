package wtf.moonlight.mixin.network;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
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
  /** 换服诊断：没有世界的这段时间只打前 12 个出站包。 */
    private static int ed$switchSends;
    @Shadow @Final private PacketFlow receiving;
    @Shadow private volatile @Nullable PacketListener packetListener;

    @Shadow public abstract void send(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush);

    @Inject(method = "channelInactive", at = @At("HEAD"))
    private void ed$protocolSummary(ChannelHandlerContext context, CallbackInfo ci) {
        if (this.receiving == PacketFlow.CLIENTBOUND)
            wtf.moonlight.util.packet.ProtocolAudit.report(this);
    }

  /** PacketEvent INCOMING: cancel = the packet is dropped before its handler runs. */
    @Inject(method = "channelRead0", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/Connection;genericsFtw(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;)V"), cancellable = true)
    private void ed$incoming(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci) {
  // Count wire challenges once, even when a module defers their handler for later replay.
        if (this.receiving == PacketFlow.CLIENTBOUND)
            wtf.moonlight.util.packet.ProtocolAudit.received(this, packet);
  // 1.8 NetworkManager.channelRead0: ArmorBreaker trace records the target's S0B (accepted crit / enchant hit) and
  // S04 (armor durability) before any module delays or cancels them; without it the trace had no server feedback
        if (this.receiving == PacketFlow.CLIENTBOUND)
            wtf.moonlight.module.impl.combat.ArmorBreakerTrace.onRawReceive(packet);
  // Scaffold 吞方块诊断：服务器把刚放的方块改回空气 / 回弹 / 放置那一栏的 S2F，在任何模块延迟或取消之前记录（只写日志）
        if (this.receiving == PacketFlow.CLIENTBOUND)
            wtf.moonlight.component.GrimPlaceComponent.observeReceive(packet);
  // Disabler Grim Post (Edge): hold until right after this tick's movement packet; PacketEvent fires then
        if (this.receiving == PacketFlow.CLIENTBOUND && wtf.moonlight.component.GrimPostComponent.offer(packet, this.packetListener)) {
            ci.cancel();
            return;
        }
        if (Hooks.call(new PacketEvent(packet, this.packetListener, this.receiving, PacketEvent.State.INCOMING)).isCancelled()) {
            ci.cancel();
            return;
        }
  // Edge ServerPacketManager: modules (NoSlow Edge, ...) hold important packets for a while
        if (this.receiving == PacketFlow.CLIENTBOUND && wtf.moonlight.component.ServerHoldComponent.offer(packet, this.packetListener)) {
            ci.cancel();
        }
    }

  /** PacketEvent OUTGOING (client side only): cancel = never sent. sendPacketNoEvent skips it. */
    @WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V")
    private void ed$outgoing(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush, Operation<Void> original) {
  // 换服诊断：配置阶段/等新世界时的出站包（configuration_acknowledged / finish_configuration）
        if (this.receiving == PacketFlow.CLIENTBOUND
            && net.minecraft.client.Minecraft.getInstance().level == null
            && ed$switchSends < 40) {
            ed$switchSends++;
            wtf.moonlight.Client.LOGGER.info("[Net] sent while no level: {}", packet.getClass().getSimpleName());
        }
  // IRC Friend: drop attacks on other IRC users, also the NoEvent / queued paths
        if (this.receiving == PacketFlow.CLIENTBOUND && packet instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket attack
            && (wtf.moonlight.util.ClientVisualEntities.isVisual(attack.entityId())
                || wtf.moonlight.module.impl.misc.IRC.blocksAttack(attack.entityId()))) {
            return;
        }

        if (this.receiving == PacketFlow.CLIENTBOUND && !ConnectionExt.NO_EVENT.get()) {
            PacketEvent event = Hooks.call(new PacketEvent(packet, this.packetListener, this.receiving, PacketEvent.State.OUTGOING));
            if (event.isCancelled()) return;
  // A position/status packet may have become a rotating packet. Send that replacement,
  // with the original callback/flush semantics and without firing the event a second time.
            packet = event.getPacket();
            packet = wtf.moonlight.util.player.RotationUtil.prepareDispatch(packet);
        }
        if (this.receiving == PacketFlow.CLIENTBOUND && packet instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket attack
            && (wtf.moonlight.util.ClientVisualEntities.isVisual(attack.entityId())
                || wtf.moonlight.module.impl.misc.IRC.blocksAttack(attack.entityId()))) return;
        if (this.receiving == PacketFlow.CLIENTBOUND) {
            packet = wtf.moonlight.module.impl.misc.disabler.AltGrimDisabler.prepareDispatch(packet);
            if (packet == null) return;
            packet = wtf.moonlight.module.impl.misc.disabler.EdgeDisabler.prepareDispatch(packet);
            if (packet == null) return;
            wtf.moonlight.util.packet.ProtocolAudit.submitted(this, packet);
            wtf.moonlight.util.player.RotationUtil.onPacketDispatched(packet);
            wtf.moonlight.util.player.AuraAttackGuard.onDispatch(packet);
            wtf.moonlight.util.packet.PacketUtils.onPacketSubmitted(packet);
            if (packet instanceof net.minecraft.network.protocol.game.ServerboundPlayerActionPacket action)
                wtf.moonlight.module.impl.player.PacketBreak.onPacketDispatched(action);
        }
        original.call(packet, listener, flush);
    }

  /** 1.8 NetworkManager.dispatchPacket: the packet as it goes on the wire (after any queueing). */
    @Inject(method = "sendPacket", at = @At("HEAD"), cancellable = true)
    private void ed$wire(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
  // IRC Friend, last line: packets queued before the friend came online
        if (this.receiving == PacketFlow.CLIENTBOUND && packet instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket attack
            && (wtf.moonlight.util.ClientVisualEntities.isVisual(attack.entityId())
                || wtf.moonlight.module.impl.misc.IRC.blocksAttack(attack.entityId()))) {
            ci.cancel();
            return;
        }

        if (this.receiving == PacketFlow.CLIENTBOUND) {
            Hooks.handler().wirePacket(packet);
        }
    }

    @Override
    public void sendPacketNoEvent(Packet<?> packet) {
        boolean previous = ConnectionExt.NO_EVENT.get();
        ConnectionExt.NO_EVENT.set(true);
        try {
            this.send(packet, null, true);
        } finally {
            ConnectionExt.NO_EVENT.set(previous);
        }
    }
}
