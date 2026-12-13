package wtf.moonlight.util.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class Keyboard {
    public static final int KEY_NONE = 0;
    public static final int KEY_ESCAPE = GLFW.GLFW_KEY_ESCAPE;
    public static final int KEY_1 = GLFW.GLFW_KEY_1, KEY_2 = GLFW.GLFW_KEY_2, KEY_3 = GLFW.GLFW_KEY_3, KEY_4 = GLFW.GLFW_KEY_4, KEY_5 = GLFW.GLFW_KEY_5;
    public static final int KEY_6 = GLFW.GLFW_KEY_6, KEY_7 = GLFW.GLFW_KEY_7, KEY_8 = GLFW.GLFW_KEY_8, KEY_9 = GLFW.GLFW_KEY_9, KEY_0 = GLFW.GLFW_KEY_0;
    public static final int KEY_MINUS = GLFW.GLFW_KEY_MINUS, KEY_EQUALS = GLFW.GLFW_KEY_EQUAL, KEY_BACK = GLFW.GLFW_KEY_BACKSPACE, KEY_TAB = GLFW.GLFW_KEY_TAB;
    public static final int KEY_Q = GLFW.GLFW_KEY_Q, KEY_W = GLFW.GLFW_KEY_W, KEY_E = GLFW.GLFW_KEY_E, KEY_R = GLFW.GLFW_KEY_R, KEY_T = GLFW.GLFW_KEY_T, KEY_Y = GLFW.GLFW_KEY_Y;
    public static final int KEY_U = GLFW.GLFW_KEY_U, KEY_I = GLFW.GLFW_KEY_I, KEY_O = GLFW.GLFW_KEY_O, KEY_P = GLFW.GLFW_KEY_P;
    public static final int KEY_LBRACKET = GLFW.GLFW_KEY_LEFT_BRACKET, KEY_RBRACKET = GLFW.GLFW_KEY_RIGHT_BRACKET, KEY_RETURN = GLFW.GLFW_KEY_ENTER;
    public static final int KEY_LCONTROL = GLFW.GLFW_KEY_LEFT_CONTROL, KEY_A = GLFW.GLFW_KEY_A, KEY_S = GLFW.GLFW_KEY_S, KEY_D = GLFW.GLFW_KEY_D, KEY_F = GLFW.GLFW_KEY_F;
    public static final int KEY_G = GLFW.GLFW_KEY_G, KEY_H = GLFW.GLFW_KEY_H, KEY_J = GLFW.GLFW_KEY_J, KEY_K = GLFW.GLFW_KEY_K, KEY_L = GLFW.GLFW_KEY_L;
    public static final int KEY_SEMICOLON = GLFW.GLFW_KEY_SEMICOLON, KEY_APOSTROPHE = GLFW.GLFW_KEY_APOSTROPHE, KEY_GRAVE = GLFW.GLFW_KEY_GRAVE_ACCENT;
    public static final int KEY_LSHIFT = GLFW.GLFW_KEY_LEFT_SHIFT, KEY_BACKSLASH = GLFW.GLFW_KEY_BACKSLASH;
    public static final int KEY_Z = GLFW.GLFW_KEY_Z, KEY_X = GLFW.GLFW_KEY_X, KEY_C = GLFW.GLFW_KEY_C, KEY_V = GLFW.GLFW_KEY_V, KEY_B = GLFW.GLFW_KEY_B;
    public static final int KEY_N = GLFW.GLFW_KEY_N, KEY_M = GLFW.GLFW_KEY_M, KEY_COMMA = GLFW.GLFW_KEY_COMMA, KEY_PERIOD = GLFW.GLFW_KEY_PERIOD, KEY_SLASH = GLFW.GLFW_KEY_SLASH;
    public static final int KEY_RSHIFT = GLFW.GLFW_KEY_RIGHT_SHIFT, KEY_MULTIPLY = GLFW.GLFW_KEY_KP_MULTIPLY, KEY_LMENU = GLFW.GLFW_KEY_LEFT_ALT, KEY_SPACE = GLFW.GLFW_KEY_SPACE;
    public static final int KEY_CAPITAL = GLFW.GLFW_KEY_CAPS_LOCK;
    public static final int KEY_F1 = GLFW.GLFW_KEY_F1, KEY_F2 = GLFW.GLFW_KEY_F2, KEY_F3 = GLFW.GLFW_KEY_F3, KEY_F4 = GLFW.GLFW_KEY_F4, KEY_F5 = GLFW.GLFW_KEY_F5;
    public static final int KEY_F6 = GLFW.GLFW_KEY_F6, KEY_F7 = GLFW.GLFW_KEY_F7, KEY_F8 = GLFW.GLFW_KEY_F8, KEY_F9 = GLFW.GLFW_KEY_F9, KEY_F10 = GLFW.GLFW_KEY_F10;
    public static final int KEY_NUMLOCK = GLFW.GLFW_KEY_NUM_LOCK, KEY_SCROLL = GLFW.GLFW_KEY_SCROLL_LOCK;
    public static final int KEY_NUMPAD7 = GLFW.GLFW_KEY_KP_7, KEY_NUMPAD8 = GLFW.GLFW_KEY_KP_8, KEY_NUMPAD9 = GLFW.GLFW_KEY_KP_9, KEY_SUBTRACT = GLFW.GLFW_KEY_KP_SUBTRACT;
    public static final int KEY_NUMPAD4 = GLFW.GLFW_KEY_KP_4, KEY_NUMPAD5 = GLFW.GLFW_KEY_KP_5, KEY_NUMPAD6 = GLFW.GLFW_KEY_KP_6, KEY_ADD = GLFW.GLFW_KEY_KP_ADD;
    public static final int KEY_NUMPAD1 = GLFW.GLFW_KEY_KP_1, KEY_NUMPAD2 = GLFW.GLFW_KEY_KP_2, KEY_NUMPAD3 = GLFW.GLFW_KEY_KP_3;
    public static final int KEY_NUMPAD0 = GLFW.GLFW_KEY_KP_0, KEY_DECIMAL = GLFW.GLFW_KEY_KP_DECIMAL, KEY_NUMPADEQUALS = GLFW.GLFW_KEY_KP_EQUAL, KEY_NUMPADENTER = GLFW.GLFW_KEY_KP_ENTER;
    public static final int KEY_F11 = GLFW.GLFW_KEY_F11, KEY_F12 = GLFW.GLFW_KEY_F12, KEY_F13 = GLFW.GLFW_KEY_F13, KEY_F14 = GLFW.GLFW_KEY_F14, KEY_F15 = GLFW.GLFW_KEY_F15;
    public static final int KEY_F16 = GLFW.GLFW_KEY_F16, KEY_F17 = GLFW.GLFW_KEY_F17, KEY_F18 = GLFW.GLFW_KEY_F18, KEY_F19 = GLFW.GLFW_KEY_F19;
  // EdMoonlight-TODO: GLFW 不提供 LWJGL2 的 Kana/Henkan/Muhenkan/Yen 键码，这些旧常量映射为 GLFW_KEY_UNKNOWN。
    public static final int KEY_KANA = GLFW.GLFW_KEY_UNKNOWN, KEY_CONVERT = GLFW.GLFW_KEY_UNKNOWN, KEY_NOCONVERT = GLFW.GLFW_KEY_UNKNOWN, KEY_YEN = GLFW.GLFW_KEY_UNKNOWN;
    public static final int KEY_NUMPADCOMMA = GLFW.GLFW_KEY_KP_DECIMAL, KEY_KANJI = GLFW.GLFW_KEY_UNKNOWN, KEY_STOP = GLFW.GLFW_KEY_PAUSE;
    public static final int KEY_RCONTROL = GLFW.GLFW_KEY_RIGHT_CONTROL, KEY_DIVIDE = GLFW.GLFW_KEY_KP_DIVIDE, KEY_SYSRQ = GLFW.GLFW_KEY_PRINT_SCREEN;
    public static final int KEY_RMENU = GLFW.GLFW_KEY_RIGHT_ALT, KEY_PAUSE = GLFW.GLFW_KEY_PAUSE, KEY_HOME = GLFW.GLFW_KEY_HOME, KEY_UP = GLFW.GLFW_KEY_UP;
    public static final int KEY_PRIOR = GLFW.GLFW_KEY_PAGE_UP, KEY_LEFT = GLFW.GLFW_KEY_LEFT, KEY_RIGHT = GLFW.GLFW_KEY_RIGHT, KEY_END = GLFW.GLFW_KEY_END, KEY_DOWN = GLFW.GLFW_KEY_DOWN;
    public static final int KEY_NEXT = GLFW.GLFW_KEY_PAGE_DOWN, KEY_INSERT = GLFW.GLFW_KEY_INSERT, KEY_DELETE = GLFW.GLFW_KEY_DELETE;
    public static final int KEY_LWIN = GLFW.GLFW_KEY_LEFT_SUPER, KEY_RWIN = GLFW.GLFW_KEY_RIGHT_SUPER, KEY_APPS = GLFW.GLFW_KEY_MENU;
    public static final int KEY_AT = GLFW.GLFW_KEY_2, KEY_COLON = GLFW.GLFW_KEY_SEMICOLON, KEY_UNDERLINE = GLFW.GLFW_KEY_MINUS;
    public static final int KEY_RBRACKET2 = GLFW.GLFW_KEY_RIGHT_BRACKET, KEY_LBRACKET2 = GLFW.GLFW_KEY_LEFT_BRACKET;
    public static final int KEY_POWER = GLFW.GLFW_KEY_UNKNOWN, KEY_SLEEP = GLFW.GLFW_KEY_UNKNOWN;

    private Keyboard() {
    }

  /** GLFW code → 1.8 LWJGL key name (first declared constant wins over aliases such as KEY_AT). */
    private static final class Names {
        static final java.util.Map<Integer, String> BY_CODE = new java.util.HashMap<>();

        static {
            for (java.lang.reflect.Field field : Keyboard.class.getFields()) {
                if (field.getName().startsWith("KEY_") && field.getType() == int.class) {
                    try {
                        int code = field.getInt(null);
                        if (code > 0) {
                            BY_CODE.putIfAbsent(code, field.getName().substring(4));
                        }
                    } catch (IllegalAccessException ignored) {
                    }
                }
            }
        }
    }

    public static boolean isKeyDown(int key) {
        if (key < 0 && key >= -100) {
  // 1.8 mouse button code (button - 100), see Keys.code
            return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().handle(), key + 100) == GLFW.GLFW_PRESS;
        }
        return key != GLFW.GLFW_KEY_UNKNOWN && InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key);
    }

    public static String getKeyName(int key) {
        if (key <= 0) {
            return "NONE";
        }
        String legacy = Names.BY_CODE.get(key);
        if (legacy != null) {
            return legacy; // 1.8 Keyboard.getKeyName
        }
  // scancode -1 makes GLFW report "Invalid scancode" for every non-printable key
        int scancode = GLFW.glfwGetKeyScancode(key);
        String name = scancode > 0 ? GLFW.glfwGetKeyName(key, scancode) : null;
        return name != null ? name.toUpperCase(java.util.Locale.ROOT) : InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
    }

  /** 1.8 Keyboard.getKeyIndex: LWJGL names ("V", "RSHIFT", "LCONTROL"), then 1.21 names ("key.keyboard.v"). */
    public static int getKeyIndex(String name) {
        if (name == null) return GLFW.GLFW_KEY_UNKNOWN;
        String upper = name.toUpperCase(java.util.Locale.ROOT);
        try {
            java.lang.reflect.Field field = Keyboard.class.getField("KEY_" + upper);
            return field.getInt(null);
        } catch (ReflectiveOperationException ignored) {
        }
        try {
            return InputConstants.getKey(name.contains(".") ? name : "key.keyboard." + name.toLowerCase(java.util.Locale.ROOT)).getValue();
        } catch (RuntimeException ignored) {
        }
        for (int key = GLFW.GLFW_KEY_SPACE; key <= GLFW.GLFW_KEY_LAST; key++) {
            if (upper.equals(getKeyName(key))) {
                return key;
            }
        }
        return GLFW.GLFW_KEY_UNKNOWN;
    }

  /** 1.8 Keyboard.enableRepeatEvents: GLFW always reports repeats separately (action REPEAT), nothing to toggle. */
    public static void enableRepeatEvents(boolean enable) {
    }
}
