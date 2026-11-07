package wtf.moonlight.util.southside.scaffold;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import wtf.moonlight.util.misc.InstanceAccess;

/** Southside ChatUtil.info：同样的 [名字] 前缀格式，客户端名换成 EdMoonlight。 */
public class ChatUtil implements InstanceAccess {
   public static final String PRIMARY_COLOR = ChatFormatting.BLUE.toString();
   public static final String SECONDARY_COLOR = ChatFormatting.GRAY.toString();
   private static final String PREFIX = PRIMARY_COLOR + "[" + SECONDARY_COLOR + "EdMoonlight" + PRIMARY_COLOR + "] ";

   public static void info(String s) {
      if (mc.player != null && mc.gui != null) {
         mc.gui.hud.getChat().addClientSystemMessage(Component.literal(PREFIX).append(Component.literal(s)));
      }
   }
}
