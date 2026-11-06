package wtf.moonlight.util;

import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

public class StringUtil {
   public static final String sb = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_";

   public static String ticksToElapsedTime(int ticks) {
      int i = ticks / 20;
      int j = i / 60;
      i %= 60;
      return i < 10 ? j + ":0" + i : j + ":" + i;
   }

   public static String upperSnakeCaseToPascal(String string) {
      return string.charAt(0) + string.substring(1).toLowerCase();
   }

   public static String randomString(String pool, int length) {
      StringBuilder builder = new StringBuilder();

      for (int i = 0; i < length; i++) {
         builder.append(pool.charAt(ThreadLocalRandom.current().nextInt(0, pool.length())));
      }

      return builder.toString();
   }

   public static String legacy(Component component) {
      if (component == null) {
         return "";
      }
      StringBuilder result = new StringBuilder();
      component.visit((style, text) -> {
         appendStyle(result, style);
         result.append(text);
         return Optional.empty();
      }, Style.EMPTY);
      return result.toString();
   }

   private static void appendStyle(StringBuilder result, Style style) {
      TextColor color = style.getColor();
      if (color != null) {
         ChatFormatting best = ChatFormatting.WHITE;
         int bestDistance = Integer.MAX_VALUE;
         for (ChatFormatting formatting : ChatFormatting.values()) {
            TextColor legacy = TextColor.fromLegacyFormat(formatting);
            if (legacy != null) {
               int rgb = legacy.getValue();
               int dr = ((rgb >> 16) & 255) - ((color.getValue() >> 16) & 255);
               int dg = ((rgb >> 8) & 255) - ((color.getValue() >> 8) & 255);
               int db = (rgb & 255) - (color.getValue() & 255);
               int distance = dr * dr + dg * dg + db * db;
               if (distance < bestDistance) {
                  bestDistance = distance;
                  best = formatting;
               }
            }
         }
         result.append(best);
      }
      if (style.isObfuscated()) result.append(ChatFormatting.OBFUSCATED);
      if (style.isBold()) result.append(ChatFormatting.BOLD);
      if (style.isStrikethrough()) result.append(ChatFormatting.STRIKETHROUGH);
      if (style.isUnderlined()) result.append(ChatFormatting.UNDERLINE);
      if (style.isItalic()) result.append(ChatFormatting.ITALIC);
   }
}
