package wtf.moonlight.util.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** 1.8 KeyBinding helpers (getKeyCode, setKeyBindState, GameSettings.isKeyDown) on 1.21 KeyMapping. */
public final class Keys {
    private Keys() {
    }

    /** GLFW key code (keyboard) or mouse button code of the key a mapping is bound to. */
    public static int code(KeyMapping mapping) {
        return mapping.key.getValue();
    }

    /** 1.8 KeyBinding.setKeyBindState(code, pressed): sets every mapping bound to this key. */
    public static void setState(int code, boolean pressed) {
        KeyMapping.set(InputConstants.Type.KEYSYM.getOrCreate(code), pressed);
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
        return mapping.getDefaultKey().getValue();
    }

    /** 1.8 KeyBinding.onTick(code): one click of every mapping bound to this key. */
    public static void click(int code) {
        KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(code));
    }
}
