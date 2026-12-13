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
         InstanceAccess.mc.player.sendSystemMessage(Component.literal(message));
      }
   }

   public static void sendMessage(String message) {
      sendMessage(message, true);
   }

   public static void sendMessage(String message, boolean showPrefix) {
  // chat lays out glyphs (font texture upload): only on the render thread; packet handlers call this from netty
      if (!InstanceAccess.mc.isSameThread()) {
         InstanceAccess.mc.execute(() -> sendMessage(message, showPrefix));
         return;
      }

      if (InstanceAccess.mc.gui != null) {
         String prefix = showPrefix ? ChatFormatting.LIGHT_PURPLE + "[EdMoonlight] " + ChatFormatting.WHITE : "";
         InstanceAccess.mc.gui.hud.getChat().addClientSystemMessage(Component.literal(prefix + message));
      }
   }
}
