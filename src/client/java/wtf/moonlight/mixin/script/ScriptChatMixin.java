package wtf.moonlight.mixin.script;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.script.BriskHooks;

/** Brisk onChat(formattedMessage)：服务器来的聊天 / 系统消息加到聊天栏之前（主线程），返回 false 不显示。 */
@Mixin(ChatComponent.class)
public abstract class ScriptChatMixin {
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
        at = @At("HEAD"), cancellable = true)
    private void ed$scriptChat(Component message, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci) {
        if (source == GuiMessageSource.SYSTEM_CLIENT) {
            return;
        }

        if (!BriskHooks.chat(message, false)) {
            ci.cancel();
        }
    }
}
