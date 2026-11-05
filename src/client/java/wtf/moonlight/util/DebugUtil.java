package wtf.moonlight.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import wtf.moonlight.util.misc.InstanceAccess;

public class DebugUtil {
   public static void send(String message) {
      if (InstanceAccess.mc.player != null && InstanceAccess.mc.getConnection() != null) {
         InstanceAccess.mc.getConnection().sendChat(message);
      }
   }

   public static void print(String message) {
      if (InstanceAccess.mc.player != null) {
         InstanceAccess.mc.player.displayClientMessage(Component.literal(message), false);
      }
   }

   public static void sendMessage(String message) {
      if (InstanceAccess.mc.gui != null) {
         InstanceAccess.mc.gui.getChat().addMessage(
            Component.literal(
               ChatFormatting.LIGHT_PURPLE + "EdMoonlight" + ChatFormatting.WHITE + ChatFormatting.GRAY + ">> " + ChatFormatting.WHITE + message
            )
         );
      }
   }
}
