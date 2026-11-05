package wtf.moonlight.util;

import java.util.Locale;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;

/** 文本按键：键盘键名（a、space、lshift…）或鼠标键 m0..m15（m0 = 左键） */
public final class KeyUtil {
   private KeyUtil() {
   }

   public static boolean isValidInput(String input) {
      return parse(input) != Integer.MIN_VALUE;
   }

   public static boolean isKeyPressed(String input) {
      int code = parse(input);
      if (code == Integer.MIN_VALUE) {
         return false;
      } else if (code < 0) {
         int button = -code - 1;
         return button < Mouse.getButtonCount() && Mouse.isButtonDown(button);
      } else {
         return Keyboard.isKeyDown(code);
      }
   }

   /** 键盘返回 GLFW keycode（1.8 为 LWJGL keycode，键名相同）；鼠标返回 -(button+1)；无效返回 Integer.MIN_VALUE */
   private static int parse(String input) {
      if (input == null) {
         return Integer.MIN_VALUE;
      }
      String s = input.trim();
      if (s.isEmpty()) {
         return Integer.MIN_VALUE;
      }
      String lower = s.toLowerCase(Locale.ROOT);
      if (lower.length() >= 2 && lower.charAt(0) == 'm' && lower.substring(1).chars().allMatch(Character::isDigit)) {
         try {
            int button = Integer.parseInt(lower.substring(1));
            return button >= 0 && button < 16 ? -(button + 1) : Integer.MIN_VALUE;
         } catch (NumberFormatException ignored) {
            return Integer.MIN_VALUE;
         }
      }
      int code = Keyboard.getKeyIndex(s.toUpperCase(Locale.ROOT));
      return code <= Keyboard.KEY_NONE ? Integer.MIN_VALUE : code;
   }
}
