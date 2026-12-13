package wtf.moonlight.mixin.network;

import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.Client;

/**
 * 换服 / 重配置的诊断点：配置阶段结束是在这里把 ClientPacketListener 装回去的。
 * 之后客户端处于 Play 协议但 {@code Minecraft.level == null}，必须等新世界的 Login（或 Respawn）才能建出等级；
 * 如果这条日志之后没有任何 Login，卡在"重新配置中…"就是服务端（Via 队列）没把 Join Game 放出来。
 */
@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class ClientConfigurationListenerMixin {
    @Inject(method = "handleConfigurationFinished", at = @At("TAIL"))
    private void ed$configurationFinished(ClientboundFinishConfigurationPacket packet, CallbackInfo ci) {
        Client.LOGGER.info("[Net] configuration finished: back to the play listener, waiting for the new world");
    }
}
