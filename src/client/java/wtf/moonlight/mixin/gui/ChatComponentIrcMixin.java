package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import wtf.moonlight.module.impl.misc.IRC;

/**
 * IRC prefix ([title] / [account] / [EdMoonlight user]) before IRC users' names in server chat. Only the two entry
 * points for messages from the server (signed player chat, and system chat, which is what most chat plugins send):
 * the client's own lines (IRC, notifications) come in through addClientSystemMessage and are left alone.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentIrcMixin {
   @ModifyVariable(method = "addServerSystemMessage", at = @At("HEAD"), argsOnly = true)
   private Component ed$ircSystem(Component message) {
      return IRC.decorateChat(message);
   }

   @ModifyVariable(method = "addPlayerMessage", at = @At("HEAD"), argsOnly = true)
   private Component ed$ircPlayer(Component message) {
      return IRC.decorateChat(message);
   }
}
