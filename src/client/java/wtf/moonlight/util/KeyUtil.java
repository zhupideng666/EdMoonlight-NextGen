package wtf.moonlight.util;

import java.util.Locale;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;

/**
 * 按键编码工具。统一编码：0 = 未绑定；正数 = GLFW 键码；负数 = 鼠标键 -(button+1)（m0 = 左键）。
 * 旧的文本写法（"a"、"space"、"m3"）也还能解析，用来读老配置。
 */
public final class KeyUtil {
   /** 无绑定 / 无效。 */
   public static final int NONE = 0;
   /** 最多认到鼠标第 8 键。 */
   private static final int MAX_MOUSE = 7;

   private KeyUtil() {
   }

   /** 鼠标键 → 编码（左键 0 → -1）。 */
   public static int mouseCode(int button) {
      return button >= 0 && button <= MAX_MOUSE ? -(button + 1) : NONE;
   }

   /** 编码是否为鼠标键。 */
   public static boolean isMouse(int code) {
      return code < 0 && code >= -(MAX_MOUSE + 1);
   }

   /** 编码 → 鼠标键号；不是鼠标键时返回 -1。 */
   public static int mouseButton(int code) {
      return isMouse(code) ? -code - 1 : -1;
   }

   /** 编码 → 规范化编码：键盘键码原样，鼠标键按 -(button+1)，其余归 0。 */
   public static int normalize(int code) {
      if (code > 0) {
         return code == org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN ? NONE : code;
      }

      return isMouse(code) ? code : NONE;
   }

   /** 当前是否按下（键盘或鼠标）。 */
   public static boolean isPressed(int code) {
      if (code > 0) {
         return Keyboard.isKeyDown(code);
      }

      int button = mouseButton(code);
      return button >= 0 && button < Mouse.getButtonCount() && Mouse.isButtonDown(button);
   }

   /** 编码的可读名字：A、RShift、Space、LMB / RMB / MMB / M3…；未绑定返回 null。 */
   public static String name(int code) {
      if (code > 0) {
         String name = Keyboard.getKeyName(code);
         if (name == null || name.equalsIgnoreCase("NONE")) {
            return null;
         }

         return name.length() <= 1 ? name.toUpperCase(Locale.ROOT) : name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
      }

      return switch (mouseButton(code)) {
         case 0 -> "LMB";
         case 1 -> "RMB";
         case 2 -> "MMB";
         case -1 -> null;
         default -> "M" + mouseButton(code);
      };
   }

   public static boolean isValidInput(String input) {
      return parse(input) != Integer.MIN_VALUE;
   }

   public static boolean isKeyPressed(String input) {
      int code = parse(input);
      return code != Integer.MIN_VALUE && isPressed(code);
   }

   /** 旧文本 → 编码；无效返回 {@link Integer#MIN_VALUE}。 */
   public static int parseText(String input) {
      return parse(input);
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
  // AutoGapple 的旧写法：MOUSE3 / BUTTON3
      for (String prefix : new String[]{"mouse", "button"}) {
         if (lower.startsWith(prefix) && lower.length() > prefix.length()
            && lower.substring(prefix.length()).chars().allMatch(Character::isDigit)) {
            try {
               int button = Integer.parseInt(lower.substring(prefix.length()));
               return button >= 0 && button < 16 ? -(button + 1) : Integer.MIN_VALUE;
            } catch (NumberFormatException ignored) {
               return Integer.MIN_VALUE;
            }
         }
      }
      if (lower.equals("lmb") || lower.equals("left")) {
         return mouseCode(0);
      }
      if (lower.equals("rmb") || lower.equals("right")) {
         return mouseCode(1);
      }
      if (lower.equals("mmb") || lower.equals("middle")) {
         return mouseCode(2);
      }
      int code = Keyboard.getKeyIndex(s.toUpperCase(Locale.ROOT));
      return code <= Keyboard.KEY_NONE ? Integer.MIN_VALUE : code;
   }
}
