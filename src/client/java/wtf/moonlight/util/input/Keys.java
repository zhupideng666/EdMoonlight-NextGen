package wtf.moonlight.util.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** 1.8 KeyBinding helpers (getKeyCode, setKeyBindState, GameSettings.isKeyDown) on 1.21 KeyMapping. */
public final class Keys {
    private Keys() {
    }

  /**
  * Key code of the key a mapping is bound to, 1.8 style: GLFW key code for keyboard keys, {@code button - 100}
  * (negative) for mouse buttons, so a mouse binding is never mistaken for the keyboard key with the same number
  * (use = mouse 1 would otherwise be the keyboard key 1, and clicks/states sent to it go nowhere).
  */
    public static int code(KeyMapping mapping) {
        InputConstants.Key key = mapping.key;
        return key.getType() == InputConstants.Type.MOUSE ? key.getValue() - 100 : key.getValue();
    }

    private static InputConstants.Key key(int code) {
        return code < 0 && code >= -100 ? InputConstants.Type.MOUSE.getOrCreate(code + 100) : InputConstants.Type.KEYSYM.getOrCreate(code);
    }

  /** 1.8 KeyBinding.setKeyBindState(code, pressed): sets every mapping bound to this key. */
    public static void setState(int code, boolean pressed) {
        KeyMapping.set(key(code), pressed);
    }

  /** 1.8 GameSettings.isKeyDown(binding): the physical state of the bound key (keyboard or mouse). */
    public static boolean isPhysicallyDown(KeyMapping mapping) {
        InputConstants.Key key = mapping.key;
        long window = Minecraft.getInstance().getWindow().handle();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return org.lwjgl.glfw.GLFW.glfwGetMouseButton(window, key.getValue()) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        }
        return key.getValue() != InputConstants.UNKNOWN.getValue() && InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key.getValue());
    }

  /** Re-applies the physical state to the mapping (what 1.8 did with setKeyBindState(code, Keyboard.isKeyDown(code))). */
    public static void syncPhysical(KeyMapping mapping) {
        mapping.setDown(isPhysicallyDown(mapping));
    }

  /** 1.8 KeyBinding.getKeyCodeDefault(). */
    public static int defaultCode(KeyMapping mapping) {
        InputConstants.Key key = mapping.getDefaultKey();
        return key.getType() == InputConstants.Type.MOUSE ? key.getValue() - 100 : key.getValue();
    }

  /** 1.8 KeyBinding.onTick(code): one click of every mapping bound to this key. */
    public static void click(int code) {
        KeyMapping.click(key(code));
    }
}
