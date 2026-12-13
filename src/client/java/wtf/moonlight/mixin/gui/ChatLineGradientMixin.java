package wtf.moonlight.mixin.gui;

import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import wtf.moonlight.module.impl.display.Chat;

/**
 * 聊天栏渐变的唯一入口：{@code ChatComponent.extractRenderState} 里的 LineConsumer
 * （{@code ChatComponent$1.accept(GuiMessage.Line, int, float)}）。
 *
 * <p>在这一层能拿到整行的来源（{@code line.parent().source()}），所以可以只给
 * {@code SYSTEM_CLIENT}（客户端自己的 IRC / 命令输出 / 提示）上渐变，
 * 服务器的普通聊天（{@code PLAYER} / {@code SYSTEM_SERVER}）保持原版白字。
 * 只替换 {@link GuiMessage.Line} 的内容，背景、淡出、消息标签、悬浮和点击判定都不变。
 */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$1")
public abstract class ChatLineGradientMixin {
   @ModifyVariable(method = "accept", at = @At("HEAD"), argsOnly = true)
   private GuiMessage.Line ed$gradientLine(GuiMessage.Line line) {
      return Chat.decorateLine(line);
   }
}
